package com.docchat.document;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.tika.Tika;
import org.apache.tika.exception.TikaException;
import org.apache.tika.exception.WriteLimitReachedException;
import org.apache.tika.io.TikaInputStream;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.sax.BodyContentHandler;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Component;
import org.xml.sax.SAXException;

/** Turns a file into text. PDFs give one passage per page; other files have no page numbers. */
@Component
class TextExtractor {

    static final String PDF = "application/pdf";
    static final String DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    static final String TEXT = "text/plain";

    private static final List<String> IMAGES = List.of("image/jpeg", "image/png", "image/webp");

    static final int MAX_PAGES = 50;
    /** Each one is a call to the model, and the free limit is small. */
    static final int MAX_SCANNED_PAGES = 10;
    /** Also stops a small file that expands into a huge amount of text. */
    private static final int MAX_CHARACTERS = 500_000;

    /** pageCount is null when the format has no fixed pages. */
    record Extracted(List<Page> pages, Integer pageCount, boolean readFromImage) {

        String text() {
            return pages.stream().map(Page::text).collect(Collectors.joining("\n\n"));
        }
    }

    record Page(Integer number, String text) {
    }

    /** Shared, because creating one takes seconds. Spring AI's own reader creates one for every file. */
    private static final AutoDetectParser PARSER = new AutoDetectParser();
    private final Tika tika = new Tika(PARSER.getDetector(), PARSER);
    private final ImageTranscriber transcriber;

    TextExtractor(ImageTranscriber transcriber) {
        this.transcriber = transcriber;
    }

    /** Decides from the content alone. The stored file has no extension, so its name cannot mislead. */
    String detectType(Path file) throws IOException {
        String type = tika.detect(file);
        if (List.of(PDF, DOCX, TEXT).contains(type) || IMAGES.contains(type)) {
            return type;
        }
        throw new DocumentException("Only PDF, Word (.docx), plain text, JPEG, PNG and WebP files are supported.");
    }

    Extracted extract(Path file, String type) throws IOException {
        Extracted extracted = type.equals(PDF) ? readPdf(file)
                : IMAGES.contains(type) ? readImage(file, type) : readWithTika(file);
        if (extracted.pages().isEmpty()) {
            throw new DocumentException("No text was found.");
        }
        if (extracted.pages().stream().mapToInt(page -> page.text().length()).sum() > MAX_CHARACTERS) {
            throw tooMuchText();
        }
        return extracted;
    }

    private Extracted readPdf(Path file) throws IOException {
        int pageCount;
        try (PDDocument pdf = Loader.loadPDF(file.toFile())) {
            pageCount = pdf.getNumberOfPages();
        } catch (InvalidPasswordException e) {
            throw new DocumentException("The PDF is protected by a password.");
        }
        if (pageCount > MAX_PAGES) {
            throw new DocumentException("The PDF has %d pages. The limit is %d.".formatted(pageCount, MAX_PAGES));
        }
        List<Page> pages = new ArrayList<>();
        for (Document page : new PagePdfDocumentReader(new FileSystemResource(file)).get()) {
            addIfNotBlank(pages, (Integer) page.getMetadata().get(PagePdfDocumentReader.METADATA_START_PAGE_NUMBER),
                    page.getText());
        }
        boolean scanned = pages.size() < pageCount && addScannedPages(file, pages, pageCount);
        return new Extracted(pages, pageCount, scanned);
    }

    /** Pages without text are scans or empty. Pages that already have text are left alone. */
    private boolean addScannedPages(Path file, List<Page> pages, int pageCount) throws IOException {
        Set<Integer> withText = pages.stream().map(Page::number).collect(Collectors.toSet());
        try (PDDocument pdf = Loader.loadPDF(file.toFile())) {
            var images = new PageImages(pdf);
            List<Integer> scanned = new ArrayList<>();
            for (int number = 1; number <= pageCount; number++) {
                if (!withText.contains(number) && images.showsSomething(number)) {
                    scanned.add(number);
                }
            }
            if (scanned.size() > MAX_SCANNED_PAGES) {
                throw new DocumentException("The PDF has %d scanned pages. The limit is %d."
                        .formatted(scanned.size(), MAX_SCANNED_PAGES));
            }
            for (int number : scanned) {
                int before = pages.size();
                addIfNotBlank(pages, number, transcriber.transcribe(images.jpeg(number), PageImages.TYPE));
                if (pages.size() == before) {
                    // Indexing the rest would hide that a page is missing.
                    throw new DocumentException("The scanned page %d could not be read.".formatted(number));
                }
            }
            pages.sort(Comparator.comparing(Page::number));
            return !scanned.isEmpty();
        }
    }

    private Extracted readImage(Path file, String type) throws IOException {
        List<Page> pages = new ArrayList<>();
        addIfNotBlank(pages, null, transcriber.transcribe(Files.readAllBytes(file), type));
        return new Extracted(pages, null, true);
    }

    private Extracted readWithTika(Path file) throws IOException {
        var text = new BodyContentHandler(MAX_CHARACTERS);
        try (TikaInputStream input = TikaInputStream.get(file)) {
            PARSER.parse(input, text, new Metadata(), new ParseContext());
        } catch (SAXException | TikaException e) {
            if (WriteLimitReachedException.isWriteLimitReached(e)) {
                throw tooMuchText();
            }
            throw new IOException(e);
        }
        List<Page> pages = new ArrayList<>();
        addIfNotBlank(pages, null, text.toString());
        return new Extracted(pages, null, false);
    }

    private static void addIfNotBlank(List<Page> pages, Integer number, String text) {
        // PDF layout leaves long runs of spaces, which cost tokens. Postgres cannot store the null character.
        String clean = text == null ? "" : text.replace("\u0000", "").replaceAll("[ \\t\\x0B\\f\\r]+", " ")
                .replaceAll("\n\\s*\n+", "\n\n").strip();
        if (!clean.isEmpty()) {
            pages.add(new Page(number, clean));
        }
    }

    private static DocumentException tooMuchText() {
        return new DocumentException("The document has too much text. The limit is about 50 pages.");
    }
}

package com.docchat.document;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.tika.Tika;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.ExtractedTextFormatter;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Component;

/** Turns a file into text. PDFs give one passage per page; Word and text files have no page numbers. */
@Component
class TextExtractor {

    static final String PDF = "application/pdf";
    static final String DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    static final String TEXT = "text/plain";

    static final int MAX_PAGES = 50;
    /** Also stops a small file that expands into a huge amount of text. */
    private static final int MAX_CHARACTERS = 500_000;

    /** pageCount is null when the format has no fixed pages. */
    record Extracted(List<Page> pages, Integer pageCount) {

        String text() {
            return pages.stream().map(Page::text).collect(Collectors.joining("\n\n"));
        }
    }

    record Page(Integer number, String text) {
    }

    private final Tika tika = new Tika();

    /** Decides from the content alone. The stored file has no extension, so its name cannot mislead. */
    String detectType(Path file) throws IOException {
        String type = tika.detect(file);
        if (List.of(PDF, DOCX, TEXT).contains(type)) {
            return type;
        }
        throw new DocumentException("Only PDF, Word (.docx) and plain text files are supported.");
    }

    Extracted extract(Path file, String type) throws IOException {
        Extracted extracted = type.equals(PDF) ? readPdf(file) : readWithTika(file);
        if (extracted.pages().isEmpty()) {
            throw new DocumentException("No text was found. Scanned documents are not supported yet.");
        }
        if (extracted.pages().stream().mapToInt(page -> page.text().length()).sum() > MAX_CHARACTERS) {
            throw tooMuchText();
        }
        return extracted;
    }

    private static Extracted readPdf(Path file) throws IOException {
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
        return new Extracted(pages, pageCount);
    }

    private static Extracted readWithTika(Path file) {
        List<Page> pages = new ArrayList<>();
        try {
            new TikaDocumentReader(new FileSystemResource(file), MAX_CHARACTERS, ExtractedTextFormatter.defaults())
                    .get().forEach(part -> addIfNotBlank(pages, null, part.getText()));
        } catch (IllegalStateException e) {
            throw tooMuchText();
        }
        return new Extracted(pages, null);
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

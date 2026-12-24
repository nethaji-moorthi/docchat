package com.docchat.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.docchat.document.TextExtractor.Page;

/** Needs no database and no AI model. */
class TextExtractorTest {

    @TempDir
    Path folder;

    private final ImageTranscriber transcriber = mock();
    private final TextExtractor extractor = new TextExtractor(transcriber);

    @Test
    void keepsPageNumbersAndSkipsBlankPages() throws Exception {
        var extracted = read(SampleFiles.pdf("First page", "", "Third page"));

        assertThat(extracted.pageCount()).isEqualTo(3);
        assertThat(extracted.pages()).containsExactly(new Page(1, "First page"), new Page(3, "Third page"));
        assertThat(extracted.readFromImage()).isFalse();
        verifyNoInteractions(transcriber);
    }

    @Test
    void readsScannedPagesWithAiAndKeepsEveryPageNumber() throws Exception {
        when(transcriber.transcribe(any(), eq("image/jpeg"))).thenReturn("From page two", "From page four");

        byte[] typed = SampleFiles.pdf("First page", "", "Third page", "", "");
        var extracted = read(SampleFiles.withScannedPages(typed, 2, 4));

        assertThat(extracted.pages()).containsExactly(new Page(1, "First page"), new Page(2, "From page two"),
                new Page(3, "Third page"), new Page(4, "From page four"));
        assertThat(extracted.readFromImage()).isTrue();
        verify(transcriber, times(2)).transcribe(any(), any());
    }

    @Test
    void refusesTooManyScannedPagesBeforeCallingTheModel() throws Exception {
        String[] empty = new String[11];
        Arrays.fill(empty, "");
        assertRefused(SampleFiles.withScannedPages(SampleFiles.pdf(empty), 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11),
                "11 scanned pages. The limit is 10");
        verifyNoInteractions(transcriber);
    }

    @Test
    void readsAPictureOrSaysThatItCannot() throws Exception {
        when(transcriber.transcribe(any(), eq("image/png"))).thenReturn("Opening hours", " ");

        var extracted = read(SampleFiles.png());

        assertThat(extracted.pages()).containsExactly(new Page(null, "Opening hours"));
        assertThat(extracted.readFromImage()).isTrue();
        assertRefused(SampleFiles.png(), "No text was found");
    }

    @Test
    void doesNotHideAScannedPageItCouldNotRead() throws Exception {
        when(transcriber.transcribe(any(), any())).thenReturn("");
        assertRefused(SampleFiles.withScannedPages(SampleFiles.pdf("Text", ""), 2), "scanned page 2");
    }

    @Test
    void readsWordAndTextWithoutPageNumbers() throws Exception {
        assertThat(read(SampleFiles.docx("Hello Word")).pages()).containsExactly(new Page(null, "Hello Word"));
        assertThat(read(bytes("Hello text ☕")).pages()).containsExactly(new Page(null, "Hello text ☕"));
    }

    @Test
    void refusesOtherTypesWhateverTheyAreCalled() {
        byte[] program = Arrays.copyOf(new byte[] {'M', 'Z', (byte) 0x90, 0, 3}, 2000);
        assertRefused(program, "Only PDF");
        assertRefused(bytes("<html><body>Hi</body></html>"), "Only PDF");
    }

    @Test
    void explainsFilesItCannotIndex() throws Exception {
        assertRefused(SampleFiles.pdf("", ""), "No text was found");
        assertRefused(SampleFiles.protectedPdf("secret", "Hidden text"), "password");
        String[] tooMany = new String[51];
        Arrays.fill(tooMany, "text");
        assertRefused(SampleFiles.pdf(tooMany), "51 pages");
        assertRefused(bytes("word ".repeat(110_000)), "too much text");
    }

    @Test
    void everyChunkOfALongPageKeepsThatPage() {
        var indexer = new DocumentIndexer(null, null, null, null, null, 500, 5);
        UUID id = UUID.randomUUID();
        UUID session = UUID.randomUUID();

        var chunks = indexer.split(id, session, "a.pdf",
                java.util.List.of(new Page(1, "Short page."), new Page(7, "A sentence about refunds. ".repeat(400))));

        assertThat(chunks).hasSizeGreaterThan(3);
        assertThat(chunks.getFirst().getMetadata()).containsEntry("page", 1);
        assertThat(chunks.subList(1, chunks.size())).allSatisfy(chunk -> assertThat(chunk.getMetadata())
                .containsEntry("page", 7).containsEntry("documentId", id.toString())
                .containsEntry("sessionId", session.toString()));
    }

    @Test
    void laterChunksRepeatTheTitleOfTheirPage() {
        String body = "This machine needs a drop of oil. ".repeat(200);

        var titled = split("Dough mixer Delta: instructions\n" + body);
        assertThat(titled).hasSizeGreaterThan(2);
        assertThat(titled.getFirst()).startsWith("Dough mixer Delta: instructions")
                .containsOnlyOnce("Dough mixer Delta");
        assertThat(titled.subList(1, titled.size())).allSatisfy(chunk -> assertThat(chunk)
                .startsWith("Dough mixer Delta: instructions\n").containsOnlyOnce("Dough mixer Delta")
                .contains("This machine"));

        // A first line that is a sentence is not a title.
        assertThat(split("Welcome to the shop.\n" + body)).filteredOn(chunk -> chunk.contains("Welcome")).hasSize(1);
        assertThat(split("w ".repeat(60) + "\n" + body)).filteredOn(chunk -> chunk.contains("w w")).hasSize(1);
    }

    private static java.util.List<String> split(String page) {
        return new DocumentIndexer(null, null, null, null, null, 500, 5)
                .split(UUID.randomUUID(), UUID.randomUUID(), "a.pdf", java.util.List.of(new Page(1, page))).stream()
                .map(chunk -> chunk.getText()).toList();
    }

    private void assertRefused(byte[] content, String message) {
        assertThatThrownBy(() -> read(content)).isInstanceOf(DocumentException.class).hasMessageContaining(message);
    }

    private TextExtractor.Extracted read(byte[] content) throws IOException {
        Path file = Files.write(folder.resolve(UUID.randomUUID().toString()), content);
        return extractor.extract(file, extractor.detectType(file));
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}

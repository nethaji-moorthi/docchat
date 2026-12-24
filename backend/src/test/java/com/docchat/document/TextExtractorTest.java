package com.docchat.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

    private final TextExtractor extractor = new TextExtractor();

    @Test
    void keepsPageNumbersAndSkipsBlankPages() throws Exception {
        var extracted = read(SampleFiles.pdf("First page", "", "Third page"));

        assertThat(extracted.pageCount()).isEqualTo(3);
        assertThat(extracted.pages()).containsExactly(new Page(1, "First page"), new Page(3, "Third page"));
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
        assertRefused(SampleFiles.pdf("", ""), "Scanned documents");
        assertRefused(SampleFiles.protectedPdf("secret", "Hidden text"), "password");
        String[] tooMany = new String[51];
        Arrays.fill(tooMany, "text");
        assertRefused(SampleFiles.pdf(tooMany), "51 pages");
        assertRefused(bytes("word ".repeat(110_000)), "too much text");
    }

    @Test
    void everyChunkOfALongPageKeepsThatPage() {
        var indexer = new DocumentIndexer(null);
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

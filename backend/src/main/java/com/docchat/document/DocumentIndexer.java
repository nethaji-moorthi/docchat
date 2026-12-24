package com.docchat.document;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingOptions;
import org.springframework.ai.embedding.TokenCountBatchingStrategy;
import org.springframework.ai.tokenizer.JTokkitTokenCountEstimator;
import org.springframework.ai.tokenizer.TokenCountEstimator;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.docchat.ai.GeminiAccess;
import com.docchat.ai.GeminiBudget;
import com.docchat.document.TextExtractor.Page;

import tools.jackson.databind.json.JsonMapper;

/** Splits text into chunks and keeps their embeddings in the vector store. */
@Component
public class DocumentIndexer {

    /** Small, so that waiting for the limit per minute happens in small steps */
    private static final int BATCH_SIZE = 20;
    private static final int ATTEMPTS = 4;
    /** A longer first line is a sentence, not a title */
    private static final int MAX_TITLE_LENGTH = 100;
    private static final Duration WAIT_AFTER_REFUSAL = Duration.ofSeconds(30);

    public record Match(UUID documentId, String fileName, Integer page, double score, String text) {
    }

    /** A chunk with the numbers that represent its meaning */
    record Embedded(Document chunk, float[] numbers) {
    }

    private final VectorStore vectorStore;
    private final EmbeddingModel embeddingModel;
    private final GeminiBudget budget;
    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final TokenCountEstimator tokens = new JTokkitTokenCountEstimator();
    private final TokenTextSplitter splitter;
    private final int maxResults;

    DocumentIndexer(VectorStore vectorStore, EmbeddingModel embeddingModel, GeminiBudget budget, JdbcTemplate jdbc,
            JsonMapper json, @Value("${docchat.search.chunk-tokens}") int chunkTokens,
            @Value("${docchat.search.results}") int maxResults) {
        this.vectorStore = vectorStore;
        this.embeddingModel = embeddingModel;
        this.budget = budget;
        this.jdbc = jdbc;
        this.json = json;
        // A tenth is repeated between neighbours, so a sentence at a boundary keeps its context.
        this.splitter = TokenTextSplitter.builder()
                .withChunkSize(chunkTokens).withChunkOverlap(chunkTokens / 10).build();
        this.maxResults = maxResults;
    }

    /** Each page is split on its own, so every chunk belongs to exactly one page. */
    List<Document> split(UUID documentId, UUID sessionId, String fileName, List<Page> pages) {
        List<Document> chunks = new ArrayList<>();
        for (Page page : pages) {
            Map<String, Object> metadata = new HashMap<>(Map.of("documentId", documentId.toString(),
                    "sessionId", sessionId.toString(), "fileName", fileName));
            if (page.number() != null) {
                metadata.put("page", page.number());
            }
            chunks.addAll(withTitle(page.text(), splitter.split(new Document(page.text(), metadata))));
        }
        return chunks;
    }

    /**
     * Repeats the page's title in its later chunks. Without it, a chunk that says "this machine" matches no question
     * about the machine, and the model cannot tell which one is meant.
     */
    private static List<Document> withTitle(String pageText, List<Document> chunks) {
        String title = pageText.strip().lines().findFirst().orElse("").strip();
        if (title.isEmpty() || title.length() > MAX_TITLE_LENGTH || title.endsWith(".")) {
            return chunks;
        }
        List<Document> titled = new ArrayList<>(chunks);
        for (int i = 1; i < titled.size(); i++) {
            Document chunk = titled.get(i);
            titled.set(i, chunk.mutate().text(title + "\n\u2026 " + chunk.getText().strip()).build());
        }
        return titled;
    }

    /** Asks Gemini for the embeddings, no faster than the free limit allows. */
    List<Embedded> embed(List<Document> chunks) {
        budget.takeUpload(chunks.size());
        List<Embedded> embedded = new ArrayList<>();
        for (int start = 0; start < chunks.size(); start += BATCH_SIZE) {
            List<Document> batch = chunks.subList(start, Math.min(start + BATCH_SIZE, chunks.size()));
            List<float[]> numbers = embedBatch(batch);
            for (int i = 0; i < batch.size(); i++) {
                embedded.add(new Embedded(batch.get(i), numbers.get(i)));
            }
        }
        return embedded;
    }

    private List<float[]> embedBatch(List<Document> batch) {
        int size = batch.stream().mapToInt(chunk -> tokens.estimate(chunk.getText())).sum();
        for (int attempt = 1;; attempt++) {
            budget.awaitEmbedding(batch.size(), size);
            try {
                return embeddingModel.embed(batch, EmbeddingOptions.builder().build(),
                        new TokenCountBatchingStrategy());
            } catch (RuntimeException e) {
                if (attempt == ATTEMPTS || !GeminiAccess.isRateLimit(e)) {
                    throw e;
                }
                budget.pause(WAIT_AFTER_REFUSAL);
            }
        }
    }

    /** Writes the same columns as Spring AI's own store, which can only embed and write in one step. */
    void store(List<Embedded> embedded) {
        jdbc.batchUpdate("""
                INSERT INTO vector_store (id, content, metadata, embedding) VALUES (?, ?, ?::jsonb, ?::vector)""",
                embedded, BATCH_SIZE, (row, item) -> {
                    row.setObject(1, UUID.fromString(item.chunk().getId()));
                    row.setString(2, item.chunk().getText());
                    row.setString(3, json.writeValueAsString(item.chunk().getMetadata()));
                    row.setString(4, Arrays.toString(item.numbers()));
                });
    }

    /** The chunks closest in meaning to the question, from these documents of this session only. */
    public List<Match> search(UUID sessionId, String question, List<UUID> documentIds) {
        if (documentIds.isEmpty()) {
            return List.of();
        }
        budget.takeSearch();
        var filter = new FilterExpressionBuilder();
        var allowed = filter.and(filter.eq("sessionId", sessionId.toString()),
                filter.in("documentId", documentIds.stream().<Object>map(UUID::toString).toList()));
        return vectorStore.similaritySearch(SearchRequest.builder().query(question).topK(maxResults)
                .filterExpression(allowed.build()).build()).stream().map(DocumentIndexer::toMatch).toList();
    }

    private static Match toMatch(Document chunk) {
        Map<String, Object> metadata = chunk.getMetadata();
        Integer page = metadata.get("page") instanceof Number number ? number.intValue() : null;
        double score = chunk.getScore() == null ? 0 : chunk.getScore();
        return new Match(UUID.fromString((String) metadata.get("documentId")), (String) metadata.get("fileName"),
                page, score, chunk.getText());
    }
}

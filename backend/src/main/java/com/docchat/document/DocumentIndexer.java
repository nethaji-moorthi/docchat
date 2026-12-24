package com.docchat.document;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Component;

import com.docchat.document.TextExtractor.Page;

/** Splits text into chunks and keeps their embeddings in the vector store. */
@Component
public class DocumentIndexer {

    static final int CHUNK_TOKENS = 500;
    /** Repeated between neighbours, so a sentence at a boundary keeps its context. */
    private static final int OVERLAP_TOKENS = 50;
    /** Texts sent to Gemini in one call */
    private static final int BATCH_SIZE = 50;
    private static final int MAX_RESULTS = 5;

    public record Match(UUID documentId, String fileName, Integer page, double score, String text) {
    }

    private final VectorStore vectorStore;
    private final TokenTextSplitter splitter = TokenTextSplitter.builder()
            .withChunkSize(CHUNK_TOKENS).withChunkOverlap(OVERLAP_TOKENS).build();

    DocumentIndexer(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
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
            chunks.addAll(splitter.split(new Document(page.text(), metadata)));
        }
        return chunks;
    }

    void store(List<Document> chunks) {
        for (int start = 0; start < chunks.size(); start += BATCH_SIZE) {
            vectorStore.add(chunks.subList(start, Math.min(start + BATCH_SIZE, chunks.size())));
        }
    }

    /** The chunks closest in meaning to the question, from this session only. No document IDs means all of them. */
    public List<Match> search(UUID sessionId, String question, List<UUID> documentIds) {
        var filter = new FilterExpressionBuilder();
        var allowed = filter.eq("sessionId", sessionId.toString());
        if (!documentIds.isEmpty()) {
            allowed = filter.and(allowed,
                    filter.in("documentId", documentIds.stream().<Object>map(UUID::toString).toList()));
        }
        return vectorStore.similaritySearch(SearchRequest.builder().query(question).topK(MAX_RESULTS)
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

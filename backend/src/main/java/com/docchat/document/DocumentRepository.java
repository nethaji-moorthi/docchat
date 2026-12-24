package com.docchat.document;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class DocumentRepository {

    private final JdbcClient jdbc;

    DocumentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void insert(UUID id, UUID sessionId, String fileName, String contentType, long sizeBytes) {
        jdbc.sql("""
                INSERT INTO document (id, session_id, file_name, content_type, size_bytes, status)
                VALUES (?, ?, ?, ?, ?, 'PROCESSING')""")
                .params(id, sessionId, fileName, contentType, sizeBytes).update();
    }

    List<DocumentInfo> findBySession(UUID sessionId) {
        return jdbc.sql("""
                SELECT id, file_name, content_type, size_bytes, status, error, page_count, created_at
                FROM document WHERE session_id = ? ORDER BY created_at""")
                .param(sessionId)
                .query((row, n) -> new DocumentInfo(row.getObject("id", UUID.class), row.getString("file_name"),
                        row.getString("content_type"), row.getLong("size_bytes"),
                        DocumentInfo.Status.valueOf(row.getString("status")), row.getString("error"),
                        row.getObject("page_count", Integer.class),
                        row.getObject("created_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    void markReady(UUID id, Integer pageCount, String extractedText) {
        jdbc.sql("UPDATE document SET status = 'READY', page_count = ?, extracted_text = ? WHERE id = ?")
                .params(pageCount, extractedText, id).update();
    }

    void markFailed(UUID id, String error) {
        jdbc.sql("UPDATE document SET status = 'FAILED', error = ? WHERE id = ?").params(error, id).update();
    }

    /** The work queue lives in memory, so anything still processing at startup was lost. */
    int failInterrupted() {
        return jdbc.sql("""
                UPDATE document SET status = 'FAILED', error = 'The server restarted. Please upload the file again.'
                WHERE status = 'PROCESSING'""").update();
    }
}

package com.docchat.document;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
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
                SELECT id, file_name, content_type, size_bytes, status, error, page_count, read_from_image,
                       created_at
                FROM document WHERE session_id = ? AND created_at > now() - interval '24 hours'
                ORDER BY created_at""")
                .param(sessionId)
                .query((row, n) -> new DocumentInfo(row.getObject("id", UUID.class), row.getString("file_name"),
                        row.getString("content_type"), row.getLong("size_bytes"),
                        DocumentInfo.Status.valueOf(row.getString("status")), row.getString("error"),
                        row.getObject("page_count", Integer.class), row.getBoolean("read_from_image"),
                        row.getObject("created_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    Optional<DocumentText> findText(UUID sessionId, UUID id) {
        return jdbc.sql("""
                SELECT file_name, status, extracted_text FROM document
                WHERE session_id = ? AND id = ? AND created_at > now() - interval '24 hours'""")
                .params(sessionId, id)
                .query((row, n) -> new DocumentText(row.getString("file_name"),
                        DocumentInfo.Status.valueOf(row.getString("status")), row.getString("extracted_text")))
                .optional();
    }

    void markReady(UUID id, TextExtractor.Extracted extracted) {
        jdbc.sql("""
                UPDATE document SET status = 'READY', page_count = ?, read_from_image = ?, extracted_text = ?
                WHERE id = ?""")
                .params(extracted.pageCount(), extracted.readFromImage(), extracted.text(), id).update();
    }

    void markFailed(UUID id, String error) {
        jdbc.sql("UPDATE document SET status = 'FAILED', error = ? WHERE id = ?").params(error, id).update();
    }

    /** The chunks go too, through the foreign key. Returns false if this session has no such document. */
    boolean delete(UUID sessionId, UUID id) {
        return jdbc.sql("DELETE FROM document WHERE session_id = ? AND id = ?").params(sessionId, id).update() > 0;
    }

    /** The chunks go too, through the foreign key. */
    List<DocumentDeleted> deleteExpired() {
        return jdbc.sql("""
                DELETE FROM document WHERE created_at <= now() - interval '24 hours' RETURNING session_id, id""")
                .query((row, n) -> new DocumentDeleted(row.getObject("session_id", UUID.class),
                        row.getObject("id", UUID.class))).list();
    }

    /** The work queue lives in memory, so anything still processing at startup was lost. */
    int failInterrupted() {
        return jdbc.sql("""
                UPDATE document SET status = 'FAILED', error = 'The server restarted. Please upload the file again.'
                WHERE status = 'PROCESSING'""").update();
    }
}

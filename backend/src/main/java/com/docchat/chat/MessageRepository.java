package com.docchat.chat;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.docchat.document.DocumentDeleted;
import com.docchat.document.RetentionCheck;

import tools.jackson.databind.json.JsonMapper;

@Repository
class MessageRepository {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    MessageRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** One statement, so a question is never saved without its answer. */
    void save(UUID sessionId, String question, String answer, List<Source> sources, List<String> steps) {
        jdbc.sql("""
                INSERT INTO message (session_id, role, content, sources, steps)
                VALUES (?, 'USER', ?, '[]', '[]'), (?, 'ASSISTANT', ?, ?::jsonb, ?::jsonb)""")
                .params(sessionId, question, sessionId, answer, json.writeValueAsString(sources),
                        json.writeValueAsString(steps)).update();
    }

    void deleteAll(UUID sessionId) {
        jdbc.sql("DELETE FROM message WHERE session_id = ?").param(sessionId).update();
    }

    /** Removes the quoted passages of a deleted document, but keeps its name so the numbering still makes sense. */
    @EventListener
    void removePassages(DocumentDeleted deleted) {
        String id = deleted.documentId().toString();
        jdbc.sql("""
                UPDATE message SET sources = (
                    SELECT jsonb_agg(CASE WHEN source ->> 'documentId' = ? THEN source || '{"text": null}'
                                     ELSE source END ORDER BY position)
                    FROM jsonb_array_elements(sources) WITH ORDINALITY AS cited (source, position))
                WHERE session_id = ? AND sources @> jsonb_build_array(jsonb_build_object('documentId', ?::text))""")
                .params(id, deleted.sessionId(), id).update();
    }

    @EventListener(RetentionCheck.class)
    void deleteExpired() {
        jdbc.sql("DELETE FROM message WHERE created_at <= now() - interval '24 hours'").update();
    }

    /** The latest messages, oldest first. */
    List<ChatMessage> findLatest(UUID sessionId, int limit) {
        return jdbc.sql("""
                SELECT * FROM (SELECT * FROM message WHERE session_id = ?
                    AND created_at > now() - interval '24 hours' ORDER BY id DESC LIMIT ?) latest
                ORDER BY id""")
                .params(sessionId, limit)
                .query((row, n) -> new ChatMessage(ChatMessage.Role.valueOf(row.getString("role")),
                        row.getString("content"), List.of(json.readValue(row.getString("sources"), Source[].class)),
                        List.of(json.readValue(row.getString("steps"), String[].class)),
                        row.getObject("created_at", OffsetDateTime.class).toInstant()))
                .list();
    }
}

package com.docchat.chat;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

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
    void save(UUID sessionId, String question, String answer, List<Source> sources) {
        jdbc.sql("""
                INSERT INTO message (session_id, role, content, sources)
                VALUES (?, 'USER', ?, '[]'), (?, 'ASSISTANT', ?, ?::jsonb)""")
                .params(sessionId, question, sessionId, answer, json.writeValueAsString(sources)).update();
    }

    /** The latest messages, oldest first. */
    List<ChatMessage> findLatest(UUID sessionId, int limit) {
        return jdbc.sql("""
                SELECT * FROM (SELECT * FROM message WHERE session_id = ? ORDER BY id DESC LIMIT ?) latest
                ORDER BY id""")
                .params(sessionId, limit)
                .query((row, n) -> new ChatMessage(ChatMessage.Role.valueOf(row.getString("role")),
                        row.getString("content"), List.of(json.readValue(row.getString("sources"), Source[].class)),
                        row.getObject("created_at", OffsetDateTime.class).toInstant()))
                .list();
    }
}

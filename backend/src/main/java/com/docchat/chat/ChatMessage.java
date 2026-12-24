package com.docchat.chat;

import java.time.Instant;
import java.util.List;

/** One saved message of a conversation. */
public record ChatMessage(Role role, String text, List<Source> sources, Instant createdAt) {

    public enum Role {
        USER, ASSISTANT
    }
}

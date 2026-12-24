package com.docchat.chat;

import java.time.Instant;
import java.util.List;

/** One saved message of a conversation. The steps show how an answer was found. */
public record ChatMessage(Role role, String text, List<Source> sources, List<String> steps, Instant createdAt) {

    public enum Role {
        USER, ASSISTANT
    }
}

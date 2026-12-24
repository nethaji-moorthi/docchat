package com.docchat.chat;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Without document IDs, all of the session's documents are searched. */
public record ChatRequest(@NotBlank @Size(max = 4000) String message, @Size(max = 20) List<UUID> documentIds) {

    public ChatRequest {
        documentIds = documentIds == null ? List.of() : List.copyOf(documentIds);
    }
}

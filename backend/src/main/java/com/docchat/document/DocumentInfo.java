package com.docchat.document;

import java.time.Instant;
import java.util.UUID;

/** What the visitor sees about an uploaded file. */
public record DocumentInfo(UUID id, String fileName, String contentType, long sizeBytes, Status status, String error,
        Integer pageCount, Instant createdAt) {

    public enum Status {
        PROCESSING, READY, FAILED
    }
}

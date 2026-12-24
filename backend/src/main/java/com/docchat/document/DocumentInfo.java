package com.docchat.document;

import java.time.Instant;
import java.util.UUID;

/** What the visitor sees about an uploaded file. readFromImage warns that AI read some text from a picture. */
public record DocumentInfo(UUID id, String fileName, String contentType, long sizeBytes, Status status, String error,
        Integer pageCount, boolean readFromImage, Instant createdAt) {

    public enum Status {
        PROCESSING, READY, FAILED
    }
}

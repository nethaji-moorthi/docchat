package com.docchat.chat;

import java.util.UUID;

/**
 * A passage that an answer cited as [number], with its full text so the visitor can check it.
 * The page is null for files without fixed pages, and the text once the document is deleted.
 */
public record Source(int number, UUID documentId, String fileName, Integer page, String text) {
}

package com.docchat.chat;

import java.util.UUID;

/** A passage that an answer cited as [number]. The page is null for files without fixed pages. */
public record Source(int number, UUID documentId, String fileName, Integer page, String extract) {
}

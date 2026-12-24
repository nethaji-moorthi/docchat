package com.docchat.document;

/** A document's full text, which is null until it is READY. */
public record DocumentText(String fileName, DocumentInfo.Status status, String text) {
}

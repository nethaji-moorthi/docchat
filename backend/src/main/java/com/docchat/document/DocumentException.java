package com.docchat.document;

/** A problem with the visitor's file. The message is shown to them. */
class DocumentException extends RuntimeException {

    DocumentException(String message) {
        super(message);
    }
}

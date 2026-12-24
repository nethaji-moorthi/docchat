package com.docchat.document;

import java.util.UUID;

/** Published in the same transaction as the deletion, so other data copied from the document goes with it. */
public record DocumentDeleted(UUID sessionId, UUID documentId) {
}

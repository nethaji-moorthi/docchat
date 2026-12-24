package com.docchat.document;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.docchat.ai.GeminiAccess;
import com.docchat.ai.VisitorLimits;

import jakarta.annotation.PreDestroy;

/** Accepts files, then indexes them one at a time in the background to stay within a small server's memory. */
@Service
public class DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);
    private static final int MAX_WAITING = 20;

    private final DocumentRepository documents;
    private final TextExtractor extractor;
    private final DocumentIndexer indexer;
    private final GeminiAccess gemini;
    private final VisitorLimits visitors;
    private final TransactionTemplate transaction;
    private final ApplicationEventPublisher events;
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(MAX_WAITING), Thread.ofPlatform().name("indexer").daemon().factory());

    DocumentService(DocumentRepository documents, TextExtractor extractor, DocumentIndexer indexer,
            GeminiAccess gemini, VisitorLimits visitors, TransactionTemplate transaction,
            ApplicationEventPublisher events) {
        this.documents = documents;
        this.extractor = extractor;
        this.indexer = indexer;
        this.gemini = gemini;
        this.visitors = visitors;
        this.transaction = transaction;
        this.events = events;
    }

    /** Returns as soon as the file is accepted. Its status shows when indexing has finished. */
    UUID accept(UUID sessionId, String address, MultipartFile upload) throws IOException {
        gemini.requireConfigured();
        UUID id = UUID.randomUUID();
        String fileName = cleanName(upload.getOriginalFilename());
        Path file = Files.createTempFile("docchat-", "");
        boolean queued = false;
        try {
            upload.transferTo(file);
            String type = extractor.detectType(file);
            visitors.takeUpload(address, list(sessionId).stream()
                    .filter(document -> document.status() != DocumentInfo.Status.FAILED).count());
            documents.insert(id, sessionId, fileName, type, upload.getSize());
            try {
                worker.execute(() -> index(id, sessionId, fileName, type, file));
                queued = true;
            } catch (RejectedExecutionException e) {
                documents.markFailed(id, "The server is busy.");
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Too many files are waiting. Please try again in a few minutes.");
            }
            return id;
        } finally {
            if (!queued) {
                Files.deleteIfExists(file);
            }
        }
    }

    private void index(UUID id, UUID sessionId, String fileName, String type, Path file) {
        try {
            var extracted = extractor.extract(file, type);
            var chunks = indexer.split(id, sessionId, fileName, extracted.pages());
            visitors.takeChunks(sessionId, chunks.size());
            // Can wait a minute for Google's limit, so it must not hold a database connection.
            var embedded = indexer.embed(chunks);
            // All or nothing: a failure part-way leaves no chunks, and none are searchable before READY.
            transaction.executeWithoutResult(tx -> {
                indexer.store(embedded);
                documents.markReady(id, extracted);
            });
            log.info("Indexed document {} as {} chunks", id, chunks.size());
        } catch (DocumentException e) {
            documents.markFailed(id, e.getMessage());
        } catch (DataAccessException e) {
            // The full error would write the document's text to the log. This also happens if it was just deleted.
            log.warn("Could not store document {}: {}", id, e.getClass().getSimpleName());
            documents.markFailed(id, "The file could not be saved. Please try again.");
        } catch (Exception e) {
            log.warn("Could not index document {}", id, e);
            documents.markFailed(id, GeminiAccess.isGeminiError(e) ? GeminiAccess.visitorMessage(e)
                    : "The file could not be read.");
        } finally {
            deleteQuietly(file);
        }
    }

    public List<DocumentInfo> list(UUID sessionId) {
        return documents.findBySession(sessionId);
    }

    /** If the file is still being indexed, storing its chunks then fails, because the document is gone. */
    void delete(UUID sessionId, UUID documentId) {
        transaction.executeWithoutResult(tx -> {
            if (!documents.delete(sessionId, documentId)) {
                throw notFound();
            }
            events.publishEvent(new DocumentDeleted(sessionId, documentId));
        });
    }

    /** The documents that can be searched now. No document IDs means all of the session's documents. */
    public List<UUID> readyIds(UUID sessionId, List<UUID> documentIds) {
        return list(sessionId).stream().filter(document -> document.status() == DocumentInfo.Status.READY)
                .map(DocumentInfo::id).filter(id -> documentIds.isEmpty() || documentIds.contains(id)).toList();
    }

    /** Another session's document looks exactly like one that does not exist. */
    public DocumentText readyText(UUID sessionId, UUID documentId) {
        DocumentText document = documents.findText(sessionId, documentId).orElseThrow(DocumentService::notFound);
        if (document.status() != DocumentInfo.Status.READY) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This document is not ready.");
        }
        return document;
    }

    @EventListener(ApplicationReadyEvent.class)
    void failInterrupted() {
        int count = documents.failInterrupted();
        if (count > 0) {
            log.warn("Marked {} interrupted documents as failed", count);
        }
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }

    /** Some browsers send a full path. The name is only ever displayed, never used to open a file. */
    private static String cleanName(String original) {
        String name = original == null ? "" : original.substring(
                Math.max(original.lastIndexOf('/'), original.lastIndexOf('\\')) + 1).replaceAll("\\p{Cntrl}", "").strip();
        return name.isEmpty() ? "document" : name.substring(0, Math.min(name.length(), 200));
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found.");
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("Could not delete temporary file {}", file, e);
        }
    }
}

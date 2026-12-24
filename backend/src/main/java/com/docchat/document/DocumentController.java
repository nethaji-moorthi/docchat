package com.docchat.document;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.docchat.ai.GeminiAccess;
import com.docchat.ai.LimitReachedException;
import com.docchat.ai.VisitorLimits;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The session ID is a random UUID kept by the browser. It is the only thing separating visitors' documents. */
@RestController
class DocumentController {

    static final String SESSION = "X-Session-Id";
    private static final Logger log = LoggerFactory.getLogger(DocumentController.class);

    record SearchQuery(@NotBlank @Size(max = 1000) String query) {
    }

    private final DocumentService documents;
    private final DocumentIndexer indexer;
    private final GeminiAccess gemini;
    private final VisitorLimits visitors;

    DocumentController(DocumentService documents, DocumentIndexer indexer, GeminiAccess gemini,
            VisitorLimits visitors) {
        this.documents = documents;
        this.indexer = indexer;
        this.gemini = gemini;
        this.visitors = visitors;
    }

    @PostMapping("/api/documents")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Map<String, Object> upload(@RequestHeader(SESSION) UUID sessionId, @RequestParam MultipartFile file,
            HttpServletRequest http) throws IOException {
        UUID id = documents.accept(sessionId, visitors.addressOf(http), file);
        return Map.of("id", id, "status", DocumentInfo.Status.PROCESSING);
    }

    @GetMapping("/api/documents")
    List<DocumentInfo> list(@RequestHeader(SESSION) UUID sessionId) {
        return documents.list(sessionId);
    }

    @DeleteMapping("/api/documents/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@RequestHeader(SESSION) UUID sessionId, @PathVariable UUID id) {
        documents.delete(sessionId, id);
    }

    @PostMapping("/api/search")
    List<DocumentIndexer.Match> search(@RequestHeader(SESSION) UUID sessionId, @Valid @RequestBody SearchQuery body,
            HttpServletRequest http) {
        gemini.requireConfigured();
        visitors.takeQuestion(sessionId, visitors.addressOf(http));
        try {
            return indexer.search(sessionId, body.query(), documents.readyIds(sessionId, List.of()));
        } catch (LimitReachedException e) {
            throw e;
        } catch (RuntimeException e) {
            if (!GeminiAccess.isGeminiError(e)) {
                throw e;
            }
            log.warn("Search failed", e);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, GeminiAccess.visitorMessage(e));
        }
    }

    @ExceptionHandler
    ProblemDetail unsupported(DocumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNSUPPORTED_MEDIA_TYPE, e.getMessage());
    }
}

package com.docchat.chat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.docchat.ai.GeminiAccess;
import com.docchat.ai.VisitorLimits;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import reactor.core.publisher.Flux;

/**
 * Streams answers as server-sent events: "tool" for each step the model takes, many "token" events,
 * one "sources", then "done". Or "error" at any point.
 * Text is wrapped in JSON because plain event data would lose leading spaces and line breaks.
 */
@RestController
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);
    private static final String SESSION = "X-Session-Id";

    private final ChatService chatService;
    private final VisitorLimits visitors;

    public ChatController(ChatService chatService, VisitorLimits visitors) {
        this.chatService = chatService;
        this.visitors = visitors;
    }

    @PostMapping(path = "/api/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Object>> chat(@RequestHeader(SESSION) UUID sessionId,
            @Valid @RequestBody ChatRequest request, HttpServletRequest http) {
        return toEvents(chatService.answer(sessionId, visitors.addressOf(http), request.message(),
                request.documentIds()));
    }

    @PostMapping(path = "/api/documents/{id}/summary", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Object>> summarise(@RequestHeader(SESSION) UUID sessionId, @PathVariable UUID id,
            HttpServletRequest http) {
        return toEvents(chatService.summarise(sessionId, visitors.addressOf(http), id));
    }

    @GetMapping("/api/messages")
    public List<ChatMessage> messages(@RequestHeader(SESSION) UUID sessionId) {
        return chatService.conversation(sessionId);
    }

    @DeleteMapping("/api/messages")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void startAgain(@RequestHeader(SESSION) UUID sessionId) {
        chatService.startAgain(sessionId);
    }

    private static Flux<ServerSentEvent<Object>> toEvents(Flux<ChatService.Event> events) {
        return events.map(event -> event(event.name(), event.data()))
                .concatWith(Flux.just(event("done", Map.of())))
                .onErrorResume(error -> {
                    log.warn("Chat request failed", error);
                    return Flux.just(event("error", Map.of("message", GeminiAccess.visitorMessage(error))));
                });
    }

    private static ServerSentEvent<Object> event(String name, Object data) {
        return ServerSentEvent.builder(data).event(name).build();
    }
}

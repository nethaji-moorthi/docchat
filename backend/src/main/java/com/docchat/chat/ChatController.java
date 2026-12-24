package com.docchat.chat;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.docchat.ai.GeminiAccess;

import jakarta.validation.Valid;
import reactor.core.publisher.Flux;

/**
 * Streams answers as server-sent events: many "token" events, then one "done" or "error".
 * Text is wrapped in JSON because plain event data would lose leading spaces and line breaks.
 */
@RestController
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping(path = "/api/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Map<String, String>>> chat(@Valid @RequestBody ChatRequest request) {
        return chatService.answer(request.message())
                .map(text -> event("token", Map.of("text", text)))
                .concatWith(Flux.just(event("done", Map.of())))
                .onErrorResume(error -> {
                    log.warn("Chat request failed", error);
                    return Flux.just(event("error", Map.of("message", GeminiAccess.visitorMessage(error))));
                });
    }

    private static ServerSentEvent<Map<String, String>> event(String name, Map<String, String> data) {
        return ServerSentEvent.builder(data).event(name).build();
    }
}

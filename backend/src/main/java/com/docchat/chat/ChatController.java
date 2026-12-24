package com.docchat.chat;

import java.util.Map;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.google.genai.errors.ApiException;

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
                .onErrorResume(error -> Flux.just(event("error", Map.of("message", describe(error)))));
    }

    private static ServerSentEvent<Map<String, String>> event(String name, Map<String, String> data) {
        return ServerSentEvent.builder(data).event(name).build();
    }

    /** Keeps provider details in the server log and gives the visitor a plain message. */
    private static String describe(Throwable error) {
        log.warn("Chat request failed", error);
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ApiException api && api.code() == 429) {
                return "The free AI limit has been reached. Please try again later.";
            }
            if (cause instanceof TimeoutException || cause instanceof ApiException busy && busy.code() == 503) {
                return "The AI model is busy right now. Please try again in a few minutes.";
            }
        }
        return "The AI model could not answer. Please try again.";
    }
}

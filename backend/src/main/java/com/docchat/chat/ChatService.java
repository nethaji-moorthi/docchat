package com.docchat.chat;

import java.time.Duration;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

@Service
public class ChatService {

    /** The system prompt: standing instructions sent to the model with every question. */
    private static final String SYSTEM_PROMPT = """
            You are DocChat, a helpful assistant.
            Answer clearly and briefly. If you are not sure about something, say so instead of guessing.
            """;

    private final ChatClient chatClient;
    private final boolean configured;
    private final Duration timeout;

    public ChatService(ChatClient.Builder builder, @Value("${docchat.ai.api-key}") String apiKey,
            @Value("${docchat.ai.timeout}") Duration timeout) {
        this.chatClient = builder.defaultSystem(SYSTEM_PROMPT).build();
        this.configured = !apiKey.isBlank();
        this.timeout = timeout;
    }

    /** Returns the answer piece by piece, as the model writes it. Fails if the model goes quiet for too long. */
    public Flux<String> answer(String question) {
        if (!configured) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The AI model is not configured.");
        }
        return chatClient.prompt().user(question).stream().content()
                // The Gemini client blocks while it waits, so keep it off the web request thread.
                .subscribeOn(Schedulers.boundedElastic())
                .timeout(timeout);
    }
}

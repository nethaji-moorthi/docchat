package com.docchat.ai;

import org.springframework.ai.google.genai.embedding.GoogleGenAiEmbeddingConnectionDetails;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;

/**
 * Replaces Spring AI's own Gemini connections, which stop the app from starting when the key is blank.
 * The key is checked before each call, so the placeholder is never sent to Google.
 * Uses Environment because these beans are created before @Value placeholders can be resolved.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({GeminiLimits.class, VisitorSettings.class})
class GeminiConfig {

    private static final int EMBEDDING_TIMEOUT_MS = 30_000;

    @Bean
    static Client geminiClient(Environment environment) {
        return Client.builder().apiKey(keyOrPlaceholder(environment)).build();
    }

    /** Spring AI connects separately for embeddings. The time limit stops one stalled call from blocking the queue. */
    @Bean
    static GoogleGenAiEmbeddingConnectionDetails geminiEmbeddingConnection(Environment environment) {
        String apiKey = keyOrPlaceholder(environment);
        Client client = Client.builder().apiKey(apiKey)
                .httpOptions(HttpOptions.builder().timeout(EMBEDDING_TIMEOUT_MS).build()).build();
        return GoogleGenAiEmbeddingConnectionDetails.builder().apiKey(apiKey).genAiClient(client).build();
    }

    private static String keyOrPlaceholder(Environment environment) {
        String apiKey = environment.getProperty("docchat.ai.api-key", "");
        return apiKey.isBlank() ? "not-configured" : apiKey;
    }
}

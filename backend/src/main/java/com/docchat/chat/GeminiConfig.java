package com.docchat.chat;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import com.google.genai.Client;

/**
 * Replaces Spring AI's own Gemini client, which stops the app from starting when the key is blank.
 * ChatService checks the key before each call, so the placeholder is never sent to Google.
 */
@Configuration(proxyBeanMethods = false)
class GeminiConfig {

    /** Uses Environment because this bean is created before @Value placeholders can be resolved. */
    @Bean
    static Client geminiClient(Environment environment) {
        String apiKey = environment.getProperty("docchat.ai.api-key", "");
        return Client.builder().apiKey(apiKey.isBlank() ? "not-configured" : apiKey).build();
    }
}

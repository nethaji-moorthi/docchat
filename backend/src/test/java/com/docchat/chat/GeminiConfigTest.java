package com.docchat.chat;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.google.genai.Client;

/** The client is created very early in startup, when a @Value placeholder may not be resolved yet. */
@SpringBootTest(properties = "GEMINI_API_KEY=test-key")
class GeminiConfigTest {

    @Autowired
    private Client client;

    @Test
    void givesTheConfiguredKeyToGemini() {
        assertThat(client.apiKey()).isEqualTo("test-key");
    }
}

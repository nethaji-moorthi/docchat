package com.docchat.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.locks.LockSupport;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.docchat.ai.GeminiAccess;
import com.google.genai.errors.ClientException;
import com.google.genai.errors.ServerException;

import reactor.core.publisher.Flux;

/** The AI model is replaced by a mock, so these tests need no key and use none of the free quota. */
@WebMvcTest(controllers = ChatController.class, properties = {"docchat.ai.api-key=test", "docchat.ai.timeout=1s"})
@Import({ChatService.class, GeminiAccess.class})
class ChatControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ChatModel chatModel;

    @BeforeEach
    void setUp() {
        ChatOptions options = ChatOptions.builder().build();
        when(chatModel.getOptions()).thenReturn(options);
        when(chatModel.getDefaultOptions()).thenReturn(options);
    }

    @Test
    void streamsTheAnswerInPiecesAndKeepsSpacing() throws Exception {
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(piece("Hello"), piece(" world\n")));

        String body = ask("Hi there");

        assertThat(body).contains("event:token", "{\"text\":\"Hello\"}", "{\"text\":\" world\\n\"}");
        assertThat(body.strip()).endsWith("event:done\ndata: {}");
        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).stream(prompt.capture());
        assertThat(prompt.getValue().getContents()).contains("You are DocChat", "Hi there");
    }

    @Test
    void explainsWhenTheFreeLimitIsReached() throws Exception {
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.error(
                new RuntimeException(new ClientException(429, "RESOURCE_EXHAUSTED", "secret provider detail"))));

        assertThat(ask("Hi")).contains("event:error", "free AI limit").doesNotContain("secret provider detail");
    }

    @Test
    void explainsWhenTheModelIsOverloadedOrSilent() throws Exception {
        when(chatModel.stream(any(Prompt.class)))
                .thenReturn(Flux.error(new RuntimeException(new ServerException(503, "UNAVAILABLE", "high demand"))))
                // Like the real Gemini client, this blocks the calling thread while it waits.
                .thenReturn(Flux.defer(() -> {
                    LockSupport.parkNanos(Duration.ofSeconds(6).toNanos());
                    return Flux.just(piece("too late"));
                }));

        assertThat(ask("Overloaded")).contains("event:error", "busy right now");
        assertThat(assertTimeout(Duration.ofSeconds(4), () -> ask("Silent")))
                .contains("event:error", "busy right now");
    }

    @Test
    void rejectsBlankAndOversizedQuestions() throws Exception {
        for (String message : List.of("  ", "x".repeat(4001))) {
            mvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"message\":\"" + message + "\"}")).andExpect(status().isBadRequest());
        }
    }

    private String ask(String message) throws Exception {
        var started = mvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"" + message + "\"}")).andExpect(request().asyncStarted()).andReturn();
        return mvc.perform(asyncDispatch(started)).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();
    }

    @TestConfiguration
    static class ChatClientSetup {

        @Bean
        ChatClient.Builder chatClientBuilder(ChatModel chatModel) {
            return ChatClient.builder(chatModel);
        }
    }

    private static ChatResponse piece(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }
}

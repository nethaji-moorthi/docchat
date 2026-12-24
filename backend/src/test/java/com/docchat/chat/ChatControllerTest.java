package com.docchat.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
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
import com.docchat.ai.GeminiBudget;
import com.docchat.ai.VisitorLimits;
import com.docchat.document.DocumentIndexer;
import com.docchat.document.DocumentIndexer.Match;
import com.docchat.document.DocumentInfo;
import com.docchat.document.DocumentService;
import com.docchat.document.DocumentText;
import com.google.genai.errors.ClientException;
import com.google.genai.errors.ServerException;

import reactor.core.publisher.Flux;

/** The AI model is replaced by a mock, so no key or free quota is needed. AgentTest covers the tools. */
@WebMvcTest(controllers = ChatController.class, properties = {"docchat.ai.api-key=test", "docchat.ai.enabled=true",
        "docchat.ai.timeout=1s",
        "docchat.ai.summary-max-characters=100", "docchat.ai.agent=false", "docchat.visitor.answers-at-once=1"})
@Import({ChatService.class, GeminiAccess.class})
class ChatControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ChatModel chatModel;

    @MockitoBean
    private DocumentService documents;

    @MockitoBean
    private DocumentIndexer indexer;

    @MockitoBean
    private MessageRepository messages;

    @MockitoBean
    private GeminiBudget budget;

    @MockitoBean
    private VisitorLimits visitors;

    private final UUID session = UUID.randomUUID();
    private final List<UUID> ready = List.of(UUID.randomUUID());

    @BeforeEach
    void setUp() {
        when(documents.readyIds(session, List.of())).thenReturn(ready);
        when(indexer.search(eq(session), any(), eq(ready))).thenReturn(List.of(
                new Match(UUID.randomUUID(), "handbook.pdf", 3, 0.6, "Credited within 14 days")));
        ChatOptions options = ChatOptions.builder().build();
        when(chatModel.getOptions()).thenReturn(options);
        when(chatModel.getDefaultOptions()).thenReturn(options);
    }

    @Test
    void streamsTheAnswerThenItsSourcesAndSavesBoth() throws Exception {
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(piece("14 days"), piece(" [1]\n")));

        String body = ask("When {exactly}?");

        assertThat(body).containsSubsequence("event:token", "{\"text\":\"14 days\"}", "{\"text\":\" [1]\\n\"}",
                "event:sources", "\"fileName\":\"handbook.pdf\"", "\"page\":3", "event:done");
        assertThat(sentPrompt().getContents()).contains("Credited within 14 days", "When {exactly}?");
        verify(messages).save(eq(session), eq("When {exactly}?"), eq("14 days [1]\n"),
                argThat(sources -> sources.size() == 1 && sources.getFirst().page() == 3),
                eq(List.of()));
    }

    @Test
    void searchesAFollowUpTogetherWithThePreviousQuestion() throws Exception {
        when(messages.findLatest(eq(session), anyInt())).thenReturn(List.of(
                new ChatMessage(ChatMessage.Role.USER, "Can I return a bike?", List.of(), List.of(), Instant.EPOCH),
                new ChatMessage(ChatMessage.Role.ASSISTANT, "Yes [1]", List.of(), List.of(), Instant.EPOCH)));
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(piece("30 days")));

        ask("What about used ones?");

        verify(indexer).search(session, "Can I return a bike?\nWhat about used ones?", ready);
        assertThat(sentPrompt().getInstructions()).hasSize(4);
    }

    @Test
    void asksForADocumentWithoutCallingTheModel() throws Exception {
        when(documents.readyIds(session, List.of())).thenReturn(List.of());

        assertThat(ask("Hi")).contains("upload a document first", "event:done");

        verify(chatModel, never()).stream(any(Prompt.class));
    }

    @Test
    void neverSavesHalfAnAnswer() throws Exception {
        when(chatModel.stream(any(Prompt.class)))
                .thenReturn(Flux.just(piece("Half an")).concatWith(Flux.error(new IllegalStateException("cut off"))));

        assertThat(ask("Hi")).contains("Half an", "event:error").doesNotContain("event:done");

        verify(messages, never()).save(any(), any(), any(), any(), any());
    }

    @Test
    void summarisesTheWholeTextButRefusesOneThatIsTooLong() throws Exception {
        UUID id = UUID.randomUUID();
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(piece("A handbook.")));
        when(documents.readyText(session, id))
                .thenReturn(new DocumentText("a.pdf", DocumentInfo.Status.READY, "All of the text"))
                .thenReturn(new DocumentText("a.pdf", DocumentInfo.Status.READY, "x".repeat(101)));
        var request = post("/api/documents/{id}/summary", id).header("X-Session-Id", session);

        var started = mvc.perform(request).andExpect(request().asyncStarted()).andReturn();
        assertThat(mvc.perform(asyncDispatch(started)).andReturn().getResponse().getContentAsString())
                .contains("A handbook.", "event:done");
        assertThat(sentPrompt().getContents()).contains("All of the text");

        mvc.perform(request).andExpect(status().isContentTooLarge());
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
            mvc.perform(post("/api/chat").header("X-Session-Id", session).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"message\":\"" + message + "\"}")).andExpect(status().isBadRequest());
        }
    }

    private Prompt sentPrompt() {
        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).stream(prompt.capture());
        return prompt.getValue();
    }

    private String ask(String message) throws Exception {
        var started = mvc.perform(post("/api/chat").header("X-Session-Id", session).contentType(MediaType.APPLICATION_JSON)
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

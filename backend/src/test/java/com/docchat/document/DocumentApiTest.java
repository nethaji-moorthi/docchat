package com.docchat.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import com.google.genai.Client;
import com.jayway.jsonpath.JsonPath;

import reactor.core.publisher.Flux;

/** Uses the test database, and a fake embedding model so that no key or free quota is needed. */
@SpringBootTest(properties = {"docchat.ai.api-key=test", "spring.ai.model.embedding.text=none"})
@AutoConfigureMockMvc
class DocumentApiTest {

    private static final String FAILS = "unluckyword";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private DocumentRepository documents;

    @Autowired
    private Client gemini;

    @Autowired
    private Retention retention;

    @MockitoBean
    private ChatModel chatModel;

    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();

    @BeforeEach
    void emptyTheTestDatabase() {
        assertThat(jdbc.sql("SELECT current_database()").query(String.class).single()).isEqualTo("docchat_test");
        jdbc.sql("DELETE FROM document").update();
        jdbc.sql("DELETE FROM message").update();
        jdbc.sql("DELETE FROM gemini_usage").update();
        when(chatModel.getOptions()).thenReturn(ToolCallingChatOptions.builder().build());
        when(chatModel.getDefaultOptions()).thenReturn(ToolCallingChatOptions.builder().build());
    }

    @Test
    void findsTheRightPageButOnlyForTheSessionThatUploadedIt() throws Exception {
        upload(alice, "policy.pdf", SampleFiles.pdf("Delivery takes three days", "Refunds arrive within a fortnight"));
        waitFor(alice, "READY");

        search(alice, "refunds fortnight").andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fileName").value("policy.pdf"))
                .andExpect(jsonPath("$[0].page").value(2));
        list(alice).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].pageCount").value(2));

        search(bob, "refunds fortnight").andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        list(bob).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void indexesWordAndTextFiles() throws Exception {
        upload(alice, "a.docx", SampleFiles.docx("Penguins live in the south"));
        upload(alice, "b.txt", "Bears live in the north".getBytes(StandardCharsets.UTF_8));
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> list(alice)
                .andExpect(jsonPath("$[0].status").value("READY")).andExpect(jsonPath("$[1].status").value("READY")));

        search(alice, "penguins").andExpect(jsonPath("$[0].fileName").value("a.docx"))
                .andExpect(jsonPath("$[0].page").isEmpty());
    }

    @Test
    void indexesAPictureAndSaysThatAiReadIt() throws Exception {
        when(chatModel.call(any(Prompt.class))).thenReturn(reply(new AssistantMessage("Open from nine to five")));
        upload(alice, "sign.png", SampleFiles.png());
        waitFor(alice, "READY");

        list(alice).andExpect(jsonPath("$[0].readFromImage").value(true));
        search(alice, "open nine").andExpect(jsonPath("$[0].fileName").value("sign.png"));
        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(prompt.capture());
        assertThat(prompt.getValue().getUserMessage().getMedia()).hasSize(1);
    }

    @Test
    void aFailurePartWayLeavesNoChunks() throws Exception {
        // Long enough for a second batch, which is the one that fails
        String text = "Plain words fill this file. ".repeat(5000) + FAILS;
        upload(alice, "long.txt", text.getBytes(StandardCharsets.UTF_8));

        waitFor(alice, "FAILED");
        assertThat(jdbc.sql("SELECT count(*) FROM vector_store").query(Integer.class).single()).isZero();
    }

    @Test
    void answersFromTheChosenDocumentAndKeepsTheConversationPrivate() throws Exception {
        upload(alice, "bikes.txt", "Refunds for bikes take fourteen days".getBytes(StandardCharsets.UTF_8));
        waitFor(alice, "READY");
        upload(alice, "cars.txt", "Refunds for cars take ninety days".getBytes(StandardCharsets.UTF_8));
        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> list(alice).andExpect(jsonPath("$[1].status").value("READY")));
        String cars = JsonPath.read(list(alice).andReturn().getResponse().getContentAsString(), "$[1].id");
        var search = new AssistantMessage.ToolCall("1", "function", "searchDocuments", "{\"query\":\"refunds\"}");
        when(chatModel.stream(any(Prompt.class)))
                .thenReturn(Flux.just(reply(AssistantMessage.builder().content("").toolCalls(List.of(search)).build())))
                .thenReturn(Flux.just(reply(new AssistantMessage("Ninety days [1]"))));

        assertThat(chat(alice, "Refunds for bikes?", "[\"" + cars + "\"]"))
                .containsSubsequence("event:tool", "Searched for", "Ninety days", "cars.txt", "event:done");

        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, times(2)).stream(prompt.capture());
        assertThat(prompt.getValue().getInstructions().toString()).contains("ninety days")
                .doesNotContain("fourteen days");
        messages(alice).andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[0].role").value("USER"))
                .andExpect(jsonPath("$[1].sources[0].fileName").value("cars.txt"))
                .andExpect(jsonPath("$[1].steps[0]").value("Searched for \"refunds\""));

        messages(bob).andExpect(jsonPath("$").isEmpty());
        assertThat(chat(bob, "Refunds for cars?", "[\"" + cars + "\"]")).contains("upload a document first");
        mvc.perform(post("/api/documents/{id}/summary", cars).header(DocumentController.SESSION, bob))
                .andExpect(status().isNotFound());

        // Bob can delete neither Alice's document nor her messages.
        delete(bob, "/api/documents/" + cars).andExpect(status().isNotFound());
        delete(bob, "/api/messages").andExpect(status().isNoContent());
        messages(alice).andExpect(jsonPath("$[1].sources[0].text").value(containsString("ninety days")));

        delete(alice, "/api/documents/" + cars).andExpect(status().isNoContent());
        list(alice).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].fileName").value("bikes.txt"));
        search(alice, "cars ninety days").andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].fileName").value("bikes.txt"));
        messages(alice).andExpect(jsonPath("$[1].sources[0].fileName").value("cars.txt"))
                .andExpect(jsonPath("$[1].sources[0].text").isEmpty());

        delete(alice, "/api/messages").andExpect(status().isNoContent());
        messages(alice).andExpect(jsonPath("$").isEmpty());
        list(alice).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void stopsCallingGeminiWhenTheDailyLimitIsReached() throws Exception {
        upload(alice, "bikes.txt", "Refunds for bikes take fourteen days".getBytes(StandardCharsets.UTF_8));
        waitFor(alice, "READY");
        assertThat(jdbc.sql("SELECT used FROM gemini_usage WHERE kind = 'UPLOAD'").query(Integer.class).single())
                .isEqualTo(1);
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(reply(new AssistantMessage("Fourteen days"))));
        useUpAllBut(1, "CHAT", 400);

        assertThat(chat(alice, "Refunds?", "[]")).contains("Fourteen days", "event:done");
        assertThat(chat(alice, "Refunds?", "[]")).contains("event:error", "free limit for today");
        verify(chatModel, times(1)).stream(any(Prompt.class));

        useUpAllBut(0, "SEARCH", 300);
        search(alice, "refunds").andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value(containsString("free limit for today")));

        useUpAllBut(0, "UPLOAD", 500);
        upload(bob, "late.txt", "Too late".getBytes(StandardCharsets.UTF_8));
        waitFor(bob, "FAILED");
        list(bob).andExpect(jsonPath("$[0].error").value(containsString("free limit for today")));
    }

    private void useUpAllBut(int left, String kind, int limit) {
        jdbc.sql("""
                INSERT INTO gemini_usage VALUES ((now() AT TIME ZONE 'America/Los_Angeles')::date, ?, ?)
                ON CONFLICT (day, kind) DO UPDATE SET used = EXCLUDED.used""").params(kind, limit - left).update();
    }

    @Test
    void limitsEachVisitorWithoutStoppingOthers() throws Exception {
        for (int i = 1; i <= 5; i++) {
            upload(alice, i + ".txt", "A short note".getBytes(StandardCharsets.UTF_8));
        }
        mvc.perform(multipart("/api/documents").file(file("6.txt", new byte[] {'H', 'i'}))
                .header(DocumentController.SESSION, alice)).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value(containsString("5 files at a time")));
        list(alice).andExpect(jsonPath("$.length()").value(5));

        String manual = "Many words fill this very long file. ".repeat(12_000);
        upload(bob, "long.txt", manual.getBytes(StandardCharsets.UTF_8));
        waitFor(bob, "FAILED");
        list(bob).andExpect(jsonPath("$[0].error").value(containsString("more text than one visitor")));
        upload(bob, "short.txt", "A short note".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void hidesThenDeletesEverythingAfterADay() throws Exception {
        upload(alice, "old.txt", "Refunds take fourteen days".getBytes(StandardCharsets.UTF_8));
        waitFor(alice, "READY");
        String old = JsonPath.read(list(alice).andReturn().getResponse().getContentAsString(), "$[0].id");
        jdbc.sql("""
                INSERT INTO message (session_id, role, content, sources, created_at) VALUES
                (?, 'ASSISTANT', 'Old answer', '[]', now() - interval '25 hours'),
                (?, 'ASSISTANT', 'Recent answer [1]', jsonb_build_array(jsonb_build_object('number', 1,
                    'documentId', ?::text, 'fileName', 'old.txt', 'text', 'Refunds take fourteen days')), now())""")
                .params(alice, alice, old).update();
        jdbc.sql("UPDATE document SET created_at = now() - interval '25 hours'").update();
        upload(bob, "new.txt", "Fresh news".getBytes(StandardCharsets.UTF_8));
        waitFor(bob, "READY");

        list(alice).andExpect(jsonPath("$").isEmpty());
        search(alice, "refunds").andExpect(jsonPath("$").isEmpty());
        messages(alice).andExpect(jsonPath("$.length()").value(1));

        retention.deleteExpired();

        assertThat(jdbc.sql("SELECT file_name FROM document").query(String.class).list()).containsExactly("new.txt");
        assertThat(jdbc.sql("SELECT count(*) FROM vector_store").query(Integer.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT content || sources FROM message").query(String.class).single())
                .contains("Recent answer").doesNotContain("fourteen days");
    }

    @Test
    void onlyItsOwnPageMayCallItFromABrowser() throws Exception {
        for (String origin : List.of("http://localhost:4200", "https://evil.example")) {
            boolean own = origin.contains("localhost");
            mvc.perform(options("/api/chat").header("Origin", origin).header("Access-Control-Request-Method", "POST")
                    .header("Access-Control-Request-Headers", "X-Session-Id, X-Time-Zone"))
                    .andExpect(own ? status().isOk() : status().isForbidden());
            mvc.perform(get("/api/documents").header("Origin", origin).header(DocumentController.SESSION, alice))
                    .andExpect(own ? status().isOk() : status().isForbidden());
        }
    }

    @Test
    void refusesEverythingThatUsesGeminiWhereDocChatIsNotOffered() throws Exception {
        for (var request : List.of(multipart("/api/documents").file(file("a.txt", new byte[] {'H', 'i'})),
                post("/api/chat").contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"Hi\"}"),
                post("/api/search").contentType(MediaType.APPLICATION_JSON).content("{\"query\":\"Hi\"}"),
                post("/api/documents/" + UUID.randomUUID() + "/summary"))) {
            mvc.perform(request.header(DocumentController.SESSION, alice).header("X-Time-Zone", "Europe/Berlin")
                    .header("Origin", "http://localhost:4200"))
                    .andExpect(status().isUnavailableForLegalReasons())
                    .andExpect(jsonPath("$.detail").value(containsString("not offered")));
        }
        mvc.perform(get("/api/documents").header(DocumentController.SESSION, alice)
                .header("X-Time-Zone", "Europe/Berlin")).andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void refusesBadRequests() throws Exception {
        mvc.perform(multipart("/api/documents").file(file("fake.pdf", new byte[] {'M', 'Z', 0, 1}))
                .header(DocumentController.SESSION, alice)).andExpect(status().isUnsupportedMediaType());
        list(alice).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/api/documents")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/documents").header(DocumentController.SESSION, "' OR 1=1"))
                .andExpect(status().isBadRequest());
        search(alice, " ").andExpect(status().isBadRequest());
    }

    @Test
    void marksWorkInterruptedByARestartAsFailed() throws Exception {
        documents.insert(UUID.randomUUID(), alice, "lost.pdf", TextExtractor.PDF, 1);

        assertThat(documents.failInterrupted()).isEqualTo(1);

        list(alice).andExpect(jsonPath("$[0].status").value("FAILED"));
    }

    /** Needs the whole app: the client is created before @Value placeholders are resolved. */
    @Test
    void givesTheConfiguredKeyToGemini() {
        assertThat(gemini.apiKey()).isEqualTo("test");
    }

    private static ChatResponse reply(AssistantMessage message) {
        return new ChatResponse(List.of(new Generation(message)));
    }

    private void upload(UUID session, String name, byte[] content) throws Exception {
        mvc.perform(multipart("/api/documents").file(file(name, content)).header(DocumentController.SESSION, session))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("PROCESSING"));
    }

    private void waitFor(UUID session, String expected) {
        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> list(session).andExpect(jsonPath("$[0].status").value(expected)));
    }

    private ResultActions list(UUID session) throws Exception {
        return mvc.perform(get("/api/documents").header(DocumentController.SESSION, session));
    }

    private ResultActions delete(UUID session, String path) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.delete(path).header(DocumentController.SESSION, session));
    }

    private ResultActions messages(UUID session) throws Exception {
        return mvc.perform(get("/api/messages").header(DocumentController.SESSION, session));
    }

    private String chat(UUID session, String question, String documentIds) throws Exception {
        var started = mvc.perform(post("/api/chat").header(DocumentController.SESSION, session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"" + question + "\",\"documentIds\":" + documentIds + "}"))
                .andExpect(request().asyncStarted()).andReturn();
        return mvc.perform(asyncDispatch(started)).andReturn().getResponse().getContentAsString();
    }

    private ResultActions search(UUID session, String query) throws Exception {
        return mvc.perform(post("/api/search").header(DocumentController.SESSION, session)
                .contentType(MediaType.APPLICATION_JSON).content("{\"query\":\"" + query + "\"}"));
    }

    private static MockMultipartFile file(String name, byte[] content) {
        return new MockMultipartFile("file", name, null, content);
    }

    @TestConfiguration
    static class FakeEmbeddings {

        /** Texts that share words get similar numbers. A real model also understands different words. */
        @Bean
        EmbeddingModel embeddingModel() {
            return new EmbeddingModel() {
                @Override
                public EmbeddingResponse call(EmbeddingRequest request) {
                    var texts = request.getInstructions();
                    return new EmbeddingResponse(IntStream.range(0, texts.size())
                            .mapToObj(i -> new Embedding(numbersFor(texts.get(i)), i)).toList());
                }

                @Override
                public float[] embed(Document document) {
                    return numbersFor(document.getText());
                }
            };
        }

        private static float[] numbersFor(String text) {
            if (text.contains(FAILS)) {
                throw new IllegalStateException("The fake model failed");
            }
            float[] numbers = new float[768];
            numbers[0] = 0.01f;
            for (String word : text.toLowerCase().split("\\W+")) {
                numbers[Math.floorMod(word.hashCode(), 768)]++;
            }
            return numbers;
        }
    }
}

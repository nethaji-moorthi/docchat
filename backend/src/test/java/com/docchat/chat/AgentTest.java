package com.docchat.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.AssistantMessage.ToolCall;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;

import com.docchat.ai.ChatCallCounter;
import com.docchat.ai.GeminiAccess;
import com.docchat.ai.GeminiBudget;
import com.docchat.document.DocumentIndexer;
import com.docchat.document.DocumentIndexer.Match;
import com.docchat.document.DocumentInfo;
import com.docchat.document.DocumentInfo.Status;
import com.docchat.document.DocumentService;
import com.docchat.document.DocumentText;

import reactor.core.publisher.Flux;

/** A scripted model asks for tools, and the real tools answer. Needs no database, key or web server. */
class AgentTest {

    private final UUID session = UUID.randomUUID();
    private final DocumentInfo handbook = document("handbook.pdf", Status.READY);
    private final DocumentInfo policy = document("policy.pdf", Status.READY);
    private final DocumentInfo unticked = document("private.pdf", Status.READY);
    private final List<UUID> ticked = List.of(handbook.id(), policy.id());

    private final ChatModel model = mock();
    private final DocumentService documents = mock();
    private final DocumentIndexer indexer = mock();
    private final MessageRepository messages = mock();
    private final GeminiBudget budget = mock();
    private ChatService service;

    @BeforeEach
    void setUp() {
        var options = ToolCallingChatOptions.builder().build();
        when(model.getOptions()).thenReturn(options);
        when(model.getDefaultOptions()).thenReturn(options);
        when(documents.readyIds(session, ticked)).thenReturn(ticked);
        when(documents.list(session)).thenReturn(List.of(handbook, policy, unticked));
        var builder = ChatClient.builder(model);
        new ChatCallCounter(budget).customize(builder);
        service = new ChatService(builder, new GeminiAccess("test", true), documents, indexer, messages, budget,
                mock(), Duration.ofSeconds(30), 100, true, 1);
    }

    @Test
    void numbersPassagesAcrossSearchesAndShowsEachStep() {
        Match refund = match(handbook, 3, "Paid within 14 days");
        Match repair = match(policy, 1, "Repairs take 21 days");
        when(indexer.search(session, "refund time", ticked)).thenReturn(List.of(refund));
        when(indexer.search(session, "repair time", List.of(policy.id()))).thenReturn(List.of(refund, repair));
        modelReplies(calls(call("searchDocuments", "{\"query\":\"refund time\"}")),
                calls(call("searchDocuments", "{\"query\":\"repair time\",\"fileName\":\"Policy.pdf\"}")),
                text("14 days [1], 21 days [2]"));

        var events = ask("Compare them");

        assertThat(events).extracting(ChatService.Event::name).containsExactly("tool", "tool", "token", "sources");
        assertThat(toolResults(3)).contains("number=\"1\" file=\"handbook.pdf\" page=\"3\"",
                "number=\"2\" file=\"policy.pdf\" page=\"1\"").doesNotContain("number=\"3\"");
        ArgumentCaptor<List<Source>> sources = ArgumentCaptor.captor();
        ArgumentCaptor<List<String>> steps = ArgumentCaptor.captor();
        verify(messages).save(any(), any(), any(), sources.capture(), steps.capture());
        assertThat(sources.getValue()).extracting(Source::fileName).containsExactly("handbook.pdf", "policy.pdf");
        assertThat(steps.getValue()).containsExactly("Searched for \"refund time\"",
                "Searched for \"repair time\" in policy.pdf");
        // Two tool rounds and the answer. Counting questions would miss two of the three.
        assertThat(mockingDetails(budget).getInvocations())
                .filteredOn(call -> call.getMethod().getName().equals("takeChatCall")).hasSize(3);
    }

    @Test
    void neverReachesADocumentThatIsNotTicked() {
        modelReplies(calls(call("listDocuments", "{}"),
                call("searchDocuments", "{\"query\":\"x\",\"fileName\":\"private.pdf\"}"),
                call("readDocument", "{\"fileName\":\"private.pdf\",\"sessionId\":\"" + UUID.randomUUID() + "\"}")),
                text("Not found"));

        ask("Show me private.pdf");

        assertThat(toolResults(2)).contains("- handbook.pdf", "There is no such file").doesNotContain("private.pdf");
        verify(indexer, never()).search(any(), any(), any());
        verify(documents, never()).readyText(any(), any());
    }

    @Test
    void readsAWholeDocumentUnlessItIsTooLong() {
        when(documents.readyText(session, handbook.id()))
                .thenReturn(new DocumentText("handbook.pdf", Status.READY, "All of the text"));
        when(documents.readyText(session, policy.id()))
                .thenReturn(new DocumentText("policy.pdf", Status.READY, "x".repeat(101)));
        modelReplies(calls(call("readDocument", "{\"fileName\":\"handbook.pdf\"}"),
                call("readDocument", "{\"fileName\":\"policy.pdf\"}")), text("A summary"));

        ask("Summarise both");

        assertThat(toolResults(2)).contains("All of the text", "too long to read in full").doesNotContain("xxx");
    }

    @Test
    void refusesMoreThanFourToolCalls() {
        when(indexer.search(any(), any(), any())).thenReturn(List.of());
        modelReplies(calls(manySearches(6)), text("I could not find it"));

        var events = ask("Hard question");

        assertThat(events).filteredOn(event -> event.name().equals("tool")).hasSize(DocumentTools.MAX_CALLS);
        assertThat(toolResults(2)).contains("No more tool calls are allowed");
        verify(indexer, times(DocumentTools.MAX_CALLS)).search(any(), any(), any());
    }

    @Test
    void givesUpOnAModelThatNeverStopsCalling() {
        when(indexer.search(any(), any(), any())).thenReturn(List.of());
        when(model.stream(any(Prompt.class))).thenReturn(Flux.just(calls(manySearches(1))));

        assertThatThrownBy(() -> ask("Loop")).hasMessageContaining("kept calling tools");

        verify(messages, never()).save(any(), any(), any(), any(), any());
    }

    @Test
    void aBrokenToolEndsTheAnswerInsteadOfReachingTheModel() {
        when(indexer.search(any(), any(), any())).thenThrow(new IllegalStateException("database detail"));
        modelReplies(calls(manySearches(1)), text("Made up"));

        assertThatThrownBy(() -> ask("Hi")).hasMessageContaining("database detail");

        verify(messages, never()).save(any(), any(), any(), any(), any());
    }

    private List<ChatService.Event> ask(String question) {
        when(messages.findLatest(any(), anyInt())).thenReturn(List.of());
        return service.answer(session, "address", question, ticked).collectList().block(Duration.ofSeconds(40));
    }

    private void modelReplies(ChatResponse first, ChatResponse... others) {
        var replies = when(model.stream(any(Prompt.class))).thenReturn(Flux.just(first));
        for (ChatResponse reply : others) {
            replies = replies.thenReturn(Flux.just(reply));
        }
    }

    /** What the model was given back, taken from its last call. */
    private String toolResults(int modelCalls) {
        ArgumentCaptor<Prompt> prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(model, times(modelCalls)).stream(prompts.capture());
        StringBuilder text = new StringBuilder();
        prompts.getValue().getInstructions().stream().filter(ToolResponseMessage.class::isInstance)
                .map(ToolResponseMessage.class::cast).flatMap(message -> message.getResponses().stream())
                // Tool results arrive as JSON strings.
                .forEach(response -> text.append(response.responseData().replace("\\\"", "\"")).append('\n'));
        return text.toString();
    }

    private static ToolCall[] manySearches(int count) {
        return IntStream.range(0, count).mapToObj(i -> call("searchDocuments", "{\"query\":\"q" + i + "\"}"))
                .toArray(ToolCall[]::new);
    }

    private static ToolCall call(String name, String arguments) {
        return new ToolCall(UUID.randomUUID().toString(), "function", name, arguments);
    }

    private static ChatResponse calls(ToolCall... calls) {
        return new ChatResponse(List.of(new Generation(
                AssistantMessage.builder().content("").toolCalls(List.of(calls)).build())));
    }

    private static ChatResponse text(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    private static Match match(DocumentInfo document, int page, String text) {
        return new Match(document.id(), document.fileName(), page, 0.6, text);
    }

    private static DocumentInfo document(String name, Status status) {
        return new DocumentInfo(UUID.randomUUID(), name, "application/pdf", 1, status, null, 5, false, Instant.EPOCH);
    }
}

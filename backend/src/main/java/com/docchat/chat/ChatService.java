package com.docchat.chat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClient.ChatClientRequestSpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.docchat.ai.GeminiAccess;
import com.docchat.document.DocumentIndexer;
import com.docchat.document.DocumentService;

import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

@Service
public class ChatService {

    /** One server-sent event: "tool" for a step, "token" for a piece of text, "sources" once at the end. */
    record Event(String name, Object data) {
    }

    /** Sent with each question, because the model remembers nothing between calls */
    private static final int HISTORY_MESSAGES = 6;
    private static final int SHOWN_MESSAGES = 100;

    private final ChatClient chatClient;
    private final GeminiAccess gemini;
    private final DocumentService documents;
    private final DocumentIndexer indexer;
    private final MessageRepository messages;
    private final Duration timeout;
    private final int summaryMaxCharacters;
    private final boolean agent;

    ChatService(ChatClient.Builder builder, GeminiAccess gemini, DocumentService documents, DocumentIndexer indexer,
            MessageRepository messages, @Value("${docchat.ai.timeout}") Duration timeout,
            @Value("${docchat.ai.summary-max-characters}") int summaryMaxCharacters,
            @Value("${docchat.ai.agent}") boolean agent) {
        this.chatClient = builder.build();
        this.gemini = gemini;
        this.documents = documents;
        this.indexer = indexer;
        this.messages = messages;
        this.timeout = timeout;
        this.summaryMaxCharacters = summaryMaxCharacters;
        this.agent = agent;
    }

    /** Streams an answer based only on the visitor's documents. */
    Flux<Event> answer(UUID sessionId, String question, List<UUID> documentIds) {
        gemini.requireConfigured();
        return inBackground(Flux.defer(() -> {
            if (!documents.hasReady(sessionId, documentIds)) {
                return Flux.just(token("Please upload a document first, and wait until it is ready."),
                        sources(List.of()));
            }
            var history = messages.findLatest(sessionId, HISTORY_MESSAGES);
            return agent ? answerWithTools(sessionId, question, documentIds, history)
                    : answerFromOneSearch(sessionId, question, documentIds, history);
        }));
    }

    /** The model chooses what to look up, and can look again, before it answers. */
    private Flux<Event> answerWithTools(UUID sessionId, String question, List<UUID> documentIds,
            List<ChatMessage> history) {
        var steps = new AnswerSteps();
        var tools = new DocumentTools(sessionId, documentIds, documents, indexer, steps, summaryMaxCharacters);
        return stream(sessionId, question,
                chatClient.prompt().messages(Prompts.forAgent(history, question)).tools(tools),
                steps, answer -> Prompts.citedSources(answer, tools.passages()));
    }

    /** Always searches exactly once, which takes one model call instead of two or more. */
    private Flux<Event> answerFromOneSearch(UUID sessionId, String question, List<UUID> documentIds,
            List<ChatMessage> history) {
        var passages = indexer.search(sessionId, searchText(history, question), documentIds);
        return stream(sessionId, question, chatClient.prompt().messages(Prompts.forAnswer(history, passages, question)),
                new AnswerSteps(), answer -> Prompts.citedSources(answer, passages));
    }

    /** Sends the whole text, because a few passages would miss most of the document. */
    Flux<Event> summarise(UUID sessionId, UUID documentId) {
        gemini.requireConfigured();
        var document = documents.readyText(sessionId, documentId);
        if (document.text().length() > summaryMaxCharacters) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE,
                    "This document is too long to summarize. You can still ask questions about it.");
        }
        return inBackground(stream(sessionId, "Summarize " + document.fileName(),
                chatClient.prompt().messages(Prompts.forSummary(document.fileName(), document.text())),
                new AnswerSteps(), answer -> List.of()));
    }

    List<ChatMessage> conversation(UUID sessionId) {
        return messages.findLatest(sessionId, SHOWN_MESSAGES);
    }

    /** The model sees earlier messages, so a new chat has to delete them, not just hide them. */
    void startAgain(UUID sessionId) {
        messages.deleteAll(sessionId);
    }

    private Flux<Event> stream(UUID sessionId, String question, ChatClientRequestSpec request, AnswerSteps steps,
            Function<String, List<Source>> findSources) {
        return Flux.defer(() -> {
            StringBuilder answer = new StringBuilder();
            return steps.mergedWith(ToolIdFilter.apply(request.stream().content())
                    .doOnNext(answer::append).map(ChatService::token))
                    // Runs only when the model finishes normally, so half an answer is never saved.
                    .concatWith(Flux.defer(() -> {
                        if (answer.toString().isBlank()) {
                            return Flux.error(new IllegalStateException("The model returned an empty answer"));
                        }
                        var cited = findSources.apply(answer.toString());
                        messages.save(sessionId, question, answer.toString(), cited, steps.texts());
                        return Flux.just(sources(cited));
                    }));
        });
    }

    /** The database and the Gemini client block while they wait, so keep them off the web request thread. */
    private Flux<Event> inBackground(Flux<Event> events) {
        return events.subscribeOn(Schedulers.boundedElastic()).timeout(timeout);
    }

    /** "What about used ones?" finds nothing alone, so a follow-up is searched with the question before it. */
    private static String searchText(List<ChatMessage> history, String question) {
        return history.stream().filter(message -> message.role() == ChatMessage.Role.USER)
                .reduce((first, second) -> second).map(previous -> previous.text() + "\n" + question)
                .orElse(question);
    }

    private static Event token(String text) {
        return new Event("token", Map.of("text", text));
    }

    private static Event sources(List<Source> sources) {
        return new Event("sources", sources);
    }
}

package com.docchat.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import com.docchat.document.DocumentIndexer;
import com.docchat.document.DocumentIndexer.Match;
import com.docchat.document.DocumentInfo;
import com.docchat.document.DocumentService;

/**
 * The methods the model may ask for while it answers one question. A new object is made for each question.
 * The session and the ticked documents are fixed here and are not parameters, because the model fills in the
 * parameters and text inside a file could trick it into asking for another visitor's documents.
 */
class DocumentTools {

    static final int MAX_CALLS = 4;
    /** A model that keeps asking after being told to stop would use up the free limit. */
    private static final int GIVE_UP_AFTER = 12;
    private static final int SHOWN_QUERY_LENGTH = 100;

    private final UUID sessionId;
    private final List<UUID> documentIds;
    private final DocumentService documents;
    private final DocumentIndexer indexer;
    private final AnswerSteps steps;
    private final List<Match> passages = new ArrayList<>();
    private int calls;
    private int charactersLeft;

    DocumentTools(UUID sessionId, List<UUID> documentIds, DocumentService documents, DocumentIndexer indexer,
            AnswerSteps steps, int maxCharacters) {
        this.sessionId = sessionId;
        this.documentIds = documentIds;
        this.documents = documents;
        this.indexer = indexer;
        this.steps = steps;
        this.charactersLeft = maxCharacters;
    }

    @Tool(description = "Lists the visitor's documents with their page counts and status.")
    String listDocuments() {
        return run(() -> {
            steps.add("Listed the documents");
            return allowed().stream().map(document -> "- " + Prompts.withoutTags(document.fileName())
                    + (document.pageCount() == null ? "" : ", pages: " + document.pageCount())
                    + ", status: " + document.status()).collect(Collectors.joining("\n"));
        });
    }

    @Tool(description = "Finds the passages closest in meaning to a query. Use it for questions about facts.")
    String searchDocuments(
            @ToolParam(description = "What to look for, as a short phrase or question that makes sense on its own")
            String query,
            @ToolParam(description = "Search only this file. Leave out to search all of them.", required = false)
            String fileName) {
        return run(() -> {
            if (query == null || query.isBlank()) {
                return "The query is empty.";
            }
            boolean everywhere = fileName == null || fileName.isBlank();
            List<DocumentInfo> chosen = everywhere ? List.of() : named(fileName);
            if (!everywhere && chosen.isEmpty()) {
                return noSuchFile();
            }
            String shown = query.length() > SHOWN_QUERY_LENGTH
                    ? query.substring(0, SHOWN_QUERY_LENGTH) + "…" : query;
            steps.add("Searched for \"" + shown + "\"" + (everywhere ? "" : " in " + chosen.getFirst().fileName()));
            List<Match> found = indexer.search(sessionId, query,
                    everywhere ? documentIds : chosen.stream().map(DocumentInfo::id).toList());
            return found.isEmpty() ? "Nothing was found."
                    : found.stream().map(match -> Prompts.passage(numberOf(match), match))
                            .collect(Collectors.joining());
        });
    }

    @Tool(description = "Returns the full text of one document. Use it to summarise or review a whole document.")
    String readDocument(@ToolParam(description = "The file name") String fileName) {
        return run(() -> {
            List<DocumentInfo> chosen = named(fileName);
            if (chosen.isEmpty()) {
                return noSuchFile();
            }
            DocumentInfo document = chosen.getLast();
            String text = documents.readyText(sessionId, document.id()).text();
            if (text.length() > charactersLeft) {
                return "This document is too long to read in full. Use searchDocuments instead.";
            }
            charactersLeft -= text.length();
            steps.add("Read " + document.fileName());
            return Prompts.document(document.fileName(), text);
        });
    }

    /** Every passage shown to the model. Passage 1 is first. */
    synchronized List<Match> passages() {
        return List.copyOf(passages);
    }

    private synchronized String run(Supplier<String> tool) {
        calls++;
        if (calls > GIVE_UP_AFTER) {
            steps.fail(new IllegalStateException("The model kept calling tools"));
        }
        if (calls > MAX_CALLS) {
            return "No more tool calls are allowed. Answer now with what you have.";
        }
        try {
            return tool.get();
        } catch (RuntimeException e) {
            steps.fail(e);
            return "The tool failed.";
        }
    }

    /** One numbering for all searches of an answer. A passage found twice keeps its first number. */
    private int numberOf(Match match) {
        for (int i = 0; i < passages.size(); i++) {
            Match earlier = passages.get(i);
            if (earlier.documentId().equals(match.documentId()) && Objects.equals(earlier.page(), match.page())
                    && earlier.text().equals(match.text())) {
                return i + 1;
            }
        }
        passages.add(match);
        return passages.size();
    }

    private List<DocumentInfo> allowed() {
        return documents.list(sessionId).stream()
                .filter(document -> documentIds.isEmpty() || documentIds.contains(document.id())).toList();
    }

    /** Usually one, but a visitor can upload two files with the same name. */
    private List<DocumentInfo> named(String fileName) {
        return ready().stream().filter(document -> fileName != null
                && Prompts.withoutTags(document.fileName()).equalsIgnoreCase(fileName.strip())).toList();
    }

    private List<DocumentInfo> ready() {
        return allowed().stream().filter(document -> document.status() == DocumentInfo.Status.READY).toList();
    }

    private String noSuchFile() {
        return "There is no such file. The files are: " + ready().stream()
                .map(document -> Prompts.withoutTags(document.fileName())).collect(Collectors.joining(", "));
    }
}

package com.docchat.ai;

import java.time.Duration;
import java.time.InstantSource;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.function.BooleanSupplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Shares Google's free allowance between all visitors, and stops before Google does.
 * Questions are refused when it is used up. Uploads wait, because they run in the background.
 */
@Component
public class GeminiBudget {

    /** The start of an answer that would be cut off after one step helps nobody. */
    private static final int CALLS_FOR_ONE_ANSWER = 3;
    /** Google starts a new day at midnight here. */
    static final ZoneId GOOGLE_DAY = ZoneId.of("America/Los_Angeles");
    private static final Duration PAUSE = Duration.ofSeconds(1);
    private static final String TODAY = "DocChat has reached its free limit for today. Please come back tomorrow.";
    private static final String MINUTE = "Many people are using DocChat right now. Please try again in a minute.";

    interface Sleeper {
        void sleep(Duration time) throws InterruptedException;
    }

    private final GeminiLimits limits;
    private final JdbcClient jdbc;
    private final InstantSource clock;
    private final Sleeper sleeper;
    private final MinuteWindow chatCalls;
    private final MinuteWindow embeddingRequests;
    private final MinuteWindow embeddingTokens;

    @Autowired
    GeminiBudget(GeminiLimits limits, JdbcClient jdbc) {
        this(limits, jdbc, InstantSource.system(), Thread::sleep);
    }

    GeminiBudget(GeminiLimits limits, JdbcClient jdbc, InstantSource clock, Sleeper sleeper) {
        this.limits = limits;
        this.jdbc = jdbc;
        this.clock = clock;
        this.sleeper = sleeper;
        this.chatCalls = new MinuteWindow(limits.chatCallsPerMinute(), clock);
        this.embeddingRequests = new MinuteWindow(limits.embeddingRequestsPerMinute(), clock);
        this.embeddingTokens = new MinuteWindow(limits.embeddingTokensPerMinute(), clock);
    }

    /** Refuses a question at the start, rather than half-way through its answer. */
    public void requireRoomForAnswer() {
        if (!chatCalls.hasRoomFor(CALLS_FOR_ONE_ANSWER)) {
            throw new LimitReachedException(MINUTE);
        }
    }

    /** Counts one call to the chat model. An agent makes several for one question. */
    void takeChatCall() {
        if (!chatCalls.tryTake(1)) {
            throw new LimitReachedException(MINUTE);
        }
        takeFromDay("CHAT", 1, limits.chatCallsPerDay());
    }

    /** Waits until there is room to read a picture. The call itself is counted when it is made. */
    public void awaitPicture() {
        waitUntil(() -> chatCalls.hasRoomFor(1));
    }

    /** Searches have their own share, so that uploads cannot stop everyone from asking questions. */
    public void takeSearch() {
        takeFromDay("SEARCH", 1, limits.searchesPerDay());
    }

    /** Called once for a whole document, so that it is refused before any of it is sent. */
    public void takeUpload(int chunks) {
        takeFromDay("UPLOAD", chunks, limits.uploadChunksPerDay());
    }

    /** Waits until these chunks fit into the current minute. */
    public void awaitEmbedding(int chunks, int tokens) {
        waitUntil(() -> embeddingRequests.tryTake(chunks));
        waitUntil(() -> embeddingTokens.tryTake(tokens));
    }

    public void pause(Duration time) {
        try {
            sleeper.sleep(time);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Stopped while waiting", e);
        }
    }

    private void waitUntil(BooleanSupplier ready) {
        while (!ready.getAsBoolean()) {
            pause(PAUSE);
        }
    }

    /** One statement, so two visitors can never take the same last call. */
    private void takeFromDay(String kind, int amount, int limit) {
        LocalDate day = LocalDate.ofInstant(clock.instant(), GOOGLE_DAY);
        boolean taken = amount <= limit && jdbc.sql("""
                INSERT INTO gemini_usage (day, kind, used) VALUES (?, ?, ?)
                ON CONFLICT (day, kind) DO UPDATE SET used = gemini_usage.used + EXCLUDED.used
                WHERE gemini_usage.used + EXCLUDED.used <= ?""")
                .params(day, kind, amount, limit).update() > 0;
        if (!taken) {
            throw new LimitReachedException(TODAY);
        }
    }
}

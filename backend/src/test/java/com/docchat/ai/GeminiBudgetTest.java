package com.docchat.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Uses a pretend clock, so no test really waits. DocumentApiTest covers the daily limits in the database. */
class GeminiBudgetTest {

    private Instant now = Instant.parse("2026-12-24T10:00:00Z");
    private Duration waited = Duration.ZERO;
    private final JdbcClient jdbc = mock(JdbcClient.class, RETURNS_DEEP_STUBS);

    @Test
    void uploadsWaitUntilTheMinuteHasRoomAgain() {
        var budget = budget(12);
        budget.awaitEmbedding(20, 10_000);
        budget.awaitEmbedding(20, 10_000);
        assertThat(waited).isZero();

        budget.awaitEmbedding(20, 10_000);
        assertThat(waited).isEqualTo(Duration.ofMinutes(1));
    }

    @Test
    void countsRequestsAsWellAsTokens() {
        var budget = budget(12);
        budget.awaitEmbedding(80, 100);
        budget.awaitEmbedding(1, 100);
        assertThat(waited).isEqualTo(Duration.ofMinutes(1));
    }

    @Test
    void aBatchAboveTheLimitIsNotStuckForEver() {
        budget(12).awaitEmbedding(1, 30_000);
        assertThat(waited).isZero();
    }

    @Test
    void refusesAQuestionThatCouldNotBeFinishedThisMinute() {
        theDayHasRoom();
        var budget = budget(4);
        budget.requireRoomForAnswer();
        budget.takeChatCall();
        budget.requireRoomForAnswer();
        budget.takeChatCall();
        assertThatThrownBy(budget::requireRoomForAnswer).hasMessageContaining("try again in a minute");

        now = now.plusSeconds(60);
        budget.requireRoomForAnswer();
    }

    @Test
    void visitorsSeeTheReason() {
        assertThat(GeminiAccess.visitorMessage(new RuntimeException(new LimitReachedException("Come back tomorrow."))))
                .isEqualTo("Come back tomorrow.");
    }

    /** The daily total always has room in these tests. */
    private void theDayHasRoom() {
        when(jdbc.sql(anyString())
                .params(any(), any(),
                        any(), any()).update()).thenReturn(1);
    }

    private GeminiBudget budget(int chatCallsPerMinute) {
        return new GeminiBudget(new GeminiLimits(chatCallsPerMinute, 400, 80, 24_000, 500, 300), jdbc, () -> now,
                time -> {
                    now = now.plus(time);
                    waited = waited.plus(time);
                });
    }
}

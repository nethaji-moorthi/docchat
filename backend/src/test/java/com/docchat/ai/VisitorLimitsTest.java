package com.docchat.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class VisitorLimitsTest {

    private Instant now = Instant.parse("2026-12-24T10:00:00Z");
    private final VisitorLimits limits = limits("");

    @Test
    void oneVisitorReachingTheLimitDoesNotStopAnother() {
        UUID alice = UUID.randomUUID();
        ask(alice, "1.1.1.1", 20);
        assertThatThrownBy(() -> limits.takeQuestion(alice, "1.1.1.1")).hasMessageContaining("20 questions a day");
        limits.takeQuestion(UUID.randomUUID(), "2.2.2.2");

        now = now.plus(Duration.ofDays(1));
        limits.takeQuestion(alice, "1.1.1.1");
    }

    @Test
    void newSessionsDoNotAvoidTheLimit() {
        for (int i = 0; i < 40; i++) {
            limits.takeQuestion(UUID.randomUUID(), "1.1.1.1");
        }
        assertThatThrownBy(() -> limits.takeQuestion(UUID.randomUUID(), "1.1.1.1"))
                .isInstanceOf(LimitReachedException.class).hasMessageContaining("your internet connection");
    }

    @Test
    void limitsFilesUploadsAndText() {
        assertThatThrownBy(() -> limits.takeUpload("1.1.1.1", 5)).hasMessageContaining("5 files at a time");
        for (int i = 0; i < 10; i++) {
            limits.takeUpload("1.1.1.1", 0);
        }
        assertThatThrownBy(() -> limits.takeUpload("1.1.1.1", 0)).hasMessageContaining("your internet connection");

        UUID alice = UUID.randomUUID();
        limits.takeChunks(alice, 100);
        assertThatThrownBy(() -> limits.takeChunks(alice, 51)).hasMessageContaining("75 full pages");
        limits.takeChunks(alice, 50);
    }

    @Test
    void believesAnAddressHeaderOnlyWhenConfigured() {
        var request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");
        request.addHeader("X-Forwarded-For", "6.6.6.6");
        request.addHeader("CF-Connecting-IP", "2001:db8:1:2:aaaa::1");

        assertThat(limits.addressOf(request)).isEqualTo("10.0.0.1");
        String home = limits("CF-Connecting-IP").addressOf(request);
        request.removeHeader("CF-Connecting-IP");
        request.addHeader("CF-Connecting-IP", "2001:db8:1:2:bbbb::9");
        assertThat(limits("CF-Connecting-IP").addressOf(request)).isEqualTo(home).isEqualTo("20010db800010002");
    }

    private void ask(UUID session, String address, int times) {
        for (int i = 0; i < times; i++) {
            limits.takeQuestion(session, address);
        }
    }

    private VisitorLimits limits(String header) {
        return new VisitorLimits(new VisitorSettings(5, 20, 150, 40, 10, 4, header), () -> now);
    }
}

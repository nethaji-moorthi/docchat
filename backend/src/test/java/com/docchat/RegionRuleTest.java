package com.docchat;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.ZoneId;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

class RegionRuleTest {

    private final RegionRule rule = new RegionRule(true, "");

    @ParameterizedTest
    @ValueSource(strings = {"Europe/London", "Europe/Berlin", "Europe/Zurich", "Europe/Oslo", "Europe/Vaduz",
            "Atlantic/Reykjavik", "Atlantic/Canary", "Asia/Nicosia", "Indian/Reunion", "Europe/SomewhereNew", "GB"})
    void refusesTheRegion(String timeZone) {
        assertThat(rule.isOffered(from(timeZone, null))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Asia/Kolkata", "Asia/Calcutta", "America/New_York", "Australia/Sydney", "Europe/Istanbul",
            "Europe/Belgrade", "UTC", ""})
    void allowsEverywhereElse(String timeZone) {
        assertThat(rule.isOffered(from(timeZone, null))).isTrue();
        assertThat(rule.isOffered(new MockHttpServletRequest())).isTrue();
    }

    @Test
    void usesTheCountryOnlyIfItsHeaderIsConfigured() {
        var fromFrance = from("Asia/Kolkata", "FR");
        assertThat(rule.isOffered(fromFrance)).isTrue();
        var withHeader = new RegionRule(true, "CF-IPCountry");
        assertThat(withHeader.isOffered(fromFrance)).isFalse();
        assertThat(withHeader.isOffered(from("Asia/Kolkata", "IN"))).isTrue();
        assertThat(withHeader.isOffered(from("Europe/Paris", "IN"))).isFalse();
    }

    @Test
    void canBeTurnedOffForThePaidTier() {
        assertThat(new RegionRule(false, "").isOffered(from("Europe/London", null))).isTrue();
    }

    /** Guards against a typing mistake in the list of exceptions. */
    @Test
    void allowsExactlyTheEuropeanTimeZonesOutsideTheRegion() {
        Stream<String> allowed = ZoneId.getAvailableZoneIds().stream().filter(zone -> zone.startsWith("Europe/"))
                .filter(zone -> rule.isOffered(from(zone, null)));
        assertThat(allowed).hasSize(26);
    }

    private static MockHttpServletRequest from(String timeZone, String country) {
        var request = new MockHttpServletRequest();
        request.addHeader("X-Time-Zone", timeZone);
        if (country != null) {
            request.addHeader("CF-IPCountry", country);
        }
        return request;
    }
}

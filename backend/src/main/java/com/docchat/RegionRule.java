package com.docchat;

import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Google allows the free Gemini tier only for apps that are not offered in the European Economic Area, Switzerland or
 * the United Kingdom. The page sends the time zone of the browser. A visitor can change it, so this shows where DocChat
 * is offered rather than proving where somebody is.
 */
@Component
public class RegionRule implements HandlerInterceptor {

    static final String TIME_ZONE = "X-Time-Zone";

    private static final Set<String> COUNTRIES = Set.of("AT", "BE", "BG", "CH", "CY", "CZ", "DE", "DK", "EE", "ES",
            "FI", "FR", "GB", "GR", "HR", "HU", "IE", "IS", "IT", "LI", "LT", "LU", "LV", "MT", "NL", "NO", "PL", "PT", "RO",
            "SE", "SI", "SK",
            // Parts of France with a code of their own
            "GF", "GP", "MF", "MQ", "RE", "YT");

    /** Europe/... time zones of countries outside the region. Any other one is refused, including unknown ones. */
    private static final Set<String> EUROPE_OUTSIDE = Set.of("Andorra", "Astrakhan", "Belgrade", "Chisinau", "Istanbul",
            "Kaliningrad", "Kiev", "Kirov", "Kyiv", "Minsk", "Monaco", "Moscow", "Podgorica", "Samara", "San_Marino",
            "Sarajevo", "Saratov", "Simferopol", "Skopje", "Tirane", "Tiraspol", "Ulyanovsk", "Uzhgorod", "Vatican",
            "Volgograd", "Zaporozhye");

    /** Time zones in the region that do not start with Europe/, and old names that some systems still use */
    private static final Set<String> OTHERS = Set.of("Africa/Ceuta", "America/Cayenne", "America/Guadeloupe",
            "America/Marigot", "America/Martinique", "Arctic/Longyearbyen", "Asia/Famagusta", "Asia/Nicosia",
            "Atlantic/Azores", "Atlantic/Canary", "Atlantic/Jan_Mayen", "Atlantic/Madeira", "Atlantic/Reykjavik",
            "CET", "EET", "Eire", "GB", "GB-Eire", "Iceland", "Indian/Mayotte", "Indian/Reunion", "MET", "Poland",
            "Portugal", "WET");

    private final boolean enabled;
    private final String countryHeader;

    RegionRule(@Value("${docchat.region.enabled}") boolean enabled,
            @Value("${docchat.region.country-header}") String countryHeader) {
        this.enabled = enabled;
        this.countryHeader = countryHeader;
    }

    public boolean isOffered(HttpServletRequest request) {
        if (!enabled) {
            return true;
        }
        String country = countryHeader.isBlank() ? null : request.getHeader(countryHeader);
        return !(country != null && COUNTRIES.contains(country.strip())) && !isInside(request.getHeader(TIME_ZONE));
    }

    private static boolean isInside(String timeZone) {
        if (timeZone == null) {
            return false;
        }
        return timeZone.startsWith("Europe/") ? !EUROPE_OUTSIDE.contains(timeZone.substring("Europe/".length()))
                : OTHERS.contains(timeZone);
    }

    /** Uploads, questions, summaries and searches are all POST. Reading and deleting your own data stays possible. */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (HttpMethod.POST.matches(request.getMethod()) && !isOffered(request)) {
            throw new ResponseStatusException(HttpStatus.UNAVAILABLE_FOR_LEGAL_REASONS,
                    "DocChat is not offered in the European Economic Area, Switzerland or the United Kingdom.");
        }
        return true;
    }
}

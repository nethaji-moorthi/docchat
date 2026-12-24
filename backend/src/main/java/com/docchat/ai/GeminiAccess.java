package com.docchat.ai;

import java.util.concurrent.TimeoutException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.google.genai.errors.ApiException;
import com.google.genai.errors.GenAiIOException;

/** The key check and the visitor messages shared by everything that calls Gemini. */
@Component
public class GeminiAccess {

    private final boolean configured;

    public GeminiAccess(@Value("${docchat.ai.api-key}") String apiKey) {
        this.configured = !apiKey.isBlank();
    }

    public void requireConfigured() {
        if (!configured) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The AI model is not configured.");
        }
    }

    public static boolean isGeminiError(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ApiException || cause instanceof GenAiIOException
                    || cause instanceof TimeoutException) {
                return true;
            }
        }
        return false;
    }

    /** A plain message without provider details. Log the error itself separately. */
    public static String visitorMessage(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ApiException api && api.code() == 429) {
                return "The free AI limit has been reached. Please try again later.";
            }
            if (cause instanceof TimeoutException || cause instanceof GenAiIOException
                    || cause instanceof ApiException busy && busy.code() == 503) {
                return "The AI model is busy right now. Please try again in a few minutes.";
            }
        }
        return "The AI model could not answer. Please try again.";
    }
}

package com.docchat.ai;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** One of DocChat's own limits. The message is written for the visitor. */
public class LimitReachedException extends ResponseStatusException {

    public LimitReachedException(String message) {
        super(HttpStatus.TOO_MANY_REQUESTS, message);
    }
}

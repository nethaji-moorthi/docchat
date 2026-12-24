package com.docchat.chat;

import java.util.regex.Pattern;

import reactor.core.publisher.Flux;

/**
 * Removes an internal ID, like "id=call_0szw55", that the model sometimes writes before its answer.
 * It can arrive in several pieces, so the start of the answer is held back until it is clear what it is.
 */
class ToolIdFilter {

    private static final String START = "id=call_";
    private static final Pattern MAY_CONTINUE = Pattern.compile("\\s*id=call_\\w*\\s*");
    private static final Pattern TOOL_ID = Pattern.compile("^\\s*id=call_\\w+\\s*");

    private final StringBuilder held = new StringBuilder();
    private boolean passed;

    static Flux<String> apply(Flux<String> pieces) {
        return Flux.defer(() -> {
            var filter = new ToolIdFilter();
            return pieces.map(filter::next).concatWith(Flux.defer(() -> Flux.just(filter.rest())))
                    .filter(piece -> !piece.isEmpty());
        });
    }

    private String next(String piece) {
        if (passed) {
            return piece;
        }
        held.append(piece);
        if (START.startsWith(held.toString().stripLeading()) || MAY_CONTINUE.matcher(held).matches()) {
            return "";
        }
        passed = true;
        return withoutId();
    }

    private String rest() {
        return passed ? "" : withoutId();
    }

    private String withoutId() {
        return TOOL_ID.matcher(held).replaceFirst("");
    }
}

package com.docchat.chat;

import java.util.regex.Pattern;

import reactor.core.publisher.Flux;

/**
 * Removes an internal ID that the model sometimes writes on a line before its answer.
 * Seen so far: "id=call_0szw55" and "id:eol". Ordinary text has a space after the colon, so it is left alone.
 * It can arrive in several pieces, so the start of the answer is held back until it is clear what it is.
 */
class ToolIdFilter {

    /** The answer so far could still turn out to be only an ID. */
    private static final Pattern MAY_CONTINUE = Pattern.compile("\\s*(i|id|id[:=]\\S{0,60}\\s*)?");
    /** An ID on its own line, or a tool-call ID anywhere at the start. */
    private static final Pattern TOOL_ID = Pattern.compile("^\\s*(id[:=]\\S{1,60}[ \\t]*\\R\\s*|id=call_\\w+\\s*)");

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
        if (MAY_CONTINUE.matcher(held).matches()) {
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

package com.docchat.chat;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import com.docchat.chat.ChatService.Event;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

/** What the model did to find one answer. Tools run while the answer is streaming, so each step is sent at once. */
class AnswerSteps {

    private final Sinks.Many<Event> events = Sinks.many().unicast().onBackpressureBuffer();
    private final List<String> texts = new CopyOnWriteArrayList<>();

    void add(String text) {
        texts.add(text);
        events.tryEmitNext(new Event("tool", Map.of("text", text)));
    }

    /** Ends the whole answer. An exception thrown inside a tool would only be passed to the model as text. */
    void fail(RuntimeException error) {
        events.tryEmitError(error);
    }

    List<String> texts() {
        return List.copyOf(texts);
    }

    Flux<Event> mergedWith(Flux<Event> answer) {
        return Flux.merge(events.asFlux(), answer.doOnComplete(events::tryEmitComplete));
    }
}

package com.docchat.ai;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayDeque;

/** How much was used in the last 60 seconds. */
class MinuteWindow {

    private static final Duration LENGTH = Duration.ofMinutes(1);

    private record Use(Instant at, int amount) {
    }

    private final int limit;
    private final InstantSource clock;
    private final ArrayDeque<Use> uses = new ArrayDeque<>();
    private int used;

    MinuteWindow(int limit, InstantSource clock) {
        this.limit = limit;
        this.clock = clock;
    }

    synchronized boolean hasRoomFor(int amount) {
        Instant start = clock.instant().minus(LENGTH);
        while (!uses.isEmpty() && !uses.peek().at().isAfter(start)) {
            used -= uses.poll().amount();
        }
        // An amount above the limit could never fit, so it goes alone.
        return used == 0 || used + amount <= limit;
    }

    synchronized boolean tryTake(int amount) {
        if (!hasRoomFor(amount)) {
            return false;
        }
        uses.add(new Use(clock.instant(), amount));
        used += amount;
        return true;
    }
}

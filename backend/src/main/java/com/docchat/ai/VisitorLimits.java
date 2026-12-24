package com.docchat.ai;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.InstantSource;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Stops one visitor from using up what everyone shares. A new session is one click away, so each internet address
 * has limits too. Addresses are personal data: they are kept in memory for one day at most, and never saved or logged.
 */
@Component
public class VisitorLimits {

    private static final String TOMORROW = " Please come back tomorrow.";

    private final VisitorSettings settings;
    private final InstantSource clock;
    private final Map<String, Integer> used = new HashMap<>();
    private LocalDate day;

    @Autowired
    VisitorLimits(VisitorSettings settings) {
        this(settings, InstantSource.system());
    }

    VisitorLimits(VisitorSettings settings, InstantSource clock) {
        this.settings = settings;
        this.clock = clock;
    }

    /** The visitor's internet address, or the proxy's if no trusted header is configured. */
    public String addressOf(HttpServletRequest request) {
        String header = settings.addressHeader();
        String given = header == null || header.isBlank() ? null : request.getHeader(header);
        return network(given == null || given.isBlank() ? request.getRemoteAddr() : given.strip());
    }

    public synchronized void takeQuestion(UUID sessionId, String address) {
        // The address comes first, so that endless new sessions do not fill the memory.
        requireRoom("question@" + address, 1, settings.questionsPerAddress(),
                "Too many questions have come from your internet connection today." + TOMORROW);
        requireRoom("question:" + sessionId, 1, settings.questionsPerDay(),
                "You have reached the limit of %d questions a day.".formatted(settings.questionsPerDay()) + TOMORROW);
        add("question@" + address, 1);
        add("question:" + sessionId, 1);
    }

    public synchronized void takeUpload(String address, long filesNow) {
        if (filesNow >= settings.filesAtOnce()) {
            throw new LimitReachedException("You can keep %d files at a time. Delete one to upload another."
                    .formatted(settings.filesAtOnce()));
        }
        requireRoom("upload@" + address, 1, settings.uploadsPerAddress(),
                "Too many files have come from your internet connection today." + TOMORROW);
        add("upload@" + address, 1);
    }

    /** Counts the length of documents, because a manual costs far more than a note. */
    public synchronized void takeChunks(UUID sessionId, int chunks) {
        requireRoom("chunks:" + sessionId, chunks, settings.chunksPerDay(),
                "This is more text than one visitor can upload in a day, which is about %d full pages."
                        .formatted(settings.chunksPerDay() / 2));
        add("chunks:" + sessionId, chunks);
    }

    private void requireRoom(String key, int amount, int limit, String message) {
        LocalDate today = LocalDate.ofInstant(clock.instant(), GeminiBudget.GOOGLE_DAY);
        if (!today.equals(day)) {
            used.clear();
            day = today;
        }
        if (used.getOrDefault(key, 0) + amount > limit) {
            throw new LimitReachedException(message);
        }
    }

    private void add(String key, int amount) {
        used.merge(key, amount, Integer::sum);
    }

    /** One home connection has billions of IPv6 addresses that share the first half, so only that half counts. */
    private static String network(String address) {
        if (!address.contains(":")) {
            return address;
        }
        try {
            if (InetAddress.getByName(address) instanceof Inet6Address six) {
                return HexFormat.of().formatHex(Arrays.copyOf(six.getAddress(), 8));
            }
        } catch (UnknownHostException e) {
            // Not an address. Counted as it is.
        }
        return address;
    }
}

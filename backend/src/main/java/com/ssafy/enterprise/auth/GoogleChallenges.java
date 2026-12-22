package com.ssafy.enterprise.auth;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;

import org.springframework.stereotype.Component;

/** Single-use, browser-bound challenges for a single application instance. */
@Component
class GoogleChallenges {
    static final Duration TTL = Duration.ofMinutes(3);
    private static final int LIMIT = 4096;
    private final SecureRandom random = new SecureRandom();
    private final LinkedHashMap<String, Entry> entries = new LinkedHashMap<>();
    private final Clock clock;

    GoogleChallenges() { this(Clock.systemUTC()); }
    GoogleChallenges(Clock clock) { this.clock = clock; }

    record Entry(String browser, String nonce, Instant expiresAt) {
        @Override public String toString() { return "Entry[redacted]"; }
    }

    synchronized Entry start(String previous) {
        var now = clock.instant();
        entries.remove(previous);
        while (!entries.isEmpty() && (entries.size() >= LIMIT
                || !entries.firstEntry().getValue().expiresAt().isAfter(now))) {
            entries.pollFirstEntry();
        }
        var entry = new Entry(randomValue(), randomValue(), now.plus(TTL));
        entries.put(entry.browser(), entry);
        return entry;
    }

    synchronized String consume(String browser) {
        var entry = entries.remove(browser);
        if (entry == null || !entry.expiresAt().isAfter(clock.instant())) throw GoogleIdentityVerifier.denied();
        return entry.nonce();
    }

    private String randomValue() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}

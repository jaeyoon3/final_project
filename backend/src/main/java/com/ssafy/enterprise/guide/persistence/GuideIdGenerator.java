package com.ssafy.enterprise.guide.persistence;

import java.security.SecureRandom;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Supplies positive BIGINT IDs without requiring AUTO_INCREMENT or another table. */
@Component
@Profile("mysql")
public class GuideIdGenerator {

    // Also exactly representable by JavaScript clients. DB PK collisions are retried on insert.
    private static final long MAX_ID = 9_007_199_254_740_991L;
    private final SecureRandom random = new SecureRandom();

    public long nextId() {
        return random.nextLong(1, MAX_ID + 1);
    }
}

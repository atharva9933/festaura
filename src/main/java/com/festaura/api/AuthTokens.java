package com.festaura.api;

import com.festaura.model.User;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Opaque random bearer tokens kept in memory (they end when the API process stops), plus a login throttle. */
public class AuthTokens {

    public static final Duration LIFETIME = Duration.ofHours(8);
    public static final int MAX_FAILURES = 5;
    public static final Duration FAILURE_WINDOW = Duration.ofMinutes(5);

    private record Session(User user, Instant expires) {
    }

    private final SecureRandom random = new SecureRandom();
    private final Map<String, Session> sessions = new HashMap<>();
    private final Map<String, Deque<Instant>> failures = new HashMap<>();
    private final Clock clock;

    public AuthTokens() {
        this(Clock.systemUTC());
    }

    public AuthTokens(Clock clock) {
        this.clock = clock;
    }

    public synchronized String issue(User user) {
        byte[] raw = new byte[32];
        random.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        sessions.put(token, new Session(user, clock.instant().plus(LIFETIME)));
        return token;
    }

    /** The user behind the token, or null when it is unknown or expired. */
    public synchronized User lookup(String token) {
        if (token == null) return null;
        Session s = sessions.get(token);
        if (s == null) return null;
        if (!clock.instant().isBefore(s.expires())) {
            sessions.remove(token);
            return null;
        }
        return s.user();
    }

    public synchronized void revoke(String token) {
        if (token != null) sessions.remove(token);
    }

    /** True when this email has failed too often recently; checked before the password is even tried. */
    public synchronized boolean isLocked(String email) {
        Deque<Instant> q = failures.get(key(email));
        if (q == null) return false;
        prune(q);
        return q.size() >= MAX_FAILURES;
    }

    public synchronized void recordFailure(String email) {
        Deque<Instant> q = failures.computeIfAbsent(key(email), k -> new ArrayDeque<>());
        prune(q);
        q.addLast(clock.instant());
    }

    public synchronized void clearFailures(String email) {
        failures.remove(key(email));
    }

    private void prune(Deque<Instant> q) {
        Instant cutoff = clock.instant().minus(FAILURE_WINDOW);
        while (!q.isEmpty() && q.peekFirst().isBefore(cutoff)) q.pollFirst();
    }

    private static String key(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}

// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network.core;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.LongSupplier;

/**
 * Client-side rate limiter for BeaconDB lookups:
 * <ul>
 *   <li>Minimum spacing between consecutive requests ({@link #DEFAULT_MIN_INTERVAL_MS}).</li>
 *   <li>Sliding window budget ({@link #DEFAULT_MAX_REQUESTS_PER_WINDOW} per
 *       {@link #DEFAULT_WINDOW_MS}).</li>
 *   <li>Server backoff on HTTP 429 / 5xx (honouring {@code Retry-After} seconds when present,
 *       otherwise exponential backoff up to {@link #MAX_BACKOFF_MS}).</li>
 * </ul>
 */
public final class RateLimiter {
    public static final long DEFAULT_MIN_INTERVAL_MS = 15 * 1000L;
    public static final int DEFAULT_MAX_REQUESTS_PER_WINDOW = 20;
    public static final long DEFAULT_WINDOW_MS = 10 * 60 * 1000L;
    public static final long INITIAL_BACKOFF_MS = 60 * 1000L;
    public static final long MAX_BACKOFF_MS = 15 * 60 * 1000L;
    public static final long MIN_RETRY_AFTER_MS = 15 * 1000L;

    private final LongSupplier clockMs;
    private final long minIntervalMs;
    private final int maxRequestsPerWindow;
    private final long windowMs;

    private final Deque<Long> requestTimestamps = new ArrayDeque<>();
    private long lastRequestMs = Long.MIN_VALUE;
    private long blockedUntilMs = Long.MIN_VALUE;
    private int consecutiveServerErrors = 0;

    public RateLimiter(LongSupplier clockMs) {
        this(clockMs, DEFAULT_MIN_INTERVAL_MS, DEFAULT_MAX_REQUESTS_PER_WINDOW, DEFAULT_WINDOW_MS);
    }

    public RateLimiter(
            LongSupplier clockMs, long minIntervalMs, int maxRequestsPerWindow, long windowMs) {
        this.clockMs = clockMs;
        this.minIntervalMs = minIntervalMs;
        this.maxRequestsPerWindow = maxRequestsPerWindow;
        this.windowMs = windowMs;
    }

    /**
     * Attempts to consume one request slot. Returns {@code true} if allowed, or {@code false}
     * if rate-limited or in server backoff.
     */
    public synchronized boolean tryAcquire() {
        long now = clockMs.getAsLong();
        if (remainingDelayMsLocked(now) > 0L) {
            return false;
        }
        pruneWindowLocked(now);
        lastRequestMs = now;
        requestTimestamps.addLast(now);
        return true;
    }

    /** Milliseconds until the next request would be permitted (0 if permitted now). */
    public synchronized long remainingDelayMs() {
        return remainingDelayMsLocked(clockMs.getAsLong());
    }

    /** Resets exponential error backoff after a normal response (e.g. HTTP 200 or 404). */
    public synchronized void recordNormalResponse() {
        consecutiveServerErrors = 0;
        blockedUntilMs = Long.MIN_VALUE;
    }

    /**
     * Applies backoff after HTTP 429 or 5xx. If {@code retryAfterHeader} parses as a non-negative
     * integer number of seconds, uses that (clamped to [{@link #MIN_RETRY_AFTER_MS},
     * {@link #MAX_BACKOFF_MS}]); otherwise applies exponential backoff.
     */
    public synchronized void recordServerBackoff(String retryAfterHeader) {
        long now = clockMs.getAsLong();
        consecutiveServerErrors = Math.min(consecutiveServerErrors + 1, 10);

        long delayMs = parseRetryAfterMs(retryAfterHeader);
        if (delayMs < 0L) {
            long factor = 1L << Math.min(consecutiveServerErrors - 1, 4);
            delayMs = Math.min(MAX_BACKOFF_MS, INITIAL_BACKOFF_MS * factor);
        }
        blockedUntilMs = Math.max(blockedUntilMs, now + delayMs);
    }

    public synchronized int recentRequestCount() {
        pruneWindowLocked(clockMs.getAsLong());
        return requestTimestamps.size();
    }

    public synchronized void reset() {
        requestTimestamps.clear();
        lastRequestMs = Long.MIN_VALUE;
        blockedUntilMs = Long.MIN_VALUE;
        consecutiveServerErrors = 0;
    }

    static long parseRetryAfterMs(String header) {
        if (header == null) {
            return -1L;
        }
        String trimmed = header.trim();
        if (trimmed.isEmpty()) {
            return -1L;
        }
        try {
            long seconds = Long.parseLong(trimmed);
            if (seconds < 0L) {
                return -1L;
            }
            long ms = seconds > (MAX_BACKOFF_MS / 1000L) ? MAX_BACKOFF_MS : seconds * 1000L;
            return Math.max(MIN_RETRY_AFTER_MS, Math.min(MAX_BACKOFF_MS, ms));
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    private long remainingDelayMsLocked(long now) {
        long wait = 0L;
        if (blockedUntilMs != Long.MIN_VALUE && now < blockedUntilMs) {
            wait = Math.max(wait, blockedUntilMs - now);
        }
        if (lastRequestMs != Long.MIN_VALUE) {
            long nextMin = lastRequestMs + minIntervalMs;
            if (now < nextMin) {
                wait = Math.max(wait, nextMin - now);
            }
        }
        pruneWindowLocked(now);
        if (requestTimestamps.size() >= maxRequestsPerWindow) {
            long oldest = requestTimestamps.peekFirst();
            long windowFree = oldest + windowMs;
            if (now < windowFree) {
                wait = Math.max(wait, windowFree - now);
            }
        }
        return wait;
    }

    private void pruneWindowLocked(long now) {
        while (!requestTimestamps.isEmpty() && now - requestTimestamps.peekFirst() >= windowMs) {
            requestTimestamps.removeFirst();
        }
    }
}

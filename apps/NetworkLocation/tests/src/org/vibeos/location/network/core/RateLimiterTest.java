// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicLong;

public final class RateLimiterTest {

    @Test
    public void enforcesMinimumIntervalBetweenRequests() {
        AtomicLong now = new AtomicLong(100_000L);
        RateLimiter rl = new RateLimiter(now::get, 15_000L, 10, 600_000L);

        assertTrue(rl.tryAcquire());
        assertFalse(rl.tryAcquire());
        assertEquals(15_000L, rl.remainingDelayMs());

        now.addAndGet(14_999L);
        assertFalse(rl.tryAcquire());
        assertEquals(1L, rl.remainingDelayMs());

        now.addAndGet(1L);
        assertTrue(rl.tryAcquire());
    }

    @Test
    public void enforcesSlidingWindowBudget() {
        AtomicLong now = new AtomicLong(0L);
        RateLimiter rl = new RateLimiter(now::get, 1_000L, 3, 10_000L);

        assertTrue(rl.tryAcquire());
        now.addAndGet(1_000L);
        assertTrue(rl.tryAcquire());
        now.addAndGet(1_000L);
        assertTrue(rl.tryAcquire());

        // 4th request within 10 s window must wait until oldest (t=0) expires at t=10_000
        now.addAndGet(1_000L); // t=3_000
        assertFalse(rl.tryAcquire());
        assertEquals(7_000L, rl.remainingDelayMs());

        now.set(10_000L);
        assertTrue(rl.tryAcquire());
    }

    @Test
    public void respectsRetryAfterAndExponentialBackoff() {
        AtomicLong now = new AtomicLong(1_000L);
        RateLimiter rl = new RateLimiter(now::get, 1_000L, 10, 600_000L);

        // Retry-After header in seconds
        rl.recordServerBackoff("45");
        assertFalse(rl.tryAcquire());
        assertEquals(45_000L, rl.remainingDelayMs());

        // Huge Retry-After clamped to MAX_BACKOFF_MS
        rl.recordServerBackoff("999999");
        assertEquals(RateLimiter.MAX_BACKOFF_MS, rl.remainingDelayMs());

        // Normal response clears server backoff
        rl.recordNormalResponse();
        assertEquals(0L, rl.remainingDelayMs());

        // Exponential backoff without Retry-After: 60s -> 120s -> 240s
        rl.recordServerBackoff(null);
        assertEquals(60_000L, rl.remainingDelayMs());
        rl.recordServerBackoff(null);
        assertEquals(120_000L, rl.remainingDelayMs());
        rl.recordServerBackoff("not-a-number");
        assertEquals(240_000L, rl.remainingDelayMs());

        now.addAndGet(240_000L);
        assertTrue(rl.tryAcquire());
    }
}

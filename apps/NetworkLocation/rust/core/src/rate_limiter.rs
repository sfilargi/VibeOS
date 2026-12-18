// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Client-side rate limiter for BeaconDB lookups:
//! - Minimum spacing between consecutive requests ([`DEFAULT_MIN_INTERVAL_MS`]).
//! - Sliding window budget ([`DEFAULT_MAX_REQUESTS_PER_WINDOW`] per [`DEFAULT_WINDOW_MS`]).
//! - Server backoff on HTTP 429 / 5xx (honouring `Retry-After` seconds when present,
//!   otherwise exponential backoff up to [`MAX_BACKOFF_MS`]).

use std::collections::VecDeque;

use crate::trim_java;

/// Default minimum spacing between consecutive BeaconDB requests (15 seconds).
pub const DEFAULT_MIN_INTERVAL_MS: i64 = 15 * 1000;
/// Default maximum requests permitted in one sliding window (20).
pub const DEFAULT_MAX_REQUESTS_PER_WINDOW: i32 = 20;
/// Default sliding window duration (10 minutes).
pub const DEFAULT_WINDOW_MS: i64 = 10 * 60 * 1000;
/// Initial exponential backoff duration on HTTP 429 / 5xx (60 seconds).
pub const INITIAL_BACKOFF_MS: i64 = 60 * 1000;
/// Maximum backoff duration (15 minutes).
pub const MAX_BACKOFF_MS: i64 = 15 * 60 * 1000;
/// Minimum clamped `Retry-After` delay (15 seconds).
pub const MIN_RETRY_AFTER_MS: i64 = 15 * 1000;

/// Client-side rate limiter with injectable monotonic millisecond clock.
pub struct RateLimiter {
    clock_ms: Box<dyn Fn() -> i64 + Send>,
    min_interval_ms: i64,
    max_requests_per_window: i32,
    window_ms: i64,

    request_timestamps: VecDeque<i64>,
    last_request_ms: i64,
    blocked_until_ms: i64,
    consecutive_server_errors: i32,
}

impl RateLimiter {
    /// Creates a rate limiter with default limits using `clock_ms`.
    pub fn new(clock_ms: impl Fn() -> i64 + Send + 'static) -> Self {
        Self::with_config(
            clock_ms,
            DEFAULT_MIN_INTERVAL_MS,
            DEFAULT_MAX_REQUESTS_PER_WINDOW,
            DEFAULT_WINDOW_MS,
        )
    }

    /// Creates a rate limiter with custom limits using `clock_ms`.
    pub fn with_config(
        clock_ms: impl Fn() -> i64 + Send + 'static,
        min_interval_ms: i64,
        max_requests_per_window: i32,
        window_ms: i64,
    ) -> Self {
        Self {
            clock_ms: Box::new(clock_ms),
            min_interval_ms,
            max_requests_per_window,
            window_ms,
            request_timestamps: VecDeque::new(),
            last_request_ms: i64::MIN,
            blocked_until_ms: i64::MIN,
            consecutive_server_errors: 0,
        }
    }

    /// Creates a rate limiter whose callers supply timestamps explicitly via `*_at` methods
    /// (used by the JNI bridge so Java's `LongSupplier` supplies each timestamp).
    pub fn with_manual_clock(
        min_interval_ms: i64,
        max_requests_per_window: i32,
        window_ms: i64,
    ) -> Self {
        Self::with_config(|| 0, min_interval_ms, max_requests_per_window, window_ms)
    }

    /// Attempts to consume one request slot using the injected clock.
    /// Returns `true` if allowed, or `false` if rate-limited or in server backoff.
    pub fn try_acquire(&mut self) -> bool {
        let now = (self.clock_ms)();
        self.try_acquire_at(now)
    }

    /// Attempts to consume one request slot at explicit timestamp `now_ms`.
    pub fn try_acquire_at(&mut self, now_ms: i64) -> bool {
        if self.remaining_delay_ms_at(now_ms) > 0 {
            return false;
        }
        self.prune_window(now_ms);
        self.last_request_ms = now_ms;
        self.request_timestamps.push_back(now_ms);
        true
    }

    /// Milliseconds until the next request would be permitted (0 if permitted now).
    pub fn remaining_delay_ms(&mut self) -> i64 {
        let now = (self.clock_ms)();
        self.remaining_delay_ms_at(now)
    }

    /// Milliseconds until the next request would be permitted at explicit timestamp `now_ms`.
    pub fn remaining_delay_ms_at(&mut self, now_ms: i64) -> i64 {
        let mut wait = 0_i64;
        if self.blocked_until_ms != i64::MIN && now_ms < self.blocked_until_ms {
            wait = wait.max(self.blocked_until_ms.wrapping_sub(now_ms));
        }
        if self.last_request_ms != i64::MIN {
            let next_min = self.last_request_ms.wrapping_add(self.min_interval_ms);
            if now_ms < next_min {
                wait = wait.max(next_min.wrapping_sub(now_ms));
            }
        }
        self.prune_window(now_ms);
        if (self.request_timestamps.len() as i64) >= i64::from(self.max_requests_per_window)
            && let Some(&oldest) = self.request_timestamps.front()
        {
            let window_free = oldest.wrapping_add(self.window_ms);
            if now_ms < window_free {
                wait = wait.max(window_free.wrapping_sub(now_ms));
            }
        }
        wait
    }

    /// Resets exponential error backoff after a normal response (e.g. HTTP 200 or 404).
    pub fn record_normal_response(&mut self) {
        self.consecutive_server_errors = 0;
        self.blocked_until_ms = i64::MIN;
    }

    /// Applies backoff after HTTP 429 or 5xx using the injected clock.
    pub fn record_server_backoff(&mut self, retry_after_header: Option<&str>) {
        let now = (self.clock_ms)();
        self.record_server_backoff_at(retry_after_header, now);
    }

    /// Applies backoff after HTTP 429 or 5xx at explicit timestamp `now_ms`.
    pub fn record_server_backoff_at(&mut self, retry_after_header: Option<&str>, now_ms: i64) {
        self.consecutive_server_errors = (self.consecutive_server_errors + 1).min(10);

        let mut delay_ms = parse_retry_after_ms(retry_after_header);
        if delay_ms < 0 {
            let shift = (self.consecutive_server_errors - 1).min(4);
            let factor = 1_i64 << shift;
            delay_ms = MAX_BACKOFF_MS.min(INITIAL_BACKOFF_MS * factor);
        }
        self.blocked_until_ms = self.blocked_until_ms.max(now_ms.wrapping_add(delay_ms));
    }

    /// Returns the number of requests recorded in the current sliding window.
    pub fn recent_request_count(&mut self) -> i32 {
        let now = (self.clock_ms)();
        self.recent_request_count_at(now)
    }

    /// Returns the number of requests recorded in the sliding window at `now_ms`.
    pub fn recent_request_count_at(&mut self, now_ms: i64) -> i32 {
        self.prune_window(now_ms);
        self.request_timestamps.len() as i32
    }

    /// Resets all rate-limit history and backoff state.
    pub fn reset(&mut self) {
        self.request_timestamps.clear();
        self.last_request_ms = i64::MIN;
        self.blocked_until_ms = i64::MIN;
        self.consecutive_server_errors = 0;
    }

    fn prune_window(&mut self, now_ms: i64) {
        while let Some(&oldest) = self.request_timestamps.front() {
            if now_ms.wrapping_sub(oldest) >= self.window_ms {
                self.request_timestamps.pop_front();
            } else {
                break;
            }
        }
    }
}

/// Parses an HTTP `Retry-After` integer-seconds header into clamped milliseconds
/// in `[MIN_RETRY_AFTER_MS, MAX_BACKOFF_MS]`, or `-1` if null/empty/invalid/negative.
pub fn parse_retry_after_ms(header: Option<&str>) -> i64 {
    let Some(raw) = header else {
        return -1;
    };
    let trimmed = trim_java(raw);
    if trimmed.is_empty() {
        return -1;
    }
    let Ok(seconds) = trimmed.parse::<i64>() else {
        return -1;
    };
    if seconds < 0 {
        return -1;
    }
    let ms = if seconds > (MAX_BACKOFF_MS / 1000) {
        MAX_BACKOFF_MS
    } else {
        seconds * 1000
    };
    ms.clamp(MIN_RETRY_AFTER_MS, MAX_BACKOFF_MS)
}

#[cfg(test)]
mod tests {
    use std::sync::Arc;
    use std::sync::atomic::{AtomicI64, Ordering};

    use super::*;

    #[test]
    fn enforces_minimum_interval_between_requests() {
        let now = Arc::new(AtomicI64::new(100_000));
        let clk = Arc::clone(&now);
        let mut rl =
            RateLimiter::with_config(move || clk.load(Ordering::Relaxed), 15_000, 10, 600_000);

        assert!(rl.try_acquire());
        assert!(!rl.try_acquire());
        assert_eq!(rl.remaining_delay_ms(), 15_000);

        now.fetch_add(14_999, Ordering::Relaxed);
        assert!(!rl.try_acquire());
        assert_eq!(rl.remaining_delay_ms(), 1);

        now.fetch_add(1, Ordering::Relaxed);
        assert!(rl.try_acquire());
    }

    #[test]
    fn enforces_sliding_window_budget() {
        let now = Arc::new(AtomicI64::new(0));
        let clk = Arc::clone(&now);
        let mut rl =
            RateLimiter::with_config(move || clk.load(Ordering::Relaxed), 1_000, 3, 10_000);

        assert!(rl.try_acquire());
        now.fetch_add(1_000, Ordering::Relaxed);
        assert!(rl.try_acquire());
        now.fetch_add(1_000, Ordering::Relaxed);
        assert!(rl.try_acquire());

        // 4th request within 10 s window must wait until oldest (t=0) expires at t=10_000
        now.fetch_add(1_000, Ordering::Relaxed); // t=3_000
        assert!(!rl.try_acquire());
        assert_eq!(rl.remaining_delay_ms(), 7_000);

        now.store(10_000, Ordering::Relaxed);
        assert!(rl.try_acquire());
    }

    #[test]
    fn respects_retry_after_and_exponential_backoff() {
        let now = Arc::new(AtomicI64::new(1_000));
        let clk = Arc::clone(&now);
        let mut rl =
            RateLimiter::with_config(move || clk.load(Ordering::Relaxed), 1_000, 10, 600_000);

        // Retry-After header in seconds
        rl.record_server_backoff(Some("45"));
        assert!(!rl.try_acquire());
        assert_eq!(rl.remaining_delay_ms(), 45_000);

        // Huge Retry-After clamped to MAX_BACKOFF_MS
        rl.record_server_backoff(Some("999999"));
        assert_eq!(rl.remaining_delay_ms(), MAX_BACKOFF_MS);

        // Normal response clears server backoff
        rl.record_normal_response();
        assert_eq!(rl.remaining_delay_ms(), 0);

        // Exponential backoff without Retry-After: 60s -> 120s -> 240s
        rl.record_server_backoff(None);
        assert_eq!(rl.remaining_delay_ms(), 60_000);
        rl.record_server_backoff(None);
        assert_eq!(rl.remaining_delay_ms(), 120_000);
        rl.record_server_backoff(Some("not-a-number"));
        assert_eq!(rl.remaining_delay_ms(), 240_000);

        now.fetch_add(240_000, Ordering::Relaxed);
        assert!(rl.try_acquire());
    }

    #[test]
    fn parse_retry_after_clamping_backoff_cap_recent_count_and_reset() {
        assert_eq!(parse_retry_after_ms(None), -1);
        assert_eq!(parse_retry_after_ms(Some("")), -1);
        assert_eq!(parse_retry_after_ms(Some("   ")), -1);
        assert_eq!(parse_retry_after_ms(Some("-1")), -1);
        assert_eq!(
            parse_retry_after_ms(Some("Wed, 21 Oct 2026 07:28:00 GMT")),
            -1
        );
        assert_eq!(parse_retry_after_ms(Some("0")), MIN_RETRY_AFTER_MS);
        assert_eq!(parse_retry_after_ms(Some("-0")), MIN_RETRY_AFTER_MS);
        assert_eq!(parse_retry_after_ms(Some("+5")), MIN_RETRY_AFTER_MS);
        assert_eq!(parse_retry_after_ms(Some(" 30 ")), 30_000);
        assert_eq!(parse_retry_after_ms(Some("900")), MAX_BACKOFF_MS);
        assert_eq!(
            parse_retry_after_ms(Some("9223372036854775807")),
            MAX_BACKOFF_MS
        );
        assert_eq!(parse_retry_after_ms(Some("99999999999999999999999999")), -1);

        let now = Arc::new(AtomicI64::new(50_000));
        let clk = Arc::clone(&now);
        let mut rl = RateLimiter::new(move || clk.load(Ordering::Relaxed));
        assert_eq!(rl.recent_request_count(), 0);
        assert!(rl.try_acquire());
        assert_eq!(rl.recent_request_count(), 1);

        // Exponential cap at 5th error: 60s -> 120s -> 240s -> 480s -> 900s (clamped from 960s).
        for expected in [60_000, 120_000, 240_000, 480_000, 900_000, 900_000] {
            rl.record_server_backoff(None);
            assert_eq!(rl.remaining_delay_ms(), expected);
        }

        // Shorter Retry-After cannot shorten existing blocked_until_ms.
        rl.record_server_backoff(Some("30"));
        assert_eq!(rl.remaining_delay_ms(), 900_000);

        // Reset clears window and backoff.
        rl.reset();
        assert_eq!(rl.recent_request_count(), 0);
        assert_eq!(rl.remaining_delay_ms(), 0);
        assert!(rl.try_acquire());
    }
}

// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Bounded in-memory LRU cache of recent BeaconDB lookup results (positive fixes and
//! short-lived negative 404 results). Never persisted to disk and cleared whenever the
//! user disables network location.

use std::collections::{BTreeSet, VecDeque};

use crate::types::{BeaconDbFix, FilteredQuery};

/// Default maximum number of cached entries.
pub const DEFAULT_MAX_ENTRIES: i32 = 32;
/// Default TTL for positive geolocation fixes (5 minutes).
pub const DEFAULT_POSITIVE_TTL_MS: i64 = 5 * 60 * 1000;
/// Default TTL for negative (HTTP 404) results (60 seconds).
pub const DEFAULT_NEGATIVE_TTL_MS: i64 = 60 * 1000;
/// Minimum Jaccard BSSID overlap ratio required for a Wi-Fi cache hit.
pub const WIFI_OVERLAP_THRESHOLD: f64 = 0.5;

/// Result of a cache lookup: distinguishes a miss from a cached negative (404) entry.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct LookupResult {
    /// Whether a matching (positive or negative) entry was found.
    pub hit: bool,
    /// `Some(fix)` on a positive hit; `None` on a negative hit or miss.
    pub fix: Option<BeaconDbFix>,
}

impl LookupResult {
    /// Creates a cache miss result.
    pub fn miss() -> Self {
        Self {
            hit: false,
            fix: None,
        }
    }

    /// Creates a positive cache hit result.
    pub fn positive(fix: BeaconDbFix) -> Self {
        Self {
            hit: true,
            fix: Some(fix),
        }
    }

    /// Creates a negative (404) cache hit result.
    pub fn negative() -> Self {
        Self {
            hit: true,
            fix: None,
        }
    }
}

struct Entry {
    bssids: BTreeSet<String>,
    primary_cell_key: Option<String>,
    fix: Option<BeaconDbFix>, // None means negative (404)
    expires_at_ms: i64,
}

/// Bounded in-memory LRU cache with injectable monotonic millisecond clock.
pub struct LocationCache {
    clock_ms: Box<dyn Fn() -> i64 + Send>,
    max_entries: usize,
    positive_ttl_ms: i64,
    negative_ttl_ms: i64,
    entries: VecDeque<Entry>,
}

impl LocationCache {
    /// Creates a cache with default capacity and TTLs using `clock_ms`.
    pub fn new(clock_ms: impl Fn() -> i64 + Send + 'static) -> Self {
        Self::with_config(
            clock_ms,
            DEFAULT_MAX_ENTRIES,
            DEFAULT_POSITIVE_TTL_MS,
            DEFAULT_NEGATIVE_TTL_MS,
        )
    }

    /// Creates a cache with explicit capacity and TTLs using `clock_ms`.
    pub fn with_config(
        clock_ms: impl Fn() -> i64 + Send + 'static,
        max_entries: i32,
        positive_ttl_ms: i64,
        negative_ttl_ms: i64,
    ) -> Self {
        Self {
            clock_ms: Box::new(clock_ms),
            max_entries: usize::try_from(max_entries).unwrap_or(0),
            positive_ttl_ms,
            negative_ttl_ms,
            entries: VecDeque::new(),
        }
    }

    /// Creates a cache whose callers supply timestamps explicitly via `*_at` methods
    /// (used by the JNI bridge so Java's `LongSupplier` supplies each timestamp).
    pub fn with_manual_clock(max_entries: i32, positive_ttl_ms: i64, negative_ttl_ms: i64) -> Self {
        Self::with_config(|| 0, max_entries, positive_ttl_ms, negative_ttl_ms)
    }

    /// Looks up `query` using the injected clock.
    pub fn lookup(&mut self, query: &FilteredQuery) -> LookupResult {
        if !query.is_queryable() {
            return LookupResult::miss();
        }
        let now = (self.clock_ms)();
        self.lookup_at(query, now)
    }

    /// Looks up `query` at explicit timestamp `now_ms`.
    pub fn lookup_at(&mut self, query: &FilteredQuery, now_ms: i64) -> LookupResult {
        if !query.is_queryable() {
            return LookupResult::miss();
        }
        self.prune_expired(now_ms);

        let query_bssids = query.bssid_set();
        let query_cell = query.primary_cell_key();

        let mut best_idx: Option<usize> = None;
        let mut best_score = -1.0_f64;
        for (i, entry) in self.entries.iter().enumerate() {
            let score = match_score(&query_bssids, query_cell.as_deref(), entry);
            if score >= 0.0 && score > best_score {
                best_score = score;
                best_idx = Some(i);
            }
        }
        let Some(idx) = best_idx else {
            return LookupResult::miss();
        };
        let Some(best) = self.entries.remove(idx) else {
            return LookupResult::miss();
        };
        let fix = best.fix;
        // Promote to MRU.
        self.entries.push_front(best);
        match fix {
            Some(f) => LookupResult::positive(f),
            None => LookupResult::negative(),
        }
    }

    /// Stores a positive geolocation fix for `query` using the injected clock.
    pub fn put_positive(&mut self, query: &FilteredQuery, fix: BeaconDbFix) {
        if !query.is_queryable() {
            return;
        }
        let now = (self.clock_ms)();
        self.put_positive_at(query, fix, now);
    }

    /// Stores a positive geolocation fix for `query` at explicit timestamp `now_ms`.
    pub fn put_positive_at(&mut self, query: &FilteredQuery, fix: BeaconDbFix, now_ms: i64) {
        if !query.is_queryable() {
            return;
        }
        self.put_entry(query, Some(fix), self.positive_ttl_ms, now_ms);
    }

    /// Stores a negative (404) result for `query` using the injected clock.
    pub fn put_negative(&mut self, query: &FilteredQuery) {
        if !query.is_queryable() {
            return;
        }
        let now = (self.clock_ms)();
        self.put_negative_at(query, now);
    }

    /// Stores a negative (404) result for `query` at explicit timestamp `now_ms`.
    pub fn put_negative_at(&mut self, query: &FilteredQuery, now_ms: i64) {
        if !query.is_queryable() {
            return;
        }
        self.put_entry(query, None, self.negative_ttl_ms, now_ms);
    }

    /// Empties all entries immediately.
    pub fn clear(&mut self) {
        self.entries.clear();
    }

    /// Prunes expired entries using the injected clock and returns the current entry count.
    pub fn size(&mut self) -> usize {
        let now = (self.clock_ms)();
        self.size_at(now)
    }

    /// Prunes expired entries at `now_ms` and returns the current entry count.
    pub fn size_at(&mut self, now_ms: i64) -> usize {
        self.prune_expired(now_ms);
        self.entries.len()
    }

    fn put_entry(
        &mut self,
        query: &FilteredQuery,
        fix: Option<BeaconDbFix>,
        ttl_ms: i64,
        now_ms: i64,
    ) {
        self.prune_expired(now_ms);
        let bssids = query.bssid_set();
        let primary_cell = query.primary_cell_key();

        // Replace any identical fingerprint before inserting at MRU head.
        self.entries
            .retain(|e| !(e.bssids == bssids && e.primary_cell_key == primary_cell));

        self.entries.push_front(Entry {
            bssids,
            primary_cell_key: primary_cell,
            fix,
            expires_at_ms: now_ms.wrapping_add(ttl_ms),
        });
        while self.entries.len() > self.max_entries {
            self.entries.pop_back();
        }
    }

    fn prune_expired(&mut self, now_ms: i64) {
        self.entries.retain(|e| now_ms < e.expires_at_ms);
    }
}

fn match_score(query_bssids: &BTreeSet<String>, query_cell: Option<&str>, entry: &Entry) -> f64 {
    if !query_bssids.is_empty() && !entry.bssids.is_empty() {
        let intersection = query_bssids.intersection(&entry.bssids).count();
        if intersection == 0 {
            return -1.0;
        }
        let union = query_bssids.len() + entry.bssids.len() - intersection;
        let jaccard = (intersection as f64) / (union as f64);
        return if jaccard >= WIFI_OVERLAP_THRESHOLD {
            jaccard
        } else {
            -1.0
        };
    }
    if query_bssids.is_empty()
        && entry.bssids.is_empty()
        && query_cell.is_some()
        && query_cell == entry.primary_cell_key.as_deref()
    {
        return 1.0;
    }
    -1.0
}

#[cfg(test)]
mod tests {
    use std::sync::Arc;
    use std::sync::atomic::{AtomicI64, Ordering};

    use super::*;
    use crate::request::filter;
    use crate::types::{CellObservation, WifiObservation};

    fn wifi_query(macs: &[&str]) -> FilteredQuery {
        let obs: Vec<WifiObservation> = macs
            .iter()
            .enumerate()
            .map(|(i, &mac)| WifiObservation::new(mac, format!("AP{i}"), -60 - i as i32, 1_000))
            .collect();
        filter(&obs, &[])
    }

    fn cell_query(cid: i64) -> FilteredQuery {
        filter(
            &[],
            &[CellObservation::new(
                "lte",
                310,
                410,
                100,
                cid,
                Some(-85),
                true,
            )],
        )
    }

    #[test]
    fn exact_and_high_overlap_wifi_hits_and_low_overlap_misses() {
        let now = Arc::new(AtomicI64::new(10_000));
        let clk = Arc::clone(&now);
        let mut cache = LocationCache::new(move || clk.load(Ordering::Relaxed));
        let fix = BeaconDbFix::new(48.8566, 2.3522, 35.0);

        let q1 = wifi_query(&[
            "02:00:00:00:00:01",
            "02:00:00:00:00:02",
            "02:00:00:00:00:03",
        ]);
        cache.put_positive(&q1, fix);

        // Exact hit
        let r1 = cache.lookup(&q1);
        assert!(r1.hit);
        let r1_fix = r1.fix.expect("expected positive fix");
        assert!((48.8566 - r1_fix.latitude).abs() <= 1e-6);

        // Overlap 2/3 (Jaccard = 2/3 = 0.667 >= 0.5) -> hit
        let q2 = wifi_query(&["02:00:00:00:00:01", "02:00:00:00:00:02"]);
        let r2 = cache.lookup(&q2);
        assert!(r2.hit);
        assert!(r2.fix.is_some());

        // Overlap 1/4 (Jaccard = 0.25 < 0.5) -> miss
        let q3 = wifi_query(&["02:00:00:00:00:01", "02:00:00:00:00:99"]);
        let r3 = cache.lookup(&q3);
        assert!(!r3.hit);
    }

    #[test]
    fn cell_only_hit_and_expiry() {
        let now = Arc::new(AtomicI64::new(1_000));
        let clk = Arc::clone(&now);
        let mut cache =
            LocationCache::with_config(move || clk.load(Ordering::Relaxed), 8, 5_000, 1_000);
        let fix = BeaconDbFix::new(35.6762, 139.6503, 500.0);

        let c1 = cell_query(11111);
        cache.put_positive(&c1, fix);
        assert!(cache.lookup(&c1).hit);
        assert!(!cache.lookup(&cell_query(22222)).hit);

        // Advance past positive TTL
        now.fetch_add(5_000, Ordering::Relaxed);
        assert!(!cache.lookup(&c1).hit);
        assert_eq!(cache.size(), 0);
    }

    #[test]
    fn negative_cache_has_shorter_ttl_and_clear_empties() {
        let now = Arc::new(AtomicI64::new(1_000));
        let clk = Arc::clone(&now);
        let mut cache =
            LocationCache::with_config(move || clk.load(Ordering::Relaxed), 8, 5_000, 1_000);

        let c1 = cell_query(99999);
        cache.put_negative(&c1);
        let hit = cache.lookup(&c1);
        assert!(hit.hit);
        assert!(hit.fix.is_none());

        now.fetch_add(1_000, Ordering::Relaxed);
        assert!(!cache.lookup(&c1).hit);

        cache.put_positive(&c1, BeaconDbFix::new(1.0, 2.0, 50.0));
        assert_eq!(cache.size(), 1);
        cache.clear();
        assert_eq!(cache.size(), 0);
    }

    #[test]
    fn lru_evicts_oldest_entry_at_capacity() {
        let now = Arc::new(AtomicI64::new(1_000));
        let clk = Arc::clone(&now);
        let mut cache =
            LocationCache::with_config(move || clk.load(Ordering::Relaxed), 2, 60_000, 60_000);
        let f = BeaconDbFix::new(1.0, 2.0, 20.0);

        let c1 = cell_query(1);
        let c2 = cell_query(2);
        let c3 = cell_query(3);

        cache.put_positive(&c1, f);
        cache.put_positive(&c2, f);
        // Touch c1 so c2 becomes LRU
        assert!(cache.lookup(&c1).hit);
        cache.put_positive(&c3, f);

        assert!(cache.lookup(&c1).hit);
        assert!(!cache.lookup(&c2).hit);
        assert!(cache.lookup(&c3).hit);
    }

    #[test]
    fn jaccard_boundary_tie_breaking_replacement_and_cross_mode_isolation() {
        let now = Arc::new(AtomicI64::new(10_000));
        let clk = Arc::clone(&now);
        let mut cache = LocationCache::new(move || clk.load(Ordering::Relaxed));

        // Exact 0.5 Jaccard boundary (2/4 = 0.5) -> hit.
        let qa = wifi_query(&[
            "02:00:00:00:00:01",
            "02:00:00:00:00:02",
            "02:00:00:00:00:03",
        ]);
        let qb = wifi_query(&[
            "02:00:00:00:00:01",
            "02:00:00:00:00:02",
            "02:00:00:00:00:04",
        ]);
        let f1 = BeaconDbFix::new(10.0, 20.0, 25.0);
        let f2 = BeaconDbFix::new(30.0, 40.0, 35.0);
        cache.put_positive(&qa, f1);
        assert_eq!(cache.lookup(&qb), LookupResult::positive(f1));

        // Replacing identical fingerprint updates fix without duplicating entry.
        cache.put_positive(&qa, f2);
        assert_eq!(cache.size(), 1);
        assert_eq!(cache.lookup(&qa), LookupResult::positive(f2));

        // Wi-Fi entry does not match cell-only query and vice versa.
        let c1 = cell_query(42);
        assert_eq!(cache.lookup(&c1), LookupResult::miss());
        cache.put_positive(&c1, f1);
        let wifi_and_cell = filter(
            &[
                WifiObservation::new("02:00:00:00:00:aa", "X", -60, 100),
                WifiObservation::new("02:00:00:00:00:bb", "Y", -65, 100),
            ],
            &[CellObservation::new(
                "lte",
                310,
                410,
                100,
                42,
                Some(-85),
                true,
            )],
        );
        // Non-empty wifi query must NOT match cell-only cache entry.
        assert_eq!(cache.lookup(&wifi_and_cell), LookupResult::miss());

        // Non-queryable query is ignored.
        let unqueryable = wifi_query(&["02:00:00:00:00:01"]);
        assert_eq!(cache.lookup(&unqueryable), LookupResult::miss());
        cache.put_positive(&unqueryable, f1);
        assert_eq!(cache.size(), 2);
    }
}

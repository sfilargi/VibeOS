// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Pure-Rust core logic for VibeOSNetworkLocation (BeaconDB lookup-only network
//! location provider).
//!
//! Contains:
//! - Wi-Fi BSSID/SSID filtering, cell validation, and Ichnaea/BeaconDB request JSON
//!   serialization (`request`).
//! - Strict Ichnaea/BeaconDB `/v1/geolocate` response JSON parsing (`response`).
//! - Bounded in-memory LRU cache with Jaccard Wi-Fi overlap matching (`cache`).
//! - Client-side minimum-interval, sliding-window, and server-backoff rate limiter
//!   (`rate_limiter`).

#![forbid(unsafe_code)]

pub mod cache;
pub mod rate_limiter;
pub mod request;
pub mod response;
pub mod types;

pub use cache::{
    DEFAULT_MAX_ENTRIES, DEFAULT_NEGATIVE_TTL_MS, DEFAULT_POSITIVE_TTL_MS, LocationCache,
    LookupResult, WIFI_OVERLAP_THRESHOLD,
};
pub use rate_limiter::{
    DEFAULT_MAX_REQUESTS_PER_WINDOW, DEFAULT_MIN_INTERVAL_MS, DEFAULT_WINDOW_MS,
    INITIAL_BACKOFF_MS, MAX_BACKOFF_MS, MIN_RETRY_AFTER_MS, RateLimiter, parse_retry_after_ms,
};
pub use request::{
    MAX_CELL_TOWERS, MAX_WIFI_AGE_MS, MAX_WIFI_APS, MIN_WIFI_ONLY_APS, build_json, filter,
    has_fresh_wifi_scan, is_hidden_ssid, is_opt_out_ssid, is_scan_cooldown_elapsed,
    needs_blocking_wifi_scan, normalize_bssid, should_trigger_blocking_wifi_scan,
};
pub use response::{MAX_ACCURACY_METERS, MIN_ACCURACY_METERS, parse as parse_response};
pub use types::{
    BeaconDbFix, CellObservation, FilteredQuery, RADIO_GSM, RADIO_LTE, RADIO_NR, RADIO_WCDMA,
    WifiObservation,
};

/// Java `String.trim()` semantics: strips leading and trailing characters `<= '\u{0020}'`.
pub(crate) fn trim_java(s: &str) -> &str {
    s.trim_matches(|c: char| c <= '\u{0020}')
}

// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Value types shared across request building, response parsing, and caching.

use std::collections::BTreeSet;

/// Radio type string for GSM cells.
pub const RADIO_GSM: &str = "gsm";
/// Radio type string for WCDMA cells.
pub const RADIO_WCDMA: &str = "wcdma";
/// Radio type string for LTE cells.
pub const RADIO_LTE: &str = "lte";
/// Radio type string for 5G NR cells.
pub const RADIO_NR: &str = "nr";

/// Geolocation result returned by BeaconDB (coordinates in WGS84, accuracy in meters).
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct BeaconDbFix {
    /// WGS84 latitude in degrees (`-90.0..=90.0`).
    pub latitude: f64,
    /// WGS84 longitude in degrees (`-180.0..=180.0`).
    pub longitude: f64,
    /// Horizontal accuracy radius in meters, clamped to `[10.0, 1_000_000.0]`.
    pub accuracy_meters: f32,
}

impl BeaconDbFix {
    /// Creates a new geolocation fix.
    pub fn new(latitude: f64, longitude: f64, accuracy_meters: f32) -> Self {
        Self {
            latitude,
            longitude,
            accuracy_meters,
        }
    }
}

/// Single Wi-Fi access point observation from a platform scan.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct WifiObservation {
    /// Access point BSSID (may be unnormalized or absent on raw platform input).
    pub bssid: Option<String>,
    /// Access point SSID (used only for hidden / `_nomap` filtering; never serialized).
    pub ssid: Option<String>,
    /// Received signal strength in dBm.
    pub signal_strength_dbm: i32,
    /// Scan age in milliseconds relative to `elapsedRealtime()`.
    pub age_ms: i64,
}

impl WifiObservation {
    /// Creates a new Wi-Fi observation from non-null BSSID and SSID strings.
    pub fn new(
        bssid: impl Into<String>,
        ssid: impl Into<String>,
        signal_strength_dbm: i32,
        age_ms: i64,
    ) -> Self {
        Self {
            bssid: Some(bssid.into()),
            ssid: Some(ssid.into()),
            signal_strength_dbm,
            age_ms,
        }
    }
}

/// Single cellular tower observation (GSM, WCDMA, LTE, or 5G NR).
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct CellObservation {
    /// Radio type (`"gsm"`, `"wcdma"`, `"lte"`, or `"nr"`).
    pub radio_type: Option<String>,
    /// Mobile Country Code (`1..=999`).
    pub mcc: i32,
    /// Mobile Network Code (`0..=999`).
    pub mnc: i32,
    /// Location Area Code / Tracking Area Code.
    pub location_area_code: i32,
    /// Cell ID (CID / ECI / NCI).
    pub cell_id: i64,
    /// Optional signal strength in dBm.
    pub signal_strength_dbm: Option<i32>,
    /// Whether the device is currently registered on this cell.
    pub registered: bool,
}

impl CellObservation {
    /// Creates a new cellular tower observation.
    pub fn new(
        radio_type: impl Into<String>,
        mcc: i32,
        mnc: i32,
        location_area_code: i32,
        cell_id: i64,
        signal_strength_dbm: Option<i32>,
        registered: bool,
    ) -> Self {
        Self {
            radio_type: Some(radio_type.into()),
            mcc,
            mnc,
            location_area_code,
            cell_id,
            signal_strength_dbm,
            registered,
        }
    }

    /// Canonical identifier for deduplication and cell-only cache matching.
    pub fn key(&self) -> String {
        let radio = self.radio_type.as_deref().unwrap_or("null");
        format!(
            "{}:{}:{}:{}:{}",
            radio, self.mcc, self.mnc, self.location_area_code, self.cell_id
        )
    }
}

/// Filtered, deduplicated, capped observation set ready for caching and serialization.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct FilteredQuery {
    /// Normalized, deduplicated, strongest-first Wi-Fi observations (capped at `MAX_WIFI_APS`).
    pub wifi_aps: Vec<WifiObservation>,
    /// Validated, deduplicated, registered-then-strongest-first cell observations
    /// (capped at `MAX_CELL_TOWERS`).
    pub cells: Vec<CellObservation>,
}

impl FilteredQuery {
    /// Returns true if the query has enough observations to send to BeaconDB
    /// (at least `MIN_WIFI_ONLY_APS` Wi-Fi APs or at least 1 cell tower).
    pub fn is_queryable(&self) -> bool {
        self.wifi_aps.len() >= crate::request::MIN_WIFI_ONLY_APS || !self.cells.is_empty()
    }

    /// Returns the set of normalized Wi-Fi BSSIDs in this query.
    pub fn bssid_set(&self) -> BTreeSet<String> {
        self.wifi_aps
            .iter()
            .filter_map(|ap| ap.bssid.clone())
            .collect()
    }

    /// Returns the ordered list of canonical cell keys in this query.
    pub fn cell_keys(&self) -> Vec<String> {
        self.cells.iter().map(CellObservation::key).collect()
    }

    /// Returns the primary (first) cell's canonical key, if any.
    pub fn primary_cell_key(&self) -> Option<String> {
        self.cells.first().map(CellObservation::key)
    }
}

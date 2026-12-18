// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Filters Wi-Fi and cell observations and builds a minimal Ichnaea/BeaconDB
//! `/v1/geolocate` JSON request body.
//!
//! Privacy and Android Wi-Fi geolocation rules enforced here:
//! - Skip hidden Wi-Fi networks (null, empty, whitespace-only, or NUL-only SSID).
//! - Skip any SSID ending in `_nomap` (case-insensitive).
//! - Skip malformed, all-zero, broadcast, and multicast BSSIDs.
//! - Skip stale Wi-Fi scans older than [`MAX_WIFI_AGE_MS`].
//! - Never include SSIDs or device identifiers in the payload; send only BSSID + signal
//!   strength and minimal cell IDs, with `"considerIp":false`.
//! - Require at least 2 usable Wi-Fi APs or at least 1 usable cell tower before querying.

use std::collections::HashMap;

use serde::ser::{Serialize, SerializeStruct, Serializer};

use crate::trim_java;
use crate::types::{
    CellObservation, FilteredQuery, RADIO_GSM, RADIO_LTE, RADIO_NR, RADIO_WCDMA, WifiObservation,
};

/// Maximum Wi-Fi scan age accepted for geolocation queries (2 minutes).
pub const MAX_WIFI_AGE_MS: i64 = 2 * 60 * 1000;
/// Maximum number of Wi-Fi APs included in a request.
pub const MAX_WIFI_APS: usize = 20;
/// Maximum number of cell towers included in a request.
pub const MAX_CELL_TOWERS: usize = 10;
/// Minimum number of usable Wi-Fi APs required when no cell towers are present.
pub const MIN_WIFI_ONLY_APS: usize = 2;

const MIN_WIFI_DBM: i32 = -120;
const MAX_WIFI_DBM: i32 = 0;
const MIN_CELL_DBM: i32 = -150;
const MAX_CELL_DBM: i32 = 0;

/// Returns true if the SSID is hidden (null, empty, whitespace-only, or NUL-only).
pub fn is_hidden_ssid(raw_ssid: Option<&str>) -> bool {
    let Some(raw) = raw_ssid else {
        return true;
    };
    let s = strip_outer_quotes(raw);
    if s.is_empty() {
        return true;
    }
    !s.chars().any(|c| c != '\0' && !is_java_whitespace(c))
}

/// Returns true if the SSID opts out of geolocation (`_nomap` suffix, case-insensitive).
pub fn is_opt_out_ssid(raw_ssid: Option<&str>) -> bool {
    let Some(raw) = raw_ssid else {
        return false;
    };
    let s = strip_outer_quotes(raw);
    s.to_lowercase().ends_with("_nomap")
}

/// Validates and normalizes a BSSID to lowercase `aa:bb:cc:dd:ee:ff`.
/// Returns `None` for invalid syntax, all-zero, broadcast, or multicast MACs.
pub fn normalize_bssid(bssid: Option<&str>) -> Option<String> {
    let raw = bssid?;
    let trimmed = trim_java(raw);
    if !trimmed.is_ascii() || trimmed.len() != 17 {
        return None;
    }
    let s = trimmed.to_ascii_lowercase();
    let bytes = s.as_bytes();
    let mut octets = [0u8; 6];
    for (i, octet) in octets.iter_mut().enumerate() {
        let pos = i * 3;
        if i > 0 && bytes[pos - 1] != b':' {
            return None;
        }
        let hi = hex_val(bytes[pos])?;
        let lo = hex_val(bytes[pos + 1])?;
        *octet = (hi << 4) | lo;
    }
    // Reject all-zero (00:00:00:00:00:00) and broadcast (ff:ff:ff:ff:ff:ff).
    if octets.iter().all(|&b| b == 0) || octets.iter().all(|&b| b == 0xff) {
        return None;
    }
    // Reject multicast MACs (LSB of first octet = 1).
    if (octets[0] & 0x01) != 0 {
        return None;
    }
    Some(s)
}

/// Returns true when fewer than [`MIN_WIFI_ONLY_APS`] usable Wi-Fi APs (valid BSSID,
/// non-hidden, non-`_nomap`, and within [`MAX_WIFI_AGE_MS`]) are present, so the caller
/// should trigger and wait for a fresh Wi-Fi scan before querying BeaconDB.
pub fn needs_blocking_wifi_scan(raw_wifi: &[WifiObservation]) -> bool {
    filter(raw_wifi, &[]).wifi_aps.len() < MIN_WIFI_ONLY_APS
}

/// Returns true when at least one raw Wi-Fi observation is newer than or equal to
/// `max_fresh_age_ms`.
pub fn has_fresh_wifi_scan(raw_wifi: &[WifiObservation], max_fresh_age_ms: i64) -> bool {
    raw_wifi
        .iter()
        .any(|ap| ap.age_ms >= 0 && ap.age_ms <= max_fresh_age_ms)
}

/// Returns true when enough elapsed time has passed since the last scan attempt (or no scan
/// has been attempted yet, indicated by [`i64::MIN`]).
pub fn is_scan_cooldown_elapsed(
    now_elapsed_ms: i64,
    last_attempt_elapsed_ms: i64,
    cooldown_ms: i64,
) -> bool {
    if last_attempt_elapsed_ms == i64::MIN {
        return true;
    }
    now_elapsed_ms.wrapping_sub(last_attempt_elapsed_ms) >= cooldown_ms
}

/// Returns true when the collector should issue a blocking Wi-Fi scan: fewer than
/// [`MIN_WIFI_ONLY_APS`] usable APs are present, no fresh scan result is already cached,
/// and the scan-attempt cooldown has elapsed (preventing 15 s scan loops when 0-1 APs are in
/// range).
pub fn should_trigger_blocking_wifi_scan(
    raw_wifi: &[WifiObservation],
    now_elapsed_ms: i64,
    last_attempt_elapsed_ms: i64,
    fresh_scan_age_ms: i64,
) -> bool {
    needs_blocking_wifi_scan(raw_wifi)
        && !has_fresh_wifi_scan(raw_wifi, fresh_scan_age_ms)
        && is_scan_cooldown_elapsed(now_elapsed_ms, last_attempt_elapsed_ms, fresh_scan_age_ms)
}

/// Filters, deduplicates, sorts, and caps Wi-Fi and cell observations.
pub fn filter(raw_wifi: &[WifiObservation], raw_cells: &[CellObservation]) -> FilteredQuery {
    let mut best_wifi: HashMap<String, WifiObservation> = HashMap::new();
    for ap in raw_wifi {
        if ap.age_ms < 0 || ap.age_ms > MAX_WIFI_AGE_MS {
            continue;
        }
        if is_hidden_ssid(ap.ssid.as_deref()) || is_opt_out_ssid(ap.ssid.as_deref()) {
            continue;
        }
        let Some(mac) = normalize_bssid(ap.bssid.as_deref()) else {
            continue;
        };
        let normalized = WifiObservation {
            bssid: Some(mac.clone()),
            ssid: Some(String::new()),
            signal_strength_dbm: ap.signal_strength_dbm,
            age_ms: ap.age_ms,
        };
        match best_wifi.get(&mac) {
            Some(prev) if normalized.signal_strength_dbm <= prev.signal_strength_dbm => {}
            _ => {
                best_wifi.insert(mac, normalized);
            }
        }
    }
    let mut wifi_list: Vec<WifiObservation> = best_wifi.into_values().collect();
    wifi_list.sort_by(|a, b| {
        b.signal_strength_dbm
            .cmp(&a.signal_strength_dbm)
            .then_with(|| a.bssid.cmp(&b.bssid))
    });
    wifi_list.truncate(MAX_WIFI_APS);

    let mut best_cells: HashMap<String, CellObservation> = HashMap::new();
    for c in raw_cells {
        let Some(radio) = valid_cell_radio(c) else {
            continue;
        };
        let dbm = c
            .signal_strength_dbm
            .filter(|&v| (MIN_CELL_DBM..=MAX_CELL_DBM).contains(&v));
        let clean = CellObservation {
            radio_type: Some(radio),
            mcc: c.mcc,
            mnc: c.mnc,
            location_area_code: c.location_area_code,
            cell_id: c.cell_id,
            signal_strength_dbm: dbm,
            registered: c.registered,
        };
        let k = clean.key();
        match best_cells.get(&k) {
            Some(prev) if !prefer_cell(&clean, prev) => {}
            _ => {
                best_cells.insert(k, clean);
            }
        }
    }
    let mut cell_list: Vec<CellObservation> = best_cells.into_values().collect();
    cell_list.sort_by(|a, b| {
        b.registered
            .cmp(&a.registered)
            .then_with(|| {
                let sa = a.signal_strength_dbm.unwrap_or(i32::MIN);
                let sb = b.signal_strength_dbm.unwrap_or(i32::MIN);
                sb.cmp(&sa)
            })
            .then_with(|| a.key().cmp(&b.key()))
    });
    cell_list.truncate(MAX_CELL_TOWERS);

    FilteredQuery {
        wifi_aps: wifi_list,
        cells: cell_list,
    }
}

/// Serializes a filtered query to minimal Ichnaea/BeaconDB JSON.
/// Returns `None` if [`FilteredQuery::is_queryable`] is false.
pub fn build_json(query: &FilteredQuery) -> Option<String> {
    if !query.is_queryable() {
        return None;
    }
    let wifi_entries: Vec<WifiAccessPointJson<'_>> = query
        .wifi_aps
        .iter()
        .map(|ap| WifiAccessPointJson {
            mac_address: ap.bssid.as_deref().unwrap_or(""),
            signal_strength: if (MIN_WIFI_DBM..=MAX_WIFI_DBM).contains(&ap.signal_strength_dbm) {
                Some(ap.signal_strength_dbm)
            } else {
                None
            },
        })
        .collect();
    let cell_entries: Vec<CellTowerJson<'_>> = query
        .cells
        .iter()
        .map(|c| CellTowerJson {
            radio_type: c.radio_type.as_deref().unwrap_or(""),
            mobile_country_code: c.mcc,
            mobile_network_code: c.mnc,
            location_area_code: c.location_area_code,
            cell_id: c.cell_id,
            signal_strength: c.signal_strength_dbm,
        })
        .collect();

    let payload = GeolocateRequestJson {
        consider_ip: false,
        wifi_access_points: &wifi_entries,
        cell_towers: &cell_entries,
    };
    serde_json::to_string(&payload).ok()
}

struct GeolocateRequestJson<'a> {
    consider_ip: bool,
    wifi_access_points: &'a [WifiAccessPointJson<'a>],
    cell_towers: &'a [CellTowerJson<'a>],
}

impl Serialize for GeolocateRequestJson<'_> {
    fn serialize<S: Serializer>(&self, serializer: S) -> Result<S::Ok, S::Error> {
        let len = 1
            + usize::from(!self.wifi_access_points.is_empty())
            + usize::from(!self.cell_towers.is_empty());
        let mut s = serializer.serialize_struct("GeolocateRequest", len)?;
        s.serialize_field("considerIp", &self.consider_ip)?;
        if !self.wifi_access_points.is_empty() {
            s.serialize_field("wifiAccessPoints", self.wifi_access_points)?;
        }
        if !self.cell_towers.is_empty() {
            s.serialize_field("cellTowers", self.cell_towers)?;
        }
        s.end()
    }
}

struct WifiAccessPointJson<'a> {
    mac_address: &'a str,
    signal_strength: Option<i32>,
}

impl Serialize for WifiAccessPointJson<'_> {
    fn serialize<S: Serializer>(&self, serializer: S) -> Result<S::Ok, S::Error> {
        let len = 1 + usize::from(self.signal_strength.is_some());
        let mut s = serializer.serialize_struct("WifiAccessPoint", len)?;
        s.serialize_field("macAddress", self.mac_address)?;
        if let Some(sig) = self.signal_strength {
            s.serialize_field("signalStrength", &sig)?;
        }
        s.end()
    }
}

struct CellTowerJson<'a> {
    radio_type: &'a str,
    mobile_country_code: i32,
    mobile_network_code: i32,
    location_area_code: i32,
    cell_id: i64,
    signal_strength: Option<i32>,
}

impl Serialize for CellTowerJson<'_> {
    fn serialize<S: Serializer>(&self, serializer: S) -> Result<S::Ok, S::Error> {
        let len = 5 + usize::from(self.signal_strength.is_some());
        let mut s = serializer.serialize_struct("CellTower", len)?;
        s.serialize_field("radioType", self.radio_type)?;
        s.serialize_field("mobileCountryCode", &self.mobile_country_code)?;
        s.serialize_field("mobileNetworkCode", &self.mobile_network_code)?;
        s.serialize_field("locationAreaCode", &self.location_area_code)?;
        s.serialize_field("cellId", &self.cell_id)?;
        if let Some(sig) = self.signal_strength {
            s.serialize_field("signalStrength", &sig)?;
        }
        s.end()
    }
}

fn valid_cell_radio(c: &CellObservation) -> Option<String> {
    let raw_radio = c.radio_type.as_deref()?;
    let r = raw_radio.to_lowercase();
    if r != RADIO_GSM && r != RADIO_WCDMA && r != RADIO_LTE && r != RADIO_NR {
        return None;
    }
    if !(1..=999).contains(&c.mcc) {
        return None;
    }
    if !(0..=999).contains(&c.mnc) {
        return None;
    }
    if c.location_area_code < 0 || c.location_area_code == i32::MAX {
        return None;
    }
    if c.cell_id < 0 || c.cell_id == i64::MAX {
        return None;
    }
    if r != RADIO_NR && c.cell_id == i64::from(i32::MAX) {
        return None;
    }
    Some(r)
}

fn prefer_cell(candidate: &CellObservation, current: &CellObservation) -> bool {
    if candidate.registered != current.registered {
        return candidate.registered;
    }
    let sc = candidate.signal_strength_dbm.unwrap_or(i32::MIN);
    let su = current.signal_strength_dbm.unwrap_or(i32::MIN);
    sc > su
}

fn strip_outer_quotes(s: &str) -> &str {
    if s.len() >= 2 && s.starts_with('"') && s.ends_with('"') {
        &s[1..s.len() - 1]
    } else {
        s
    }
}

fn hex_val(b: u8) -> Option<u8> {
    match b {
        b'0'..=b'9' => Some(b - b'0'),
        b'a'..=b'f' => Some(10 + (b - b'a')),
        _ => None,
    }
}

/// Exact equivalent of `java.lang.Character.isWhitespace(char)`.
fn is_java_whitespace(c: char) -> bool {
    matches!(
        c,
        '\t' | '\n'
            | '\u{000B}'
            | '\u{000C}'
            | '\r'
            | '\u{001C}'..='\u{001F}'
            | ' '
            | '\u{1680}'
            | '\u{2000}'..='\u{2006}'
            | '\u{2008}'..='\u{200A}'
            | '\u{2028}'
            | '\u{2029}'
            | '\u{205F}'
            | '\u{3000}'
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn hidden_ssids_are_skipped() {
        assert!(is_hidden_ssid(None));
        assert!(is_hidden_ssid(Some("")));
        assert!(is_hidden_ssid(Some("\"\"")));
        assert!(is_hidden_ssid(Some("   ")));
        assert!(is_hidden_ssid(Some("\0\0\0")));
        assert!(!is_hidden_ssid(Some("HomeWifi")));
        assert!(!is_hidden_ssid(Some("\"Cafe\"")));
    }

    #[test]
    fn nomap_ssids_are_skipped_case_insensitively() {
        assert!(is_opt_out_ssid(Some("MyNetwork_nomap")));
        assert!(is_opt_out_ssid(Some("MyNetwork_NOMAP")));
        assert!(is_opt_out_ssid(Some("\"MyNetwork_NoMap\"")));
        assert!(is_opt_out_ssid(Some("_nomap")));
        assert!(!is_opt_out_ssid(Some("nomap_prefix")));
        assert!(!is_opt_out_ssid(Some("MyNetwork")));
    }

    #[test]
    fn bssid_validation_and_normalization() {
        assert_eq!(
            normalize_bssid(Some("AA:BB:CC:DD:EE:FF")).as_deref(),
            Some("aa:bb:cc:dd:ee:ff")
        );
        assert_eq!(
            normalize_bssid(Some(" 02:11:22:33:44:55 ")).as_deref(),
            Some("02:11:22:33:44:55")
        );
        // All-zero, broadcast, multicast (LSB of first octet = 1), malformed
        assert_eq!(normalize_bssid(Some("00:00:00:00:00:00")), None);
        assert_eq!(normalize_bssid(Some("ff:ff:ff:ff:ff:ff")), None);
        assert_eq!(normalize_bssid(Some("01:23:45:67:89:ab")), None);
        assert_eq!(normalize_bssid(Some("33:33:00:00:00:01")), None);
        assert_eq!(normalize_bssid(Some("aa-bb-cc-dd-ee-ff")), None);
        assert_eq!(normalize_bssid(Some("aa:bb:cc:dd:ee")), None);
        assert_eq!(normalize_bssid(Some("zz:bb:cc:dd:ee:ff")), None);
        assert_eq!(normalize_bssid(None), None);
    }

    #[test]
    fn filter_wifi_skips_hidden_nomap_invalid_stale_and_deduplicates() {
        let wifi = vec![
            WifiObservation::new("AA:BB:CC:DD:EE:01", "Office", -70, 5_000),
            WifiObservation::new("aa:bb:cc:dd:ee:01", "Office", -55, 1_000), // duplicate stronger
            WifiObservation::new("AA:BB:CC:DD:EE:02", "Neighbor", -62, 10_000),
            WifiObservation::new("AA:BB:CC:DD:EE:03", "", -40, 1_000), // hidden
            WifiObservation {
                bssid: Some("AA:BB:CC:DD:EE:04".to_string()),
                ssid: None,
                signal_strength_dbm: -40,
                age_ms: 1_000,
            }, // hidden
            WifiObservation::new("AA:BB:CC:DD:EE:05", "Private_nomap", -35, 1_000), // _nomap
            WifiObservation::new("AA:BB:CC:DD:EE:06", "Private_NOMAP", -35, 1_000), // _NOMAP
            WifiObservation::new("01:00:5e:00:00:01", "Multicast", -40, 1_000), // multicast
            WifiObservation::new("00:00:00:00:00:00", "Zero", -40, 1_000), // zero
            WifiObservation::new("AA:BB:CC:DD:EE:07", "Stale", -40, 180_000), // > 2 min stale
        ];

        let q = filter(&wifi, &[]);
        assert!(q.is_queryable());
        assert_eq!(q.wifi_aps.len(), 2);
        assert_eq!(q.wifi_aps[0].bssid.as_deref(), Some("aa:bb:cc:dd:ee:01"));
        assert_eq!(q.wifi_aps[0].signal_strength_dbm, -55);
        assert_eq!(q.wifi_aps[1].bssid.as_deref(), Some("aa:bb:cc:dd:ee:02"));
        assert_eq!(q.wifi_aps[1].signal_strength_dbm, -62);
    }

    #[test]
    fn single_wifi_ap_without_cell_is_not_queryable() {
        let wifi = vec![WifiObservation::new(
            "AA:BB:CC:DD:EE:01",
            "OnlyOne",
            -60,
            1_000,
        )];
        let q = filter(&wifi, &[]);
        assert!(!q.is_queryable());
        assert_eq!(build_json(&q), None);
    }

    #[test]
    fn caps_wifi_at_max_and_keeps_strongest() {
        let mut wifi = Vec::new();
        for i in 0..30 {
            let mac = format!("02:00:00:00:00:{i:02x}");
            wifi.push(WifiObservation::new(mac, format!("AP{i}"), -90 + i, 1_000));
        }
        let q = filter(&wifi, &[]);
        assert_eq!(q.wifi_aps.len(), MAX_WIFI_APS);
        assert_eq!(q.wifi_aps[0].signal_strength_dbm, -61);
        assert_eq!(q.wifi_aps[q.wifi_aps.len() - 1].signal_strength_dbm, -80);
    }

    #[test]
    fn builds_minimal_json_with_wifi_and_cells_including_nr_long_cell_id() {
        let wifi = vec![
            WifiObservation::new("AA:BB:CC:DD:EE:01", "SecretSsidName", -65, 2_000),
            WifiObservation::new("AA:BB:CC:DD:EE:02", "AnotherSsid", -72, 2_000),
        ];
        let cells = vec![
            CellObservation::new("lte", 310, 410, 12345, 67890123, Some(-88), true),
            CellObservation::new("nr", 310, 410, 54321, 34359738367, None, false),
            // Invalid cells that must be skipped:
            CellObservation::new("cdma", 310, 410, 1, 2, Some(-80), false),
            CellObservation::new("lte", 0, 410, 1, 2, Some(-80), false),
            CellObservation::new("lte", 310, 410, i32::MAX, 2, Some(-80), false),
            CellObservation::new("nr", 310, 410, 1, i64::MAX, Some(-80), false),
        ];

        let q = filter(&wifi, &cells);
        let json = build_json(&q).expect("expected queryable JSON");

        // Must never leak SSIDs and must explicitly disable IP fallback.
        assert!(!json.contains("SecretSsidName"));
        assert!(!json.contains("AnotherSsid"));
        assert!(json.starts_with("{\"considerIp\":false,"));

        let expected = concat!(
            "{\"considerIp\":false,",
            "\"wifiAccessPoints\":[",
            "{\"macAddress\":\"aa:bb:cc:dd:ee:01\",\"signalStrength\":-65},",
            "{\"macAddress\":\"aa:bb:cc:dd:ee:02\",\"signalStrength\":-72}],",
            "\"cellTowers\":[",
            "{\"radioType\":\"lte\",\"mobileCountryCode\":310,\"mobileNetworkCode\":410,",
            "\"locationAreaCode\":12345,\"cellId\":67890123,\"signalStrength\":-88},",
            "{\"radioType\":\"nr\",\"mobileCountryCode\":310,\"mobileNetworkCode\":410,",
            "\"locationAreaCode\":54321,\"cellId\":34359738367}]}"
        );
        assert_eq!(json, expected);
    }

    #[test]
    fn cell_only_query_is_valid_and_omits_wifi_array() {
        let cells = vec![CellObservation::new(
            "gsm",
            262,
            1,
            100,
            200,
            Some(-75),
            true,
        )];
        let q = filter(&[], &cells);
        assert!(q.is_queryable());
        let json = build_json(&q);
        assert_eq!(
            json.as_deref(),
            Some(concat!(
                "{\"considerIp\":false,\"cellTowers\":[{\"radioType\":\"gsm\",",
                "\"mobileCountryCode\":262,\"mobileNetworkCode\":1,",
                "\"locationAreaCode\":100,\"cellId\":200,\"signalStrength\":-75}]}"
            ))
        );
    }

    #[test]
    fn needs_blocking_wifi_scan_when_all_scans_are_stale_or_insufficient() {
        // Empty or all-stale lists require a blocking refresh.
        assert!(needs_blocking_wifi_scan(&[]));
        let stale = vec![
            WifiObservation::new("AA:BB:CC:DD:EE:01", "Office", -60, 121_000),
            WifiObservation::new("AA:BB:CC:DD:EE:02", "Cafe", -65, 300_000),
        ];
        assert!(needs_blocking_wifi_scan(&stale));

        // Only 1 usable AP (others hidden / _nomap) still requires a blocking refresh.
        let insufficient = vec![
            WifiObservation::new("AA:BB:CC:DD:EE:01", "Office", -60, 10_000),
            WifiObservation::new("AA:BB:CC:DD:EE:02", "", -50, 5_000),
            WifiObservation::new("AA:BB:CC:DD:EE:03", "Home_nomap", -50, 5_000),
        ];
        assert!(needs_blocking_wifi_scan(&insufficient));

        // 2 usable APs within MAX_WIFI_AGE_MS do not need a blocking wait.
        let usable = vec![
            WifiObservation::new("AA:BB:CC:DD:EE:01", "Office", -60, 90_000),
            WifiObservation::new("AA:BB:CC:DD:EE:02", "Cafe", -65, 119_000),
        ];
        assert!(!needs_blocking_wifi_scan(&usable));
    }

    #[test]
    fn blocking_wifi_scan_respects_freshness_and_cooldown_in_zero_or_one_ap_environments() {
        let cooldown_ms = 30_000;

        // Outdoors (0 APs): first lookup triggers a blocking scan; 15 s later is throttled;
        // at 30 s cooldown elapses and allows the next scan.
        assert!(should_trigger_blocking_wifi_scan(
            &[],
            100_000,
            i64::MIN,
            cooldown_ms
        ));
        assert!(!should_trigger_blocking_wifi_scan(
            &[],
            115_000,
            100_000,
            cooldown_ms
        ));
        assert!(!should_trigger_blocking_wifi_scan(
            &[],
            129_999,
            100_000,
            cooldown_ms
        ));
        assert!(should_trigger_blocking_wifi_scan(
            &[],
            130_000,
            100_000,
            cooldown_ms
        ));

        // Single-router home (1 fresh AP, age <= 30 s): must NOT re-scan even if cooldown elapsed.
        let single_fresh = vec![WifiObservation::new(
            "AA:BB:CC:DD:EE:01",
            "Home",
            -55,
            15_000,
        )];
        assert!(!should_trigger_blocking_wifi_scan(
            &single_fresh,
            200_000,
            i64::MIN,
            cooldown_ms
        ));

        // Single-router home once scan ages past 30 s and cooldown elapsed: allowed to re-scan.
        let single_aged = vec![WifiObservation::new(
            "AA:BB:CC:DD:EE:01",
            "Home",
            -55,
            35_000,
        )];
        assert!(should_trigger_blocking_wifi_scan(
            &single_aged,
            200_000,
            160_000,
            cooldown_ms
        ));
        assert!(!should_trigger_blocking_wifi_scan(
            &single_aged,
            180_000,
            160_000,
            cooldown_ms
        ));

        // Stationary stale-scan loop (> 2 min): breaks immediately once cooldown has elapsed.
        let stale = vec![
            WifiObservation::new("AA:BB:CC:DD:EE:01", "Office", -60, 125_000),
            WifiObservation::new("AA:BB:CC:DD:EE:02", "Cafe", -65, 130_000),
        ];
        assert!(should_trigger_blocking_wifi_scan(
            &stale,
            300_000,
            160_000,
            cooldown_ms
        ));
    }

    #[test]
    fn ssid_java_whitespace_and_signal_bounds_edge_cases() {
        // Java Character.isWhitespace treats U+001F as whitespace, U+00A0 (NBSP) as non-whitespace.
        assert!(is_hidden_ssid(Some("\u{001F}\t\n")));
        assert!(!is_hidden_ssid(Some("\u{00A0}")));
        assert!(is_hidden_ssid(Some("\"  \0 \"")));
        assert!(!is_hidden_ssid(Some("\""))); // single quote is len 1, not stripped
        assert!(!is_opt_out_ssid(None));

        // Wi-Fi signal strength outside [-120, 0] is kept in FilteredQuery but omitted from JSON.
        let wifi = vec![
            WifiObservation::new("02:00:00:00:00:01", "A", 5, 0),
            WifiObservation::new("02:00:00:00:00:02", "B", -121, MAX_WIFI_AGE_MS),
            WifiObservation::new("02:00:00:00:00:03", "C", -120, 1),
            WifiObservation::new("02:00:00:00:00:04", "D", 0, 1),
            WifiObservation::new("02:00:00:00:00:05", "NegAge", -50, -1),
        ];
        let q = filter(&wifi, &[]);
        assert_eq!(q.wifi_aps.len(), 4);
        assert_eq!(q.wifi_aps[0].bssid.as_deref(), Some("02:00:00:00:00:01"));
        assert_eq!(q.wifi_aps[1].bssid.as_deref(), Some("02:00:00:00:00:04"));
        assert_eq!(q.wifi_aps[2].bssid.as_deref(), Some("02:00:00:00:00:03"));
        assert_eq!(q.wifi_aps[3].bssid.as_deref(), Some("02:00:00:00:00:02"));
        let json = build_json(&q).expect("queryable");
        assert_eq!(
            json,
            concat!(
                "{\"considerIp\":false,\"wifiAccessPoints\":[",
                "{\"macAddress\":\"02:00:00:00:00:01\"},",
                "{\"macAddress\":\"02:00:00:00:00:04\",\"signalStrength\":0},",
                "{\"macAddress\":\"02:00:00:00:00:03\",\"signalStrength\":-120},",
                "{\"macAddress\":\"02:00:00:00:00:02\"}]}"
            )
        );
    }

    #[test]
    fn cell_dedup_sorting_capping_and_validation_edge_cases() {
        let mut cells = vec![
            // Duplicate cell: registered beats unregistered even with weaker signal.
            CellObservation::new("LTE", 310, 0, 0, 100, Some(-70), false),
            CellObservation::new("lte", 310, 0, 0, 100, Some(-95), true),
            // Out-of-range cell signal (-151 and +1) becomes None; boundary -150 and 0 kept.
            CellObservation::new("wcdma", 999, 999, 1, 1, Some(-151), false),
            CellObservation::new("gsm", 1, 0, 1, 2, Some(1), false),
            CellObservation::new("nr", 310, 410, 1, i64::from(i32::MAX), Some(-150), false),
            // Non-NR with cellId == i32::MAX must be rejected.
            CellObservation::new("lte", 310, 410, 1, i64::from(i32::MAX), Some(-80), true),
            // Negative lac / cellId / mnc / mcc > 999 / mnc > 999 rejected.
            CellObservation::new("lte", 1000, 1, 1, 1, Some(-80), false),
            CellObservation::new("lte", 310, -1, 1, 1, Some(-80), false),
            CellObservation::new("lte", 310, 1000, 1, 1, Some(-80), false),
            CellObservation::new("lte", 310, 1, -1, 1, Some(-80), false),
            CellObservation::new("lte", 310, 1, 1, -1, Some(-80), false),
        ];
        // Add extra valid cells to verify MAX_CELL_TOWERS cap.
        for i in 0..12 {
            cells.push(CellObservation::new(
                "lte",
                262,
                1,
                10,
                500 + i,
                Some(-60 - i as i32),
                false,
            ));
        }

        let q = filter(&[], &cells);
        assert_eq!(q.cells.len(), MAX_CELL_TOWERS);
        // First cell must be the registered duplicate.
        assert!(q.cells[0].registered);
        assert_eq!(q.cells[0].radio_type.as_deref(), Some("lte"));
        assert_eq!(q.cells[0].signal_strength_dbm, Some(-95));
        // Second must be strongest unregistered (-60 dBm).
        assert!(!q.cells[1].registered);
        assert_eq!(q.cells[1].signal_strength_dbm, Some(-60));
    }

    #[test]
    fn bssid_java_trim_strips_control_chars_and_tiebreaks_lexicographically() {
        assert_eq!(
            normalize_bssid(Some("\t\u{0001}AA:BB:CC:DD:EE:FF\r\n")),
            Some("aa:bb:cc:dd:ee:ff".to_string())
        );
        let wifi = vec![
            WifiObservation::new("02:00:00:00:00:02", "B", -60, 100),
            WifiObservation::new("02:00:00:00:00:01", "A", -60, 100),
        ];
        let q = filter(&wifi, &[]);
        assert_eq!(q.wifi_aps[0].bssid.as_deref(), Some("02:00:00:00:00:01"));
        assert_eq!(q.wifi_aps[1].bssid.as_deref(), Some("02:00:00:00:00:02"));
    }
}

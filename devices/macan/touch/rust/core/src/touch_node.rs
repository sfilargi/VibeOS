// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Pure encodings and timer logic for stock OxygenOS touch modes (W4.10–W4.15).
//!
//! Ported 1:1 from `TouchNodeLogic.java`. Every constant and encoding is verified against
//! `CPH2771_17.0.1.200EX01` (`review/touchmodes-spec-2026-12-14.md`).

/// Stock auto-off timeout for waterproof pouch, rain touch and underwater modes (12 h).
pub const AUTO_OFF_DURATION_MS: i64 = 43_200_000;

/// Sentinel indicating no auto-off deadline is stored.
pub const NO_DEADLINE: i64 = -1;

/// `BatteryManager.BATTERY_PLUGGED_AC` bit value.
pub const PLUGGED_AC: i32 = 1;

/// `BatteryManager.BATTERY_PLUGGED_USB` bit value.
pub const PLUGGED_USB: i32 = 2;

/// `BatteryManager.BATTERY_PLUGGED_WIRELESS` bit value.
pub const PLUGGED_WIRELESS: i32 = 4;

/// Stock `WindowStateExtImpl.setEdgeTouchNode(true)` payload for node 8.
pub const IME_EDGE_SHOWING_CMD: &str = "mod para_V2 set_ime_showing:1";

/// Stock `WindowStateExtImpl.setEdgeTouchNode(false)` payload for node 8.
pub const IME_EDGE_HIDDEN_CMD: &str = "mod para_V2 set_ime_showing:0";

/// Stock `EffectTouchService` / `vnd_touch_scene_config_main.xml` scene key for node 188.
pub const IME_EFFECT_SCENE_PKG: &str = "oplus.inputting_method";

/// Returns the stock node 8 command for soft keyboard (IME) visibility.
pub fn edge_ime_showing_command(visible: bool) -> &'static str {
    if visible {
        IME_EDGE_SHOWING_CMD
    } else {
        IME_EDGE_HIDDEN_CMD
    }
}

/// Stock `OplusEdgeTouchManagerService.updateRotation(int)` -> node 5 (`oplus_tp_direction`):
/// `ROTATION_0 (0) -> "0"`, `ROTATION_90 (1) -> "1"`, `ROTATION_180 (2) -> "0"`,
/// `ROTATION_270 (3) -> "2"`. Returns `None` for unknown rotation values.
pub fn panel_direction_for_rotation(rotation: i32) -> Option<&'static str> {
    match rotation {
        0 | 2 => Some("0"),
        1 => Some("1"),
        3 => Some("2"),
        _ => None,
    }
}

/// Stock `SmartTouchPreferenceController` / `SmartTouchUtils`:
/// `Settings.Global "smart_touch_value"` is a 2-char binary string `"BM"`:
/// char 0 = waterproof pouch (bag), char 1 = screen protector (membrane).
pub fn smart_touch_encode(bag: bool, membrane: bool) -> &'static str {
    match (bag, membrane) {
        (false, false) => "00",
        (false, true) => "01",
        (true, false) => "10",
        (true, true) => "11",
    }
}

/// Returns `true` when `raw` is a valid 2-bit smart-touch string (`"00"`..`"11"`).
pub fn is_valid_smart_touch_bits(raw: Option<&str>) -> bool {
    matches!(raw.map(str::as_bytes), Some([b'0' | b'1', b'0' | b'1']))
}

/// Returns `true` when `raw` is valid and bit 0 (waterproof pouch / bag) is `'1'`.
pub fn smart_touch_bag_enabled(raw: Option<&str>) -> bool {
    matches!(raw.map(str::as_bytes), Some([b'1', b'0' | b'1']))
}

/// Returns `true` when `raw` is valid and bit 1 (screen protector / membrane) is `'1'`.
pub fn smart_touch_membrane_enabled(raw: Option<&str>) -> bool {
    matches!(raw.map(str::as_bytes), Some([b'0' | b'1', b'1']))
}

/// Clears bit 0 (waterproof pouch), preserving bit 1 (screen protector).
pub fn smart_touch_clear_bag(raw: Option<&str>) -> &'static str {
    smart_touch_encode(false, smart_touch_membrane_enabled(raw))
}

/// Encodes `"00"`..`"11"` into the decimal string written to node 179 (`diaphragm_touch`):
/// `"0"`, `"1"`, `"2"`, or `"3"`. Invalid or `None` input maps to `"0"`.
pub fn smart_touch_node_value(raw: Option<&str>) -> &'static str {
    match raw {
        Some("00") => "0",
        Some("01") => "1",
        Some("10") => "2",
        Some("11") => "3",
        _ => "0",
    }
}

/// Stock `OplusEdgeTouchManagerService.touchNodeRequest(Intent)` -> nodes 10 (`charge_detect`)
/// and 11 (`wireless_charge_detect`). Returns `[wired, wireless]` as `0` or `1`.
pub fn charger_nodes_for_plugged(plugged: i32) -> [i32; 2] {
    if (plugged & (PLUGGED_AC | PLUGGED_USB)) != 0 {
        return [1, 0];
    }
    if (plugged & PLUGGED_WIRELESS) != 0 {
        return [0, 1];
    }
    [0, 0]
}

/// Stock `OplusGestureEngineService.writeNodeForReclining(float)` -> node 171 (`reclining_mode`):
/// `String.valueOf((int) values[0])`.
pub fn reclining_node_value(sensor_value: f32) -> String {
    (sensor_value as i32).to_string()
}

/// Returns `true` when a stored epoch-ms deadline has passed. A missing deadline
/// ([`NO_DEADLINE`]) is not expired (stock re-arms a fresh 12 h alarm).
pub fn is_deadline_expired(now_ms: i64, deadline_ms: i64) -> bool {
    deadline_ms != NO_DEADLINE && now_ms >= deadline_ms
}

/// Returns the stored deadline if set, or `now_ms + AUTO_OFF_DURATION_MS` if missing.
pub fn effective_deadline(now_ms: i64, stored_deadline_ms: i64) -> i64 {
    if stored_deadline_ms == NO_DEADLINE {
        now_ms.wrapping_add(AUTO_OFF_DURATION_MS)
    } else {
        stored_deadline_ms
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    // 1:1 port of TouchNodeLogicTest.panelDirectionMatchesStockRotationMapping
    #[test]
    fn panel_direction_matches_stock_rotation_mapping() {
        assert_eq!(Some("0"), panel_direction_for_rotation(0));
        assert_eq!(Some("1"), panel_direction_for_rotation(1));
        assert_eq!(Some("0"), panel_direction_for_rotation(2));
        assert_eq!(Some("2"), panel_direction_for_rotation(3));
        assert_eq!(None, panel_direction_for_rotation(-1));
        assert_eq!(None, panel_direction_for_rotation(4));
    }

    // 1:1 port of TouchNodeLogicTest.smartTouchEncodeDecodeAndNodeValue
    #[test]
    fn smart_touch_encode_decode_and_node_value() {
        assert_eq!("00", smart_touch_encode(false, false));
        assert_eq!("01", smart_touch_encode(false, true));
        assert_eq!("10", smart_touch_encode(true, false));
        assert_eq!("11", smart_touch_encode(true, true));

        assert_eq!("0", smart_touch_node_value(Some("00")));
        assert_eq!("1", smart_touch_node_value(Some("01")));
        assert_eq!("2", smart_touch_node_value(Some("10")));
        assert_eq!("3", smart_touch_node_value(Some("11")));

        assert!(!smart_touch_bag_enabled(Some("01")));
        assert!(smart_touch_membrane_enabled(Some("01")));
        assert!(smart_touch_bag_enabled(Some("10")));
        assert!(!smart_touch_membrane_enabled(Some("10")));
        assert!(smart_touch_bag_enabled(Some("11")));
        assert!(smart_touch_membrane_enabled(Some("11")));

        assert_eq!("01", smart_touch_clear_bag(Some("11")));
        assert_eq!("00", smart_touch_clear_bag(Some("10")));
        assert_eq!("01", smart_touch_clear_bag(Some("01")));
        assert_eq!("00", smart_touch_clear_bag(None));
    }

    // 1:1 port of TouchNodeLogicTest.smartTouchInvalidInputsFallbackSafely
    #[test]
    fn smart_touch_invalid_inputs_fallback_safely() {
        assert!(!is_valid_smart_touch_bits(None));
        assert!(!is_valid_smart_touch_bits(Some("")));
        assert!(!is_valid_smart_touch_bits(Some("0")));
        assert!(!is_valid_smart_touch_bits(Some("000")));
        assert!(!is_valid_smart_touch_bits(Some("12")));
        assert_eq!("0", smart_touch_node_value(None));
        assert_eq!("0", smart_touch_node_value(Some("xx")));
        assert!(!smart_touch_bag_enabled(Some("xx")));
        assert!(!smart_touch_membrane_enabled(Some("xx")));
    }

    // 1:1 port of TouchNodeLogicTest.chargerNodesForPlugged
    #[test]
    fn charger_nodes_for_plugged_matches_stock() {
        assert_eq!([0, 0], charger_nodes_for_plugged(0));
        assert_eq!([1, 0], charger_nodes_for_plugged(PLUGGED_AC));
        assert_eq!([1, 0], charger_nodes_for_plugged(PLUGGED_USB));
        assert_eq!([0, 1], charger_nodes_for_plugged(PLUGGED_WIRELESS));
        // Wired takes precedence if both bits were ever set, matching stock's if/else-if.
        assert_eq!(
            [1, 0],
            charger_nodes_for_plugged(PLUGGED_AC | PLUGGED_WIRELESS)
        );
    }

    // 1:1 port of TouchNodeLogicTest.recliningNodeValueTruncatesToIntString
    #[test]
    fn reclining_node_value_truncates_to_int_string() {
        assert_eq!("0", reclining_node_value(0.0));
        assert_eq!("1", reclining_node_value(1.0));
        assert_eq!("2", reclining_node_value(2.9));
    }

    // 1:1 port of TouchNodeLogicTest.deadlineHelpersUseTwelveHourTimeout
    #[test]
    fn deadline_helpers_use_twelve_hour_timeout() {
        assert_eq!(12 * 3600 * 1000, AUTO_OFF_DURATION_MS);
        let now: i64 = 1_700_000_000_000;
        assert!(!is_deadline_expired(now, NO_DEADLINE));
        assert_eq!(
            now + AUTO_OFF_DURATION_MS,
            effective_deadline(now, NO_DEADLINE)
        );

        let future = now + 60_000;
        assert!(!is_deadline_expired(now, future));
        assert_eq!(future, effective_deadline(now, future));

        assert!(is_deadline_expired(now, now));
        assert!(is_deadline_expired(now, now - 1));
    }

    // 1:1 port of TouchNodeLogicTest.imeCommandsMatchStockWindowStateAndEffectTouch
    #[test]
    fn ime_commands_match_stock_window_state_and_effect_touch() {
        assert_eq!(
            "mod para_V2 set_ime_showing:1",
            edge_ime_showing_command(true)
        );
        assert_eq!(
            "mod para_V2 set_ime_showing:0",
            edge_ime_showing_command(false)
        );
        assert_eq!("oplus.inputting_method", IME_EFFECT_SCENE_PKG);
    }

    #[test]
    fn reclining_edge_float_values_match_java_cast() {
        assert_eq!("0", reclining_node_value(f32::NAN));
        assert_eq!(i32::MAX.to_string(), reclining_node_value(f32::INFINITY));
        assert_eq!(
            i32::MIN.to_string(),
            reclining_node_value(f32::NEG_INFINITY)
        );
        assert_eq!("-2", reclining_node_value(-2.9));
    }
}

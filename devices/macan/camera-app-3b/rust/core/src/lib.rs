// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Wire-format encoders and parsers for stock OnePlus `media.camera`
//! transaction `10015` (`SEND_OPLUS_EXT_CAM_CMD`), ported 1:1 from
//! `ExtCamCmdProtocol.java` with no Android runtime dependencies so host tests
//! verify this crate directly.
//!
//! Verified against `OplusCamera.apk` (`CamCmdUtil`, `BaseMode.java:10843-10886`,
//! `yl/z.java:706-730`), `vendor.oplus.hardware.sendextcamcmd-V1-service-impl.so`,
//! and `camera.oemlayer.v2.so` (`set_pre_capture_info` `0x14d0a8`,
//! `set_ui_event` `0x14d768`).

#![forbid(unsafe_code)]

/// Stock config/vendor key for the ExtCamCmd support bitmask (`CamCmdUtil.c()`).
pub const KEY_CAM_CMD_SUPPORT_VALUE: &str = "com.oplus.cam.cmd.support.value";

/// `IOplusCameraManager.Cmd` ordinal for `CMD_PRE_OPEN`.
pub const CMD_PRE_OPEN: i32 = 2;
/// `IOplusCameraManager.Cmd` ordinal for `CMD_PRE_EVLIST`.
pub const CMD_PRE_EVLIST: i32 = 3;
/// `IOplusCameraManager.Cmd` ordinal for `CMD_UI_EVENT`.
pub const CMD_UI_EVENT: i32 = 6;
/// `IOplusCameraManager.Cmd` ordinal for `CMD_OPLUS_IO_PRIORITY`.
pub const CMD_OPLUS_IO_PRIORITY: i32 = 16;

/// `CMD_PRE_OPEN` (ordinal 2) default launch mode.
pub const PRE_OPEN_DEFAULT_MODE: i32 = 0;
/// `CMD_PRE_OPEN` (ordinal 2) memory launch mode.
pub const PRE_OPEN_MEMORY_MODE: i32 = 1;
/// `CMD_PRE_OPEN` (ordinal 2) direct launch mode.
pub const PRE_OPEN_DIRECT_MODE: i32 = 2;
/// `CMD_PRE_OPEN` (ordinal 2) pass-through launch mode.
pub const PRE_OPEN_PASS_MODE: i32 = 3;

/// `CMD_UI_EVENT` (ordinal 6) zoom ratio event.
pub const UI_EVENT_ZOOM_RATIO: i32 = 0;
/// `CMD_UI_EVENT` (ordinal 6) tap-zoom down event.
pub const UI_EVENT_TAPZOOM_DOWN: i32 = 1;
/// `CMD_UI_EVENT` (ordinal 6) tap-zoom up event.
pub const UI_EVENT_TAPZOOM_UP: i32 = 2;
/// `CMD_UI_EVENT` (ordinal 6) disc-zoom expand event.
pub const UI_EVENT_DISCZOOM_EXPAND: i32 = 3;
/// `CMD_UI_EVENT` (ordinal 6) disc-zoom collapse event.
pub const UI_EVENT_DISCZOOM_COLLAPSE: i32 = 4;
/// `CMD_UI_EVENT` (ordinal 6) disc-zoom value-down event.
pub const UI_EVENT_DISCZOOM_VALUEDOWN: i32 = 5;
/// `CMD_UI_EVENT` (ordinal 6) disc-zoom value-up event.
pub const UI_EVENT_DISCZOOM_VALUEUP: i32 = 6;
/// `CMD_UI_EVENT` (ordinal 6) disc-zoom point-down event.
pub const UI_EVENT_DISCZOOM_POINTDOWN: i32 = 7;
/// `CMD_UI_EVENT` (ordinal 6) disc-zoom point-up event.
pub const UI_EVENT_DISCZOOM_POINTUP: i32 = 8;
/// `CMD_UI_EVENT` (ordinal 6) double-finger zoom down event.
pub const UI_EVENT_DOUBLEFINGERZOOM_DOWN: i32 = 9;
/// `CMD_UI_EVENT` (ordinal 6) double-finger zoom up event.
pub const UI_EVENT_DOUBLEFINGERZOOM_UP: i32 = 10;
/// `CMD_UI_EVENT` (ordinal 6) spruce zoom down event.
pub const UI_EVENT_SPRUCEZOOM_DOWN: i32 = 11;
/// `CMD_UI_EVENT` (ordinal 6) spruce zoom up event.
pub const UI_EVENT_SPRUCEZOOM_UP: i32 = 12;
/// `CMD_UI_EVENT` (ordinal 6) ease start event.
pub const UI_EVENT_EASE_START: i32 = 13;
/// Maximum `CMD_UI_EVENT` ordinal accepted by `ZoomController::SetUIEvent` (`0..=13`).
pub const UI_EVENT_MAX_HAL_ACCEPTED: i32 = 13;

/// Fixed-point scale factor in `camera.oemlayer.v2.so` `set_ui_event` (`0xd4648` = `10000.0`).
pub const UI_EVENT_ZOOM_SCALE: f32 = 10000.0;

/// HAL validation cap in `camera.oemlayer.v2.so` `set_pre_capture_info` (`0x14d204`).
pub const MAX_PRE_EV_CAPTURE_NUM: i32 = 12;

/// Feature type 3 forces `preCollectCount = multiFrameCount` (`BaseMode.java:10851`).
pub const FEATURE_TYPE_FORCE_FULL_ZSL: i32 = 3;

/// Snapshot of APS preview decision fields for `CMD_PRE_EVLIST` + `setPreCaptureParams`.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct PreEvDecision {
    /// Total multi-frame capture count (`captureNum`).
    pub multi_frame_count: i32,
    /// Requested ZSL pre-collect frame count (`zslNum`).
    pub pre_collect_count: i32,
    /// Per-frame EV exposure offsets (`captureEVList`).
    pub capture_ev_list: Option<Vec<i32>>,
    /// LivePhoto enable flag (stock default `-1`).
    pub livephoto_enable: i32,
    /// APS decision feature type.
    pub feature_type: i32,
    /// APS bracket mode.
    pub bracket_mode: i32,
    /// Non-zero when flash is required.
    pub need_flash: i32,
    /// Requested output buffer format.
    pub request_format: i32,
    /// TurboRAW scene code.
    pub turbo_raw_scene: i32,
    /// APS algorithm flags.
    pub algo_flags: Option<Vec<String>>,
    /// Whether AI shutter is enabled.
    pub ai_shutter: bool,
    /// Per-frame sensor mode list.
    pub sensor_mode_list: Option<Vec<i32>>,
    /// Master pipeline identifier.
    pub master_pipeline: i32,
    /// Picture identity timestamp (`0` gates `CMD_PRE_EVLIST`).
    pub identity: i64,
}

impl PreEvDecision {
    /// Effective pre-collect frame count after the `BaseMode.java:10851` rule.
    pub fn effective_pre_collect_count(&self) -> i32 {
        effective_pre_collect_count(
            self.multi_frame_count,
            self.pre_collect_count,
            self.feature_type,
        )
    }
}

/// Computes the effective pre-collect frame count matching `BaseMode.java:10851`.
pub fn effective_pre_collect_count(
    multi_frame_count: i32,
    pre_collect_count: i32,
    feature_type: i32,
) -> i32 {
    let raw = if feature_type == FEATURE_TYPE_FORCE_FULL_ZSL {
        multi_frame_count
    } else {
        pre_collect_count
    };
    raw.max(0)
}

/// Matches Java `String.trim()`, stripping leading and trailing code points `<= '\u{0020}'`.
fn trim_java(s: &str) -> &str {
    s.trim_matches(|c: char| c <= '\u{0020}')
}

/// Parses the stock string config value for [`KEY_CAM_CMD_SUPPORT_VALUE`].
pub fn parse_support_mask_str(raw_value: Option<&str>) -> i32 {
    let Some(trimmed) = raw_value.map(trim_java).filter(|s| !s.is_empty()) else {
        return 0;
    };
    match trimmed.parse::<i32>() {
        Ok(parsed) => parsed.max(0),
        Err(_) => 0,
    }
}

/// Parses a raw `byte[]` vendor tag value for [`KEY_CAM_CMD_SUPPORT_VALUE`].
pub fn parse_support_mask_bytes(raw_bytes: Option<&[u8]>) -> i32 {
    match raw_bytes {
        Some([first, ..]) => i32::from(*first),
        _ => 0,
    }
}

/// Tests stock bitmask gate `CamCmdUtil.a(int n)` for 1-based bit index `one_based_bit`.
pub fn is_cmd_supported(support_mask: i32, one_based_bit: i32) -> bool {
    if !(1..=31).contains(&one_based_bit) {
        return false;
    }
    ((support_mask >> (one_based_bit - 1)) & 1) == 1
}

/// Builds `CMD_PRE_OPEN` (ordinal 2) payload: `[launch_mode]`.
pub fn build_pre_open_payload(launch_mode: i32) -> [i32; 1] {
    [launch_mode]
}

/// Builds `CMD_OPLUS_IO_PRIORITY` (ordinal 16) payload: `[pid]`; returns `None` if `pid <= 0`.
pub fn build_io_priority_payload(pid: i32) -> Option<[i32; 1]> {
    if pid <= 0 {
        return None;
    }
    Some([pid])
}

/// Builds a 1-element `CMD_UI_EVENT` (ordinal 6) payload (e.g. `DOUBLEFINGERZOOM_DOWN`/`UP`).
///
/// Returns `None` if `ui_event_ordinal` is outside HAL `ZoomController`'s accepted `0..=13` range.
pub fn build_ui_event_payload(ui_event_ordinal: i32) -> Option<[i32; 1]> {
    if !(0..=UI_EVENT_MAX_HAL_ACCEPTED).contains(&ui_event_ordinal) {
        return None;
    }
    Some([ui_event_ordinal])
}

/// Builds a 2-element `CMD_UI_EVENT` (ordinal 6) payload with float zoom ratio scaled by `10000`
/// (`ZOOM_RATIO`, `TAPZOOM_DOWN`/`UP`, `EASE_START`).
///
/// Returns `None` if `ui_event_ordinal` is outside `0..=13` or `zoom_ratio` is invalid.
pub fn build_ui_event_zoom_payload(ui_event_ordinal: i32, zoom_ratio: f32) -> Option<[i32; 2]> {
    if !(0..=UI_EVENT_MAX_HAL_ACCEPTED).contains(&ui_event_ordinal)
        || zoom_ratio.is_nan()
        || zoom_ratio.is_infinite()
        || zoom_ratio <= 0.0
    {
        return None;
    }
    // For any positive f32, `f32::round` (half away from zero) and Rust's
    // saturating `as i32` match Java `Math.round(float)` (half toward +inf,
    // clamping values >= i32::MAX or +inf to i32::MAX) across all inputs.
    let scaled = (zoom_ratio * UI_EVENT_ZOOM_SCALE).round() as i32;
    Some([ui_event_ordinal, scaled])
}

/// Builds the exact `8 + k` int payload for `CMD_PRE_EVLIST` (ordinal 3) from raw decision fields,
/// matching `BaseMode.java:10843-10871` and `camera.oemlayer.v2.so` `set_pre_capture_info`
/// (`0x14d0a8..0x14d544`).
#[allow(clippy::too_many_arguments)]
pub fn build_pre_ev_list_payload_fields(
    multi_frame_count: i32,
    pre_collect_count: i32,
    capture_ev_list: Option<&[i32]>,
    livephoto_enable: i32,
    feature_type: i32,
    bracket_mode: i32,
    need_flash: i32,
    identity: i64,
    preview_timestamp_ns: i64,
) -> Option<Vec<i32>> {
    // Stock BaseMode.java:10843 gates CMD_PRE_EVLIST on (0 == decision.identity && needFlash == 0).
    if need_flash != 0 || identity != 0 {
        return None;
    }
    let effective_zsl =
        effective_pre_collect_count(multi_frame_count, pre_collect_count, feature_type);
    if effective_zsl <= 0 {
        return None;
    }
    let capture_num = multi_frame_count;
    let ev_list = capture_ev_list.filter(|list| !list.is_empty())?;
    if capture_num <= 0 || capture_num > MAX_PRE_EV_CAPTURE_NUM {
        return None;
    }
    let capture_num_usize = usize::try_from(capture_num).ok()?;
    if capture_num_usize > ev_list.len() {
        return None;
    }

    let k = ev_list.len();
    let n = k.checked_add(8)?;
    if capture_num_usize > n - 3 {
        return None;
    }

    let ts_bits = preview_timestamp_ns as u64;
    let ts_high = (ts_bits >> 32) as i32;
    let ts_low = ts_bits as i32;

    let mut out = Vec::with_capacity(n);
    out.push(0);
    out.push(capture_num);
    out.push(effective_zsl);
    out.extend_from_slice(ev_list);
    out.push(livephoto_enable);
    out.push(feature_type);
    out.push(bracket_mode);
    out.push(ts_high);
    out.push(ts_low);
    Some(out)
}

/// Builds the exact `8 + k` int payload for `CMD_PRE_EVLIST` (ordinal 3), matching
/// `BaseMode.java:10843-10871` and `camera.oemlayer.v2.so` `set_pre_capture_info`
/// (`0x14d0a8..0x14d544`):
///
/// - `[0]` = `0` (header)
/// - `[1]` = `multi_frame_count` (`captureNum`; must be `1..=12` and `<= n - 3`)
/// - `[2]` = `effective_pre_collect_count` (`zslNum`; forced to `multi_frame_count` when `feature_type == 3`)
/// - `[3..3+k]` = `capture_ev_list[0..k]`
/// - `[n-5]` = `livephoto_enable` (default `-1`)
/// - `[n-4]` = `feature_type`
/// - `[n-3]` = `bracket_mode`
/// - `[n-2]` = `(preview_timestamp_ns >>> 32) as i32`
/// - `[n-1]` = `preview_timestamp_ns as i32`
///
/// Returns `None` when pre-collection should not be sent (null decision, flash needed,
/// non-zero identity, zero pre-collect count, empty EV list, or `captureNum` out of HAL bounds).
pub fn build_pre_ev_list_payload(
    decision: Option<&PreEvDecision>,
    preview_timestamp_ns: i64,
) -> Option<Vec<i32>> {
    let d = decision?;
    build_pre_ev_list_payload_fields(
        d.multi_frame_count,
        d.pre_collect_count,
        d.capture_ev_list.as_deref(),
        d.livephoto_enable,
        d.feature_type,
        d.bracket_mode,
        d.need_flash,
        d.identity,
        preview_timestamp_ns,
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[allow(clippy::too_many_arguments)]
    fn make_decision(
        multi_frame_count: i32,
        pre_collect_count: i32,
        capture_ev_list: Option<Vec<i32>>,
        livephoto_enable: i32,
        feature_type: i32,
        bracket_mode: i32,
        need_flash: i32,
        request_format: i32,
        turbo_raw_scene: i32,
        algo_flags: Option<Vec<&str>>,
        ai_shutter: bool,
        sensor_mode_list: Option<Vec<i32>>,
        master_pipeline: i32,
        identity: i64,
    ) -> PreEvDecision {
        PreEvDecision {
            multi_frame_count,
            pre_collect_count,
            capture_ev_list,
            livephoto_enable,
            feature_type,
            bracket_mode,
            need_flash,
            request_format,
            turbo_raw_scene,
            algo_flags: algo_flags.map(|v| v.into_iter().map(String::from).collect()),
            ai_shutter,
            sensor_mode_list,
            master_pipeline,
            identity,
        }
    }

    // 1:1 port of ExtCamCmdProtocolTest.cmdOrdinalsMatchOplusCameraManagerEnum
    #[test]
    fn cmd_ordinals_match_oplus_camera_manager_enum() {
        assert_eq!(2, CMD_PRE_OPEN);
        assert_eq!(3, CMD_PRE_EVLIST);
        assert_eq!(6, CMD_UI_EVENT);
        assert_eq!(16, CMD_OPLUS_IO_PRIORITY);
    }

    // 1:1 port of ExtCamCmdProtocolTest.supportBitmaskParsingAndBitCheck
    #[test]
    fn support_bitmask_parsing_and_bit_check() {
        assert_eq!("com.oplus.cam.cmd.support.value", KEY_CAM_CMD_SUPPORT_VALUE);
        assert_eq!(7, parse_support_mask_str(Some("7")));
        assert_eq!(7, parse_support_mask_str(Some(" 7 ")));
        assert_eq!(7, parse_support_mask_bytes(Some(&[7])));
        assert_eq!(0, parse_support_mask_str(None));
        assert_eq!(0, parse_support_mask_str(Some("")));
        assert_eq!(0, parse_support_mask_str(Some("invalid")));
        assert_eq!(0, parse_support_mask_str(Some("-3")));
        assert_eq!(0, parse_support_mask_bytes(None));
        assert_eq!(0, parse_support_mask_bytes(Some(&[])));

        assert!(is_cmd_supported(7, 1)); // PRE_CAPTURE
        assert!(is_cmd_supported(7, 2)); // PRE_OPEN
        assert!(is_cmd_supported(7, 3)); // PRE_EVLIST
        assert!(!is_cmd_supported(7, 6)); // PRE_CLOSE disabled on macan
        assert!(!is_cmd_supported(0, 2));
        assert!(!is_cmd_supported(7, 0));
    }

    // 1:1 port of ExtCamCmdProtocolTest.preOpenAndIoPriorityPayloads
    #[test]
    fn pre_open_and_io_priority_payloads() {
        assert_eq!([0], build_pre_open_payload(0));
        assert_eq!([3], build_pre_open_payload(3));
        assert_eq!(Some([4242]), build_io_priority_payload(4242));
        assert_eq!(None, build_io_priority_payload(0));
        assert_eq!(None, build_io_priority_payload(-5));
    }

    // 1:1 port of ExtCamCmdProtocolTest.uiEventZoomEncodingAndBounds
    #[test]
    fn ui_event_zoom_encoding_and_bounds() {
        assert_eq!(
            Some([UI_EVENT_ZOOM_RATIO, 6000]),
            build_ui_event_zoom_payload(UI_EVENT_ZOOM_RATIO, 0.6)
        );
        assert_eq!(
            Some([UI_EVENT_TAPZOOM_DOWN, 20000]),
            build_ui_event_zoom_payload(UI_EVENT_TAPZOOM_DOWN, 2.0)
        );
        assert_eq!(
            Some([UI_EVENT_DOUBLEFINGERZOOM_DOWN]),
            build_ui_event_payload(UI_EVENT_DOUBLEFINGERZOOM_DOWN)
        );

        // Ordinals > 13 are rejected by ZoomController::SetUIEvent on macan.
        assert_eq!(None, build_ui_event_payload(14));
        assert_eq!(None, build_ui_event_zoom_payload(15, 1.0));
        assert_eq!(None, build_ui_event_zoom_payload(0, 0.0));
        assert_eq!(None, build_ui_event_zoom_payload(0, f32::NAN));
    }

    // 1:1 port of ExtCamCmdProtocolTest.preEvListExactStockWireLayout
    #[test]
    fn pre_ev_list_exact_stock_wire_layout() {
        let ts: i64 = 0x0000_1234_5678_9ABC;
        let d = make_decision(
            4, // multiFrameCount
            3, // preCollectCount
            Some(vec![0, 0, -12, 6]),
            -1, // livephotoEnable
            7,  // featureType
            28, // bracketMode
            0,  // needFlash
            37, // requestFormat
            1,  // turboRawScene
            Some(vec!["turbo_hdr", "mfnr"]),
            false,
            Some(vec![2, 2, 2, 2]),
            0,
            0,
        );

        let payload = build_pre_ev_list_payload(Some(&d), ts).expect("expected valid payload");
        // n = 8 + k = 12
        assert_eq!(12, payload.len());
        assert_eq!(
            vec![
                0, // [0] header
                4, // [1] captureNum
                3, // [2] zslNum
                0,
                0,
                -12,
                6,           // [3..6] captureEVList
                -1,          // [n-5] livephotoEnable
                7,           // [n-4] featureType
                28,          // [n-3] bracketMode
                0x0000_1234, // [n-2] ts high 32
                0x5678_9ABC, // [n-1] ts low 32
            ],
            payload
        );
    }

    // 1:1 port of ExtCamCmdProtocolTest.preEvListFeatureType3ForcesFullZslCount
    #[test]
    fn pre_ev_list_feature_type_3_forces_full_zsl_count() {
        let d = make_decision(
            6,
            1,
            Some(vec![0, 0, 0, 0, -6, 6]),
            -1,
            3,
            25,
            0,
            37,
            0,
            None,
            false,
            None,
            0,
            0,
        );
        let payload = build_pre_ev_list_payload(Some(&d), 100).expect("expected valid payload");
        assert_eq!(6, payload[1]); // multiFrameCount
        assert_eq!(6, payload[2]); // forced equal to multiFrameCount when featureType == 3
    }

    // 1:1 port of ExtCamCmdProtocolTest.preEvListRejectsInvalidOrFlashDecisions
    #[test]
    fn pre_ev_list_rejects_invalid_or_flash_decisions() {
        // Flash needed -> skip
        let flash = make_decision(
            3,
            3,
            Some(vec![0, 0, 0]),
            -1,
            1,
            1,
            1,
            35,
            0,
            None,
            false,
            None,
            0,
            0,
        );
        assert_eq!(None, build_pre_ev_list_payload(Some(&flash), 100));

        // Zero preCollectCount -> skip
        let zero_zsl = make_decision(
            3,
            0,
            Some(vec![0, 0, 0]),
            -1,
            1,
            1,
            0,
            35,
            0,
            None,
            false,
            None,
            0,
            0,
        );
        assert_eq!(None, build_pre_ev_list_payload(Some(&zero_zsl), 100));

        // captureNum > 12 -> exceeds camera.oemlayer.v2.so validation limit
        let too_many = make_decision(
            13,
            13,
            Some(vec![0; 13]),
            -1,
            1,
            1,
            0,
            35,
            0,
            None,
            false,
            None,
            0,
            0,
        );
        assert_eq!(None, build_pre_ev_list_payload(Some(&too_many), 100));

        // captureNum > evList.length -> invalid
        let mismatch = make_decision(
            5,
            3,
            Some(vec![0, 0]),
            -1,
            1,
            1,
            0,
            35,
            0,
            None,
            false,
            None,
            0,
            0,
        );
        assert_eq!(None, build_pre_ev_list_payload(Some(&mismatch), 100));

        // Non-zero decision identity -> stock BaseMode.java:10843 gates CMD_PRE_EVLIST on identity == 0
        let with_id = make_decision(
            3,
            3,
            Some(vec![0, 0, 0]),
            -1,
            1,
            1,
            0,
            35,
            0,
            None,
            false,
            None,
            0,
            123_456,
        );
        assert_eq!(None, build_pre_ev_list_payload(Some(&with_id), 100));
    }

    // Additional malformed-input, boundary, and constant parity tests.
    #[test]
    fn constants_match_stock() {
        assert_eq!(0, PRE_OPEN_DEFAULT_MODE);
        assert_eq!(1, PRE_OPEN_MEMORY_MODE);
        assert_eq!(2, PRE_OPEN_DIRECT_MODE);
        assert_eq!(3, PRE_OPEN_PASS_MODE);

        assert_eq!(0, UI_EVENT_ZOOM_RATIO);
        assert_eq!(1, UI_EVENT_TAPZOOM_DOWN);
        assert_eq!(2, UI_EVENT_TAPZOOM_UP);
        assert_eq!(3, UI_EVENT_DISCZOOM_EXPAND);
        assert_eq!(4, UI_EVENT_DISCZOOM_COLLAPSE);
        assert_eq!(5, UI_EVENT_DISCZOOM_VALUEDOWN);
        assert_eq!(6, UI_EVENT_DISCZOOM_VALUEUP);
        assert_eq!(7, UI_EVENT_DISCZOOM_POINTDOWN);
        assert_eq!(8, UI_EVENT_DISCZOOM_POINTUP);
        assert_eq!(9, UI_EVENT_DOUBLEFINGERZOOM_DOWN);
        assert_eq!(10, UI_EVENT_DOUBLEFINGERZOOM_UP);
        assert_eq!(11, UI_EVENT_SPRUCEZOOM_DOWN);
        assert_eq!(12, UI_EVENT_SPRUCEZOOM_UP);
        assert_eq!(13, UI_EVENT_EASE_START);
        assert_eq!(13, UI_EVENT_MAX_HAL_ACCEPTED);

        assert_eq!(10000.0, UI_EVENT_ZOOM_SCALE);
        assert_eq!(12, MAX_PRE_EV_CAPTURE_NUM);
        assert_eq!(3, FEATURE_TYPE_FORCE_FULL_ZSL);
    }

    #[test]
    fn parse_support_mask_str_malformed_and_edge_cases() {
        // Java String.trim() strips ASCII control chars <= 0x20, not U+00A0.
        assert_eq!(7, parse_support_mask_str(Some("\x01\t\n7\r ")));
        assert_eq!(0, parse_support_mask_str(Some("\u{00A0}7")));
        assert_eq!(0, parse_support_mask_str(Some("   \t\r\n")));
        assert_eq!(7, parse_support_mask_str(Some("+7")));
        assert_eq!(7, parse_support_mask_str(Some("007")));
        assert_eq!(0, parse_support_mask_str(Some("0")));
        assert_eq!(0, parse_support_mask_str(Some("-0")));
        assert_eq!(i32::MAX, parse_support_mask_str(Some("2147483647")));
        // Overflow beyond i32::MAX -> NumberFormatException -> 0
        assert_eq!(0, parse_support_mask_str(Some("2147483648")));
        // Negative including i32::MIN -> clamped to 0
        assert_eq!(0, parse_support_mask_str(Some("-2147483648")));
        // Underflow beyond i32::MIN -> NumberFormatException -> 0
        assert_eq!(0, parse_support_mask_str(Some("-2147483649")));
        // Malformed tokens -> 0
        assert_eq!(0, parse_support_mask_str(Some("7a")));
        assert_eq!(0, parse_support_mask_str(Some("+ 7")));
        assert_eq!(0, parse_support_mask_str(Some("+")));
        assert_eq!(0, parse_support_mask_str(Some("-")));
        assert_eq!(0, parse_support_mask_str(Some("0x7")));
    }

    #[test]
    fn parse_support_mask_bytes_malformed_and_edge_cases() {
        assert_eq!(0, parse_support_mask_bytes(Some(&[0x00])));
        assert_eq!(127, parse_support_mask_bytes(Some(&[0x7F])));
        // Unsigned zero-extension matching Java `rawBytes[0] & 0xFF`.
        assert_eq!(128, parse_support_mask_bytes(Some(&[0x80])));
        assert_eq!(255, parse_support_mask_bytes(Some(&[0xFF])));
        // Only byte 0 is read when multiple bytes are present.
        assert_eq!(7, parse_support_mask_bytes(Some(&[7, 0xFF, 0x01])));
    }

    #[test]
    fn is_cmd_supported_bounds_and_sign_bits() {
        assert!(!is_cmd_supported(-1, i32::MIN));
        assert!(!is_cmd_supported(-1, -1));
        assert!(!is_cmd_supported(-1, 0));
        assert!(is_cmd_supported(-1, 1));
        assert!(is_cmd_supported(-1, 31));
        assert!(!is_cmd_supported(-1, 32));
        assert!(!is_cmd_supported(-1, i32::MAX));

        assert!(is_cmd_supported(1 << 30, 31));
        assert!(!is_cmd_supported(1 << 30, 30));
        // Sign bit (bit 31, 0-indexed) is not reachable via 1..=31.
        assert!(!is_cmd_supported(i32::MIN, 31));
        assert!(!is_cmd_supported(i32::MIN, 1));
    }

    #[test]
    fn pre_open_and_io_priority_edge_cases() {
        // buildPreOpenPayload passes through any launchMode without rejecting.
        assert_eq!([-1], build_pre_open_payload(-1));
        assert_eq!([i32::MAX], build_pre_open_payload(i32::MAX));
        assert_eq!([i32::MIN], build_pre_open_payload(i32::MIN));

        // buildIoPriorityPayload rejects <= 0 and accepts 1..=i32::MAX.
        assert_eq!(Some([1]), build_io_priority_payload(1));
        assert_eq!(Some([i32::MAX]), build_io_priority_payload(i32::MAX));
        assert_eq!(None, build_io_priority_payload(-1));
        assert_eq!(None, build_io_priority_payload(i32::MIN));
    }

    #[test]
    fn ui_event_payload_all_ordinals_and_malformed_inputs() {
        for ord in 0..=UI_EVENT_MAX_HAL_ACCEPTED {
            assert_eq!(Some([ord]), build_ui_event_payload(ord));
        }
        assert_eq!(None, build_ui_event_payload(-1));
        assert_eq!(None, build_ui_event_payload(i32::MIN));
        assert_eq!(None, build_ui_event_payload(UI_EVENT_MAX_HAL_ACCEPTED + 1));
        assert_eq!(None, build_ui_event_payload(i32::MAX));
    }

    #[test]
    fn ui_event_zoom_payload_malformed_and_rounding_edge_cases() {
        // Invalid ordinals
        assert_eq!(None, build_ui_event_zoom_payload(-1, 1.0));
        assert_eq!(None, build_ui_event_zoom_payload(i32::MIN, 1.0));
        assert_eq!(None, build_ui_event_zoom_payload(14, 1.0));
        assert_eq!(None, build_ui_event_zoom_payload(i32::MAX, 1.0));

        // Invalid zoom ratios
        assert_eq!(None, build_ui_event_zoom_payload(0, -0.0));
        assert_eq!(None, build_ui_event_zoom_payload(0, -1.0));
        assert_eq!(None, build_ui_event_zoom_payload(0, f32::NEG_INFINITY));
        assert_eq!(None, build_ui_event_zoom_payload(0, f32::INFINITY));
        assert_eq!(None, build_ui_event_zoom_payload(0, f32::NAN));

        // Valid boundaries and Java Math.round(float) tie-up & saturation parity
        assert_eq!(Some([13, 10000]), build_ui_event_zoom_payload(13, 1.0));
        assert_eq!(
            Some([0, 0]),
            build_ui_event_zoom_payload(0, f32::MIN_POSITIVE)
        );
        // 0.00015f * 10000.0f = 1.5000000f -> Math.round = 2
        assert_eq!(Some([0, 2]), build_ui_event_zoom_payload(0, 0.00015));
        // 0.00025f * 10000.0f = 2.5000000f -> Math.round = 3
        assert_eq!(Some([0, 3]), build_ui_event_zoom_payload(0, 0.00025));
        // Overflow to +inf or >= i32::MAX saturates to i32::MAX like Java Math.round(float)
        assert_eq!(
            Some([0, i32::MAX]),
            build_ui_event_zoom_payload(0, f32::MAX)
        );
        assert_eq!(Some([0, i32::MAX]), build_ui_event_zoom_payload(0, 1e35));
    }

    #[test]
    fn effective_pre_collect_count_edge_cases() {
        assert_eq!(3, effective_pre_collect_count(5, 3, 1));
        assert_eq!(0, effective_pre_collect_count(5, 0, 1));
        assert_eq!(0, effective_pre_collect_count(5, -4, 1));
        // Feature type 3 overrides with multiFrameCount and still clamps negative to 0.
        assert_eq!(5, effective_pre_collect_count(5, 1, 3));
        assert_eq!(0, effective_pre_collect_count(0, 4, 3));
        assert_eq!(0, effective_pre_collect_count(-2, 4, 3));
    }

    #[test]
    fn pre_ev_list_all_malformed_branches_and_timestamp_bits() {
        // Null decision
        assert_eq!(None, build_pre_ev_list_payload(None, 100));

        // Negative needFlash rejected (needFlash != 0)
        let neg_flash = make_decision(
            3,
            3,
            Some(vec![0, 0, 0]),
            -1,
            1,
            1,
            -1,
            35,
            0,
            None,
            false,
            None,
            0,
            0,
        );
        assert_eq!(None, build_pre_ev_list_payload(Some(&neg_flash), 100));

        // Negative identity rejected (identity != 0)
        let neg_id = make_decision(
            3,
            3,
            Some(vec![0, 0, 0]),
            -1,
            1,
            1,
            0,
            35,
            0,
            None,
            false,
            None,
            0,
            -1,
        );
        assert_eq!(None, build_pre_ev_list_payload(Some(&neg_id), 100));

        // Negative preCollectCount -> effectiveZsl = 0 -> rejected
        let neg_zsl = make_decision(
            3,
            -2,
            Some(vec![0, 0, 0]),
            -1,
            1,
            1,
            0,
            35,
            0,
            None,
            false,
            None,
            0,
            0,
        );
        assert_eq!(None, build_pre_ev_list_payload(Some(&neg_zsl), 100));

        // featureType == 3 with multiFrameCount <= 0 -> rejected
        let ft3_zero = make_decision(
            0,
            3,
            Some(vec![0, 0, 0]),
            -1,
            3,
            1,
            0,
            35,
            0,
            None,
            false,
            None,
            0,
            0,
        );
        assert_eq!(None, build_pre_ev_list_payload(Some(&ft3_zero), 100));

        // Null captureEvList -> rejected
        let null_ev = make_decision(3, 3, None, -1, 1, 1, 0, 35, 0, None, false, None, 0, 0);
        assert_eq!(None, build_pre_ev_list_payload(Some(&null_ev), 100));

        // Empty captureEvList -> rejected
        let empty_ev = make_decision(
            3,
            3,
            Some(Vec::new()),
            -1,
            1,
            1,
            0,
            35,
            0,
            None,
            false,
            None,
            0,
            0,
        );
        assert_eq!(None, build_pre_ev_list_payload(Some(&empty_ev), 100));

        // captureNum <= 0 -> rejected
        let zero_capture = make_decision(
            0,
            3,
            Some(vec![0]),
            -1,
            1,
            1,
            0,
            35,
            0,
            None,
            false,
            None,
            0,
            0,
        );
        assert_eq!(None, build_pre_ev_list_payload(Some(&zero_capture), 100));

        let neg_capture = make_decision(
            -1,
            3,
            Some(vec![0]),
            -1,
            1,
            1,
            0,
            35,
            0,
            None,
            false,
            None,
            0,
            0,
        );
        assert_eq!(None, build_pre_ev_list_payload(Some(&neg_capture), 100));

        // Boundary captureNum == 12 accepted, and evList.len() > captureNum uses full k
        let max_valid = make_decision(
            12,
            4,
            Some(vec![1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13]),
            0,
            2,
            9,
            0,
            37,
            0,
            None,
            true,
            None,
            1,
            0,
        );
        let ts_neg: i64 = -1; // 0xFFFF_FFFF_FFFF_FFFF
        let payload = build_pre_ev_list_payload(Some(&max_valid), ts_neg)
            .expect("captureNum == 12 must be accepted");
        assert_eq!(8 + 13, payload.len());
        assert_eq!(0, payload[0]);
        assert_eq!(12, payload[1]);
        assert_eq!(4, payload[2]);
        assert_eq!(
            &[1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13],
            &payload[3..16]
        );
        assert_eq!(0, payload[16]);
        assert_eq!(2, payload[17]);
        assert_eq!(9, payload[18]);
        assert_eq!(-1, payload[19]); // high 32 bits of -1L
        assert_eq!(-1, payload[20]); // low 32 bits of -1L

        // High-bit-set unsigned split parity with Java `(int)(ts >>> 32)` and `(int)ts`
        let ts_high_bit: i64 = 0x8000_0001_FFFF_FFFEu64 as i64;
        let single = make_decision(
            1,
            1,
            Some(vec![-6]),
            -1,
            0,
            0,
            0,
            35,
            0,
            None,
            false,
            None,
            0,
            0,
        );
        let p = build_pre_ev_list_payload(Some(&single), ts_high_bit)
            .expect("expected valid single-frame payload");
        assert_eq!(
            vec![
                0,
                1,
                1,
                -6,
                -1,
                0,
                0,
                0x8000_0001u32 as i32,
                0xFFFF_FFFEu32 as i32,
            ],
            p
        );
    }
}

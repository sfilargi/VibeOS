// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Pure logic for stock OnePlus gestures on macan (W4.6, W4.7, W4.9).
//!
//! Ported 1:1 from `GestureLogic.java` (`review/gestures-spec-2026-12-14.md`):
//! - W4.6: AOD single tap (type 16) and swipe up (type 23) — node 39 capability parsing,
//!   node 21 bitmask updates, node 2 coordinate parsing, and stock 500 ms / 5 mm software
//!   double-tap synthesis.
//! - W4.7: Lift to wake ("Raise to wake") — tilt-sensor selection, 4000 ms post-lift unregister
//!   window, 750 ms screen-on debounce, and 500 ms put-down-to-sleep state machine.
//! - W4.9: Palm over lock screen — node 167 arming value and focused-window allow-list.

use crate::drawn_gesture;
use crate::trim_java;

// --- W4.6: AOD single tap (16) and swipe up (23) ---

/// Node 2 gesture type id for double tap.
pub const GESTURE_DOUBLE_TAP: i32 = 1;
/// Node 2 gesture type id for single tap.
pub const GESTURE_SINGLE_TAP: i32 = 16;
/// Node 2 gesture type id for swipe up.
pub const GESTURE_SWIPE_UP: i32 = 23;

/// Node 21 bitmask bit for double tap (`0x2`).
pub const MASK_DOUBLE_TAP: i32 = 0x2;
/// Node 21 bitmask bit for single tap (`0x10000`).
pub const MASK_SINGLE_TAP: i32 = 0x10000;
/// Node 21 bitmask bit for swipe up (`0x800000`).
pub const MASK_SWIPE_UP: i32 = 0x80_0000;

/// Node 39 (`sportify_aod` / `gesture_support`) capability bit for single-tap mode.
pub const NODE39_SINGLE_TAP_BIT: i32 = 0x10000;

/// Stock `Settings.System "oem_acc_blackscreen_gestrue_enable"` bit for AOD single tap.
pub const OEM_AOD_SINGLE_TAP_BIT: i32 = 0x800;
/// Stock default when `oem_acc_blackscreen_gestrue_enable` is unset (`ScreenOffGestureService.y1`).
pub const OEM_AOD_SINGLE_TAP_DEFAULT: i32 = 0x800;

/// Stock BSGC double-tap synthesis timeout (ms) when firmware is in single-tap mode (16).
pub const DOUBLE_TAP_WINDOW_MS: i64 = 500;
/// Stock BSGC fallback `samePointDistanceSquare` before dimen (5.0 mm) is loaded.
pub const DEFAULT_SAME_POINT_DISTANCE_SQ: f32 = 1000.0;
/// Stock SystemUI `R.dimen.oplus_black_screen_gesture_two_tap_distance` (mm).
pub const TWO_TAP_DISTANCE_MM: f32 = 5.0;

// --- W4.7: Lift to wake ("Raise to wake") ---

/// Standard Android tilt detector type (22), backed by `oplus_pick_up_motion` on macan.
pub const SENSOR_TYPE_TILT_DETECTOR: i32 = 22;
/// Stock Oplus fallback tilt sensor type (`0x1004b`, used on non-QSH platforms).
pub const SENSOR_TYPE_OPLUS_TILT_FALLBACK: i32 = 65611;
/// Standard string type assigned by `oplus_pick_up_motion::oplus_pick_up_motion`.
pub const SENSOR_STRING_TYPE_TILT_DETECTOR: &str = "android.sensor.tilt_detector";
/// Matches `Sensor.REPORTING_MODE_ONE_SHOT` (rejected by `SensorManager.registerListener`).
pub const SENSOR_REPORTING_MODE_ONE_SHOT: i32 = 2;

/// Stock `ScreenOffGestureService$t` put-down sleep delay (ms) on `values[0] == 1.0f`.
pub const LIFT_PUT_DOWN_SLEEP_DELAY_MS: i64 = 500;
/// Stock `ScreenOffGestureService.A0` delay (ms) before unregistering tilt sensor after lift wake.
pub const LIFT_UNREGISTER_AFTER_WAKE_MS: i64 = 4_000;
/// Stock `ScreenOffGestureService.A0` screen-on debounce (ms) protecting the 4 s put-down window.
pub const LIFT_SCREEN_ON_DEBOUNCE_MS: i64 = 750;

/// Maximum coordinate points parsed from node 2 (`GestureEvent.MAX_POINTS`).
pub const MAX_GESTURE_POINTS: usize = 6;

/// Plain projection of `android.hardware.Sensor` for host-testable tilt selection.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct TiltSensorInfo {
    /// `Sensor.getType()`.
    pub sensor_type: i32,
    /// `Sensor.getStringType()`.
    pub string_type: Option<String>,
    /// `Sensor.getName()`.
    pub name: Option<String>,
    /// `Sensor.isWakeUpSensor()`.
    pub wake_up: bool,
    /// `Sensor.getReportingMode()`.
    pub reporting_mode: i32,
}

impl TiltSensorInfo {
    /// Constructs a `TiltSensorInfo`.
    pub fn new(
        sensor_type: i32,
        string_type: Option<&str>,
        name: Option<&str>,
        wake_up: bool,
        reporting_mode: i32,
    ) -> Self {
        Self {
            sensor_type,
            string_type: string_type.map(str::to_owned),
            name: name.map(str::to_owned),
            wake_up,
            reporting_mode,
        }
    }
}

/// Selects the best usable tilt/lift sensor index from `sensors`, or `-1` if none can be
/// registered with `SensorManager.registerListener`.
pub fn select_tilt_sensor(sensors: Option<&[Option<TiltSensorInfo>]>) -> i32 {
    let Some(sensors) = sensors else {
        return -1;
    };
    if sensors.is_empty() {
        return -1;
    }
    let mut best_idx: i32 = -1;
    let mut best_rank: i32 = i32::MAX;
    for (i, slot) in sensors.iter().enumerate() {
        let Some(s) = slot else {
            continue;
        };
        if s.reporting_mode == SENSOR_REPORTING_MODE_ONE_SHOT {
            continue;
        }
        let rank = tilt_sensor_rank(s);
        if rank >= 0 && rank < best_rank {
            best_rank = rank;
            best_idx = i32::try_from(i).unwrap_or(-1);
            if best_rank == 0 {
                break;
            }
        }
    }
    best_idx
}

fn tilt_sensor_rank(s: &TiltSensorInfo) -> i32 {
    if s.sensor_type == SENSOR_TYPE_TILT_DETECTOR {
        return if s.wake_up { 0 } else { 2 };
    }
    if s.sensor_type == SENSOR_TYPE_OPLUS_TILT_FALLBACK {
        return if s.wake_up { 1 } else { 3 };
    }
    if s.string_type.as_deref() == Some(SENSOR_STRING_TYPE_TILT_DETECTOR) {
        return if s.wake_up { 4 } else { 5 };
    }
    if is_pickup_or_tilt_name(s.name.as_deref()) {
        return if s.wake_up { 6 } else { 7 };
    }
    -1
}

fn is_pickup_or_tilt_name(name: Option<&str>) -> bool {
    let Some(name) = name else {
        return false;
    };
    if name.is_empty() {
        return false;
    }
    let lower = name.to_lowercase();
    if lower.contains("wrist") {
        return false;
    }
    lower.contains("pick_up") || lower.contains("pickup") || lower.contains("tilt")
}

/// Returns `true` if the cached tilt sensor handle should be re-resolved before registering:
/// either no sensor is cached yet, or the cached sensor is a non-wakeup fallback.
pub fn should_reprobe_tilt_sensor(has_cached_sensor: bool, cached_is_wakeup: bool) -> bool {
    !has_cached_sensor || !cached_is_wakeup
}

/// Formats a single-line summary of the available sensor list for diagnostic logging.
pub fn format_sensor_summary(sensors: Option<&[Option<TiltSensorInfo>]>) -> String {
    let Some(sensors) = sensors else {
        return "sensors(0)=[]".to_owned();
    };
    if sensors.is_empty() {
        return "sensors(0)=[]".to_owned();
    }
    let mut out = format!("sensors({})=[", sensors.len());
    for (i, slot) in sensors.iter().enumerate() {
        if i > 0 {
            out.push_str(", ");
        }
        match slot {
            None => out.push_str("null"),
            Some(s) => {
                use std::fmt::Write as _;
                let _ = write!(
                    out,
                    "{}:{}:{}:m{}",
                    s.sensor_type,
                    s.name.as_deref().unwrap_or("?"),
                    if s.wake_up { "wakeup" } else { "non-wakeup" },
                    s.reporting_mode
                );
            }
        }
    }
    out.push(']');
    out
}

/// Parses node 39 (`sportify_aod` / `gesture_support`), matching stock
/// `BlackScreenGestureUtil.hasSupportAodMediaGestureConfig`: first comma-separated decimal
/// field must have bit `0x10000` set (macan returns `"65536,"`).
pub fn supports_single_tap_node39(raw: Option<&str>) -> bool {
    let Some(raw) = raw else {
        return false;
    };
    let s = trim_java(raw);
    if s.is_empty() {
        return false;
    }
    let first = match s.find(',') {
        Some(comma) => trim_java(&s[..comma]),
        None => s,
    };
    first
        .parse::<i32>()
        .is_ok_and(|val| (val & NODE39_SINGLE_TAP_BIT) != 0)
}

/// Returns whether AOD single-tap mode (node 21 bit `0x10000`) should be armed.
pub fn is_aod_single_tap_active(
    aod_always_on: bool,
    oem_gesture_bitfield: i32,
    doze_tap_gesture: bool,
    panel_supports_single_tap: bool,
) -> bool {
    if !panel_supports_single_tap {
        return false;
    }
    let stock_aod_tap = aod_always_on && (oem_gesture_bitfield & OEM_AOD_SINGLE_TAP_BIT) != 0;
    stock_aod_tap || doze_tap_gesture
}

/// Updates bit `0x800` of stock `oem_acc_blackscreen_gestrue_enable` without disturbing other bits.
pub fn with_oem_aod_single_tap_bit(current_bitfield: i32, enabled: bool) -> i32 {
    if enabled {
        current_bitfield | OEM_AOD_SINGLE_TAP_BIT
    } else {
        current_bitfield & !OEM_AOD_SINGLE_TAP_BIT
    }
}

/// Returns `true` if node 1 (`double_tap_enable`) should be armed (`"1"`).
pub fn should_arm_gesture_enable(
    double_tap_on: bool,
    aod_single_tap_active: bool,
    drawn_mask: i32,
) -> bool {
    double_tap_on || aod_single_tap_active || (drawn_mask & drawn_gesture::DRAWN_MASK_ALL) != 0
}

/// Computes the combined node 21 bitmask merging SystemUI's bits (`{0x2, 0x10000, 0x800000}`)
/// with `OplusGestureUI`'s drawn-gesture bits (`drawn_mask & DRAWN_MASK_ALL`).
pub fn compute_gesture_mask(
    double_tap_on: bool,
    aod_single_tap_active: bool,
    lockscreen_secure: bool,
    drawn_mask: i32,
) -> i32 {
    let mut mask = if aod_single_tap_active {
        let mut m = MASK_SINGLE_TAP;
        if lockscreen_secure {
            m |= MASK_SWIPE_UP;
        }
        m
    } else if double_tap_on {
        MASK_DOUBLE_TAP
    } else {
        0
    };
    mask |= drawn_mask & drawn_gesture::DRAWN_MASK_ALL;
    mask
}

/// Parsed node 2 (`"type,x0:y0,x1:y1,...,x5:y5,clockwise,device"`) coordinate report.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct GestureEvent {
    /// Gesture type id, or `-1` on null/malformed input.
    pub gesture_type: i32,
    /// First point X coordinate, or `-1` if absent.
    pub x: i32,
    /// First point Y coordinate, or `-1` if absent.
    pub y: i32,
    /// Whether at least one point was parsed.
    pub has_point: bool,
    /// Parsed X coordinates (up to [`MAX_GESTURE_POINTS`]).
    pub points_x: Vec<i32>,
    /// Parsed Y coordinates (up to [`MAX_GESTURE_POINTS`]).
    pub points_y: Vec<i32>,
    /// `1` = clockwise, `0` = counter-clockwise (`O` / heart), `-1` = absent.
    pub clockwise: i32,
    /// Panel device id (`0` = main), `-1` = absent.
    pub device: i32,
}

impl GestureEvent {
    fn invalid() -> Self {
        Self {
            gesture_type: -1,
            x: -1,
            y: -1,
            has_point: false,
            points_x: Vec::new(),
            points_y: Vec::new(),
            clockwise: -1,
            device: -1,
        }
    }

    /// Number of parsed coordinate points.
    pub fn point_count(&self) -> usize {
        self.points_x.len()
    }
}

/// Parses node 2 coordinate output:
/// `"type,x0:y0,x1:y1,x2:y2,x3:y3,x4:y4,x5:y5,clockwise,device"` (or shorter forms).
/// Returns `gesture_type == -1` if `coord` is `None` or malformed.
pub fn parse_gesture_event(coord: Option<&str>) -> GestureEvent {
    let Some(coord) = coord else {
        return GestureEvent::invalid();
    };
    let s = trim_java(coord);
    if s.is_empty() {
        return GestureEvent::invalid();
    }
    // Match Java String.split(",") which discards trailing empty strings.
    let mut parts: Vec<&str> = s.split(',').collect();
    while parts.last().is_some_and(|p| p.is_empty()) {
        parts.pop();
    }
    if parts.is_empty() {
        return GestureEvent::invalid();
    }
    let Ok(gesture_type) = trim_java(parts[0]).parse::<i32>() else {
        return GestureEvent::invalid();
    };

    let mut xs = Vec::with_capacity(MAX_GESTURE_POINTS);
    let mut ys = Vec::with_capacity(MAX_GESTURE_POINTS);
    let mut idx = 1usize;
    while idx < parts.len() && xs.len() < MAX_GESTURE_POINTS {
        let field = trim_java(parts[idx]);
        let Some(colon) = field.find(':') else {
            break;
        };
        let x_res = trim_java(&field[..colon]).parse::<i32>();
        let y_res = trim_java(&field[colon + 1..]).parse::<i32>();
        match (x_res, y_res) {
            (Ok(x), Ok(y)) => {
                xs.push(x);
                ys.push(y);
                idx += 1;
            }
            _ => {
                idx += 1;
                break;
            }
        }
    }

    let mut clockwise = -1;
    let mut device = -1;
    if idx < parts.len() {
        clockwise = trim_java(parts[idx]).parse::<i32>().unwrap_or(-1);
        idx += 1;
    }
    if idx < parts.len() {
        device = trim_java(parts[idx]).parse::<i32>().unwrap_or(-1);
    }

    let has_point = !xs.is_empty();
    let x = if has_point { xs[0] } else { -1 };
    let y = if has_point { ys[0] } else { -1 };
    GestureEvent {
        gesture_type,
        x,
        y,
        has_point,
        points_x: xs,
        points_y: ys,
        clockwise,
        device,
    }
}

/// Result of a single-tap event through stock's software double-tap synthesizer.
#[repr(i32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum TapOutcome {
    /// Dispatch single-tap (pulse AOD) immediately.
    SingleTap = 0,
    /// Synthesized double-tap (wake screen) — second tap within 500 ms and 5 mm.
    DoubleTap = 1,
}

/// Stock `BSGC.onReceiveGesture` double-tap synthesizer for `isDoubleTapCompatible == true`.
#[derive(Clone, Debug)]
pub struct SingleTapSynthesizer {
    same_point_dist_sq: f32,
    has_last: bool,
    last_x: i32,
    last_y: i32,
    last_time_ms: i64,
}

impl SingleTapSynthesizer {
    /// Creates a new synthesizer with the given squared distance threshold (in px^2).
    pub fn new(same_point_distance_square: f32) -> Self {
        let same_point_dist_sq = if same_point_distance_square > 0.0 {
            same_point_distance_square
        } else {
            DEFAULT_SAME_POINT_DISTANCE_SQ
        };
        Self {
            same_point_dist_sq,
            has_last: false,
            last_x: 0,
            last_y: 0,
            last_time_ms: 0,
        }
    }

    /// Processes a single-tap event and returns [`TapOutcome::SingleTap`] or
    /// [`TapOutcome::DoubleTap`].
    pub fn on_single_tap(
        &mut self,
        x: i32,
        y: i32,
        has_point: bool,
        elapsed_realtime_ms: i64,
        double_tap_enabled: bool,
    ) -> TapOutcome {
        if double_tap_enabled && self.has_last {
            let dt = elapsed_realtime_ms.wrapping_sub(self.last_time_ms);
            if (0..=DOUBLE_TAP_WINDOW_MS).contains(&dt)
                && self.is_same_point(self.last_x, self.last_y, x, y, has_point)
            {
                self.has_last = false;
                return TapOutcome::DoubleTap;
            }
        }
        if double_tap_enabled {
            self.has_last = true;
            self.last_x = x;
            self.last_y = y;
            self.last_time_ms = elapsed_realtime_ms;
        } else {
            self.has_last = false;
        }
        TapOutcome::SingleTap
    }

    /// Expires the stored tap if it matches the timestamp of the scheduled timeout.
    pub fn expire(&mut self, scheduled_tap_time_ms: i64) {
        if self.has_last && self.last_time_ms == scheduled_tap_time_ms {
            self.has_last = false;
        }
    }

    /// Clears any stored pending tap.
    pub fn clear(&mut self) {
        self.has_last = false;
    }

    fn is_same_point(&self, x1: i32, y1: i32, x2: i32, y2: i32, has_point: bool) -> bool {
        if !has_point {
            return true;
        }
        let dx = (i64::from(x1) - i64::from(x2)).abs();
        let dy = (i64::from(y1) - i64::from(y2)).abs();
        let dist_sq = (dx as f64) * (dx as f64) + (dy as f64) * (dy as f64);
        dist_sq <= f64::from(self.same_point_dist_sq)
    }
}

// --- W4.7: Lift-to-wake state machine ---

/// Action bitmask bit: cancel pending put-down sleep runnable.
pub const LIFT_FLAG_CANCEL_PUT_DOWN: i32 = 1 << 0;
/// Action bitmask bit: cancel pending unregister-tilt runnable.
pub const LIFT_FLAG_CANCEL_UNREGISTER: i32 = 1 << 1;
/// Action bitmask bit: call `setTiltSensorRegistered(true)`.
pub const LIFT_FLAG_REGISTER_TILT: i32 = 1 << 2;
/// Action bitmask bit: call `setTiltSensorRegistered(false)`.
pub const LIFT_FLAG_UNREGISTER_TILT: i32 = 1 << 3;
/// Action bitmask bit: call `wakeDeviceForLift()`.
pub const LIFT_FLAG_WAKE_DEVICE: i32 = 1 << 4;
/// Action bitmask bit: call `sleepDeviceForPutDown()`.
pub const LIFT_FLAG_SLEEP_DEVICE: i32 = 1 << 5;
/// Action bitmask bit: schedule put-down sleep runnable with 500 ms delay.
pub const LIFT_FLAG_SCHEDULE_PUT_DOWN_500MS: i32 = 1 << 6;
/// Action bitmask bit: schedule unregister-tilt runnable with 4000 ms delay.
pub const LIFT_FLAG_SCHEDULE_UNREGISTER_4000MS: i32 = 1 << 7;
/// Action bitmask bit: schedule unregister-tilt runnable with 0 ms delay.
pub const LIFT_FLAG_SCHEDULE_UNREGISTER_0MS: i32 = 1 << 8;
/// Action bitmask bit: tilt sensor value was recognized (`0.0f` or `1.0f`).
pub const LIFT_FLAG_TILT_RECOGNIZED: i32 = 1 << 9;

/// Side effects emitted by a single [`LiftToWakeStateMachine`] transition.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct LiftActions {
    /// Cancel pending put-down sleep timer.
    pub cancel_put_down: bool,
    /// Cancel pending unregister-tilt timer.
    pub cancel_unregister: bool,
    /// Desired tilt sensor registration change, if any.
    pub set_tilt_registered: Option<bool>,
    /// Wake the device for lift.
    pub wake_device: bool,
    /// Sleep the device for put-down.
    pub sleep_device: bool,
    /// Schedule put-down sleep timer with the given delay (ms).
    pub schedule_put_down_ms: Option<i64>,
    /// Schedule unregister-tilt timer with the given delay (ms).
    pub schedule_unregister_ms: Option<i64>,
    /// For `on_tilt_event`, whether `value` was recognized (`0.0f` or `1.0f`).
    pub tilt_recognized: bool,
}

impl LiftActions {
    /// Encodes this action set as a compact bitmask for JNI transport.
    pub fn to_flags(self) -> i32 {
        let mut flags = 0;
        if self.cancel_put_down {
            flags |= LIFT_FLAG_CANCEL_PUT_DOWN;
        }
        if self.cancel_unregister {
            flags |= LIFT_FLAG_CANCEL_UNREGISTER;
        }
        match self.set_tilt_registered {
            Some(true) => flags |= LIFT_FLAG_REGISTER_TILT,
            Some(false) => flags |= LIFT_FLAG_UNREGISTER_TILT,
            None => {}
        }
        if self.wake_device {
            flags |= LIFT_FLAG_WAKE_DEVICE;
        }
        if self.sleep_device {
            flags |= LIFT_FLAG_SLEEP_DEVICE;
        }
        if self.schedule_put_down_ms.is_some() {
            flags |= LIFT_FLAG_SCHEDULE_PUT_DOWN_500MS;
        }
        if let Some(delay) = self.schedule_unregister_ms {
            if delay > 0 {
                flags |= LIFT_FLAG_SCHEDULE_UNREGISTER_4000MS;
            } else {
                flags |= LIFT_FLAG_SCHEDULE_UNREGISTER_0MS;
            }
        }
        if self.tilt_recognized {
            flags |= LIFT_FLAG_TILT_RECOGNIZED;
        }
        flags
    }
}

/// Pure state machine reproducing stock `OplusGestureUI` `ScreenOffGestureService` lift-to-wake
/// behaviour on macan (where `unload_algorithm.disable` is absent).
#[derive(Clone, Debug)]
pub struct LiftToWakeStateMachine {
    enable_wake_up_arouse: bool,
    screen_on_by_lift_hand: bool,
    has_lift_wake: bool,
    last_lift_wake_ms: i64,
}

impl Default for LiftToWakeStateMachine {
    fn default() -> Self {
        Self::new()
    }
}

impl LiftToWakeStateMachine {
    /// Creates a new lift-to-wake state machine in its stock initial state.
    pub fn new() -> Self {
        Self {
            enable_wake_up_arouse: true,
            screen_on_by_lift_hand: false,
            has_lift_wake: false,
            last_lift_wake_ms: 0,
        }
    }

    /// Stock `l0()`: at startup, register tilt sensor if setting is on and screen is off.
    pub fn on_start(&mut self, setting_enabled: bool, interactive: bool) -> LiftActions {
        let mut actions = LiftActions::default();
        if setting_enabled && !interactive {
            self.enable_wake_up_arouse = true;
            actions.set_tilt_registered = Some(true);
        } else {
            actions.set_tilt_registered = Some(false);
        }
        actions
    }

    /// Stock `ScreenOffGestureService$s.onUserSwitching` (`B()` + `l1()`).
    pub fn on_user_switched(&mut self, setting_enabled: bool, interactive: bool) -> LiftActions {
        let mut actions = LiftActions {
            cancel_put_down: true,
            cancel_unregister: true,
            ..LiftActions::default()
        };
        self.screen_on_by_lift_hand = false;
        if setting_enabled && !interactive {
            self.enable_wake_up_arouse = true;
            actions.set_tilt_registered = Some(true);
        } else {
            actions.set_tilt_registered = Some(false);
        }
        actions
    }

    /// Stock `ScreenOffGestureService$x.onChange()` (`0df66c`): setting toggled.
    pub fn on_setting_changed(&mut self, setting_enabled: bool) -> LiftActions {
        let mut actions = LiftActions::default();
        if setting_enabled {
            self.enable_wake_up_arouse = true;
            actions.cancel_unregister = true;
            actions.set_tilt_registered = Some(true);
        } else {
            actions.cancel_put_down = true;
            actions.cancel_unregister = true;
            self.screen_on_by_lift_hand = false;
            actions.set_tilt_registered = Some(false);
        }
        actions
    }

    /// Stock `z0()`: screen turned off.
    pub fn on_screen_off(&mut self, setting_enabled: bool) -> LiftActions {
        let mut actions = LiftActions {
            cancel_put_down: true,
            cancel_unregister: true,
            ..LiftActions::default()
        };
        self.screen_on_by_lift_hand = false;
        if setting_enabled {
            self.enable_wake_up_arouse = true;
            actions.set_tilt_registered = Some(true);
        } else {
            actions.set_tilt_registered = Some(false);
        }
        actions
    }

    /// Stock `A0()`: screen turned on.
    pub fn on_screen_on(&mut self, setting_enabled: bool, now_ms: i64) -> LiftActions {
        let mut actions = LiftActions::default();
        if !setting_enabled {
            self.screen_on_by_lift_hand = false;
            actions.cancel_put_down = true;
            actions.cancel_unregister = true;
            actions.set_tilt_registered = Some(false);
            return actions;
        }
        if self.screen_on_by_lift_hand {
            self.has_lift_wake = true;
            self.last_lift_wake_ms = now_ms;
            actions.cancel_unregister = true;
            actions.schedule_unregister_ms = Some(LIFT_UNREGISTER_AFTER_WAKE_MS);
        } else if !self.has_lift_wake
            || now_ms.wrapping_sub(self.last_lift_wake_ms) > LIFT_SCREEN_ON_DEBOUNCE_MS
        {
            actions.cancel_put_down = true;
            actions.cancel_unregister = true;
            actions.schedule_unregister_ms = Some(0);
        }
        self.screen_on_by_lift_hand = false;
        actions
    }

    /// Stock `$t.onSensorChanged()`: `values[0] == 0.0f` wakes; `values[0] == 1.0f` schedules
    /// 500 ms put-down sleep. Uses exact `Float.compare` bit semantics (`-0.0f` != `+0.0f`).
    pub fn on_tilt_event(
        &mut self,
        value: f32,
        setting_enabled: bool,
        interactive: bool,
    ) -> LiftActions {
        let mut actions = LiftActions {
            cancel_put_down: true,
            ..LiftActions::default()
        };
        if value.to_bits() == 0.0_f32.to_bits() {
            if self.enable_wake_up_arouse && setting_enabled && !interactive {
                self.screen_on_by_lift_hand = true;
                actions.wake_device = true;
            }
            actions.tilt_recognized = true;
            return actions;
        }
        if value.to_bits() == 1.0_f32.to_bits() {
            if self.enable_wake_up_arouse && setting_enabled && interactive {
                actions.schedule_put_down_ms = Some(LIFT_PUT_DOWN_SLEEP_DELAY_MS);
            }
            actions.tilt_recognized = true;
            return actions;
        }
        actions
    }

    /// Fires when the 500 ms put-down sleep runnable runs.
    pub fn on_put_down_sleep_timeout(
        &self,
        setting_enabled: bool,
        interactive: bool,
        keyguard_locked_and_in_front: bool,
    ) -> LiftActions {
        let mut actions = LiftActions::default();
        if self.enable_wake_up_arouse
            && setting_enabled
            && interactive
            && keyguard_locked_and_in_front
        {
            actions.sleep_device = true;
        }
        actions
    }

    /// Fires when the unregister-tilt runnable runs.
    pub fn on_unregister_tilt_timeout(&self) -> LiftActions {
        LiftActions {
            set_tilt_registered: Some(false),
            ..LiftActions::default()
        }
    }
}

// --- W4.9: Palm over the lock screen turns the screen off ---

/// Stock `StrategyIgnoreSleepKey.updateTouchAvoidNode`: writes `"1"` to node 167
/// (`palm_to_sleep_enable`) iff keyguard is locked AND screen is interactive; else `"0"`.
pub fn palm_to_sleep_node_value(keyguard_locked: bool, interactive: bool) -> &'static str {
    if keyguard_locked && interactive {
        "1"
    } else {
        "0"
    }
}

/// Stock `StrategyIgnoreSleepKey.isKeyguardFocus`: returns `true` iff the focused window
/// package is in `allow_list` (non-null).
pub fn is_palm_sleep_allowed_package<S: AsRef<str>>(
    focused_package: Option<&str>,
    allow_list: Option<&[S]>,
) -> bool {
    let (Some(pkg), Some(list)) = (focused_package, allow_list) else {
        return false;
    };
    list.iter().any(|allowed| allowed.as_ref() == pkg)
}

#[cfg(test)]
mod tests {
    use super::*;

    // --- W4.6 tests ---

    // 1:1 port of GestureLogicTest.node39SingleTapCapability
    #[test]
    fn node39_single_tap_capability() {
        assert!(supports_single_tap_node39(Some("65536,")));
        assert!(supports_single_tap_node39(Some("65536,0\n")));
        assert!(supports_single_tap_node39(Some("65537")));
        assert!(!supports_single_tap_node39(Some("0,")));
        assert!(!supports_single_tap_node39(Some("2,")));
        assert!(!supports_single_tap_node39(Some("")));
        assert!(!supports_single_tap_node39(None));
        assert!(!supports_single_tap_node39(Some("abc,")));
    }

    // 1:1 port of GestureLogicTest.aodSingleTapActiveRulesAndTapToWakeUntouchedByDefault
    #[test]
    fn aod_single_tap_active_rules_and_tap_to_wake_untouched_by_default() {
        // Fresh default: AOD off, DOZE_TAP_SCREEN_GESTURE off -> inactive (TapToWake untouched).
        assert!(!is_aod_single_tap_active(
            false,
            OEM_AOD_SINGLE_TAP_DEFAULT,
            false,
            true
        ));

        // AOD on + stock default oem bitfield (0x800) -> active.
        assert!(is_aod_single_tap_active(
            true,
            OEM_AOD_SINGLE_TAP_DEFAULT,
            false,
            true
        ));

        // AOD on, but user cleared bit 0x800 -> inactive.
        assert!(!is_aod_single_tap_active(true, 0, false, true));

        // AOD off, user enabled DOZE_TAP_SCREEN_GESTURE -> active.
        assert!(is_aod_single_tap_active(false, 0, true, true));

        // Panel lacks node 39 bit 0x10000 -> never active.
        assert!(!is_aod_single_tap_active(
            true,
            OEM_AOD_SINGLE_TAP_DEFAULT,
            true,
            false
        ));
    }

    // 1:1 port of GestureLogicTest.oemBitfieldPreservesOtherBits
    #[test]
    fn oem_bitfield_preserves_other_bits() {
        let other_bits = 0x15;
        let set = with_oem_aod_single_tap_bit(other_bits, true);
        assert_eq!(0x815, set);
        let cleared = with_oem_aod_single_tap_bit(set, false);
        assert_eq!(0x15, cleared);
    }

    // 1:1 port of GestureLogicTest.gestureMaskMatchesStockModes
    #[test]
    fn gesture_mask_matches_stock_modes() {
        // TapToWake only (default when AOD is off): exact 0x2.
        assert_eq!(0x2, compute_gesture_mask(true, false, true, 0));
        assert_eq!(0x2, compute_gesture_mask(true, false, false, 0));
        assert_eq!(0, compute_gesture_mask(false, false, true, 0));

        // AOD single tap active, insecure lockscreen: 0x10000 (0x2 cleared, 0x800000 cleared).
        assert_eq!(0x10000, compute_gesture_mask(true, true, false, 0));
        assert_eq!(0x10000, compute_gesture_mask(false, true, false, 0));

        // AOD single tap active, secure lockscreen: 0x10000 | 0x800000 = 0x810000.
        assert_eq!(0x810000, compute_gesture_mask(true, true, true, 0));
        assert_eq!(0x810000, compute_gesture_mask(false, true, true, 0));
    }

    // 1:1 port of GestureLogicTest.node1EnableRule
    #[test]
    fn node1_enable_rule() {
        assert!(!should_arm_gesture_enable(false, false, 0));
        assert!(should_arm_gesture_enable(true, false, 0));
        assert!(should_arm_gesture_enable(false, true, 0));
        assert!(should_arm_gesture_enable(true, true, 0));
    }

    // 1:1 port of GestureLogicTest.parseNode2Coordinate
    #[test]
    fn parse_node2_coordinate() {
        let e = parse_gesture_event(Some("16,640:1400,0:0,0:0,0:0,0:0,0:0,0,0\n"));
        assert_eq!(16, e.gesture_type);
        assert_eq!(640, e.x);
        assert_eq!(1400, e.y);
        assert!(e.has_point);

        let swipe = parse_gesture_event(Some("23,500:2200,510:1500"));
        assert_eq!(23, swipe.gesture_type);
        assert_eq!(500, swipe.x);
        assert_eq!(2200, swipe.y);
        assert!(swipe.has_point);

        let no_pt = parse_gesture_event(Some("1"));
        assert_eq!(1, no_pt.gesture_type);
        assert!(!no_pt.has_point);

        let bad = parse_gesture_event(Some("notanumber"));
        assert_eq!(-1, bad.gesture_type);
        assert!(!bad.has_point);
    }

    // 1:1 port of GestureLogicTest.singleTapSynthesizesDoubleTapWithin500MsAndDistance
    #[test]
    fn single_tap_synthesizes_double_tap_within_500ms_and_distance() {
        // 5 mm on ~450 dpi screen is ~88.6 px -> dist^2 ~ 7850. Use 10000 (100 px radius).
        let mut synth = SingleTapSynthesizer::new(10000.0);

        // First tap immediately yields SINGLE_TAP.
        assert_eq!(
            TapOutcome::SingleTap,
            synth.on_single_tap(500, 1000, true, 1000, true)
        );

        // Second tap 300 ms later, 50 px away (50^2 = 2500 <= 10000) -> DOUBLE_TAP.
        assert_eq!(
            TapOutcome::DoubleTap,
            synth.on_single_tap(530, 1040, true, 1300, true)
        );

        // State was cleared; third tap starts fresh as SINGLE_TAP.
        assert_eq!(
            TapOutcome::SingleTap,
            synth.on_single_tap(530, 1040, true, 1400, true)
        );

        // Tap >500 ms later -> SINGLE_TAP.
        assert_eq!(
            TapOutcome::SingleTap,
            synth.on_single_tap(530, 1040, true, 1901, true)
        );

        // Tap within 500 ms but >100 px away (150^2 = 22500 > 10000) -> SINGLE_TAP.
        assert_eq!(
            TapOutcome::SingleTap,
            synth.on_single_tap(680, 1040, true, 2100, true)
        );

        // Expiry matching timestamp clears pending tap.
        synth.expire(2100);
        assert_eq!(
            TapOutcome::SingleTap,
            synth.on_single_tap(680, 1040, true, 2200, true)
        );

        // Double tap disabled -> never synthesizes DOUBLE_TAP.
        assert_eq!(
            TapOutcome::SingleTap,
            synth.on_single_tap(680, 1040, true, 2300, false)
        );
    }

    // --- W4.7 tests ---

    #[derive(Clone, Copy, PartialEq, Eq)]
    enum TimerKind {
        PutDownSleep,
        UnregisterTilt,
    }

    struct FakeLiftEnv {
        sm: LiftToWakeStateMachine,
        setting_enabled: bool,
        interactive: bool,
        keyguard_locked_in_front: bool,
        tilt_registered: bool,
        wake_count: i32,
        sleep_count: i32,
        now_ms: i64,
        queue: Vec<(TimerKind, i64)>,
    }

    impl FakeLiftEnv {
        fn new() -> Self {
            Self {
                sm: LiftToWakeStateMachine::new(),
                setting_enabled: false,
                interactive: false,
                keyguard_locked_in_front: false,
                tilt_registered: false,
                wake_count: 0,
                sleep_count: 0,
                now_ms: 10_000,
                queue: Vec::new(),
            }
        }

        fn apply(&mut self, actions: LiftActions) {
            if actions.cancel_put_down {
                self.queue.retain(|(k, _)| *k != TimerKind::PutDownSleep);
            }
            if actions.cancel_unregister {
                self.queue.retain(|(k, _)| *k != TimerKind::UnregisterTilt);
            }
            if let Some(reg) = actions.set_tilt_registered {
                self.tilt_registered = reg;
            }
            if actions.wake_device {
                self.wake_count += 1;
            }
            if actions.sleep_device {
                self.sleep_count += 1;
                self.interactive = false;
            }
            if let Some(delay) = actions.schedule_put_down_ms {
                self.queue
                    .push((TimerKind::PutDownSleep, self.now_ms + delay));
            }
            if let Some(delay) = actions.schedule_unregister_ms {
                self.queue
                    .push((TimerKind::UnregisterTilt, self.now_ms + delay));
            }
        }

        fn on_start(&mut self) {
            let a = self.sm.on_start(self.setting_enabled, self.interactive);
            self.apply(a);
        }

        fn on_user_switched(&mut self) {
            let a = self
                .sm
                .on_user_switched(self.setting_enabled, self.interactive);
            self.apply(a);
        }

        fn on_setting_changed(&mut self) {
            let a = self.sm.on_setting_changed(self.setting_enabled);
            self.apply(a);
        }

        fn on_screen_off(&mut self) {
            let a = self.sm.on_screen_off(self.setting_enabled);
            self.apply(a);
        }

        fn on_screen_on(&mut self) {
            let a = self.sm.on_screen_on(self.setting_enabled, self.now_ms);
            self.apply(a);
        }

        fn on_tilt_event(&mut self, value: f32) -> bool {
            let a = self
                .sm
                .on_tilt_event(value, self.setting_enabled, self.interactive);
            self.apply(a);
            a.tilt_recognized
        }

        fn advance_ms(&mut self, delta: i64) {
            self.now_ms += delta;
            loop {
                let mut best_pos: Option<usize> = None;
                for (i, &(_, run_at)) in self.queue.iter().enumerate() {
                    if run_at <= self.now_ms && best_pos.is_none_or(|b| run_at < self.queue[b].1) {
                        best_pos = Some(i);
                    }
                }
                let Some(pos) = best_pos else {
                    break;
                };
                let (kind, _) = self.queue.remove(pos);
                let actions = match kind {
                    TimerKind::PutDownSleep => self.sm.on_put_down_sleep_timeout(
                        self.setting_enabled,
                        self.interactive,
                        self.keyguard_locked_in_front,
                    ),
                    TimerKind::UnregisterTilt => self.sm.on_unregister_tilt_timeout(),
                };
                self.apply(actions);
            }
        }
    }

    // 1:1 port of GestureLogicTest.liftToWakeFullLifecycleAndPutDownSleep
    #[test]
    fn lift_to_wake_full_lifecycle_and_put_down_sleep() {
        let mut env = FakeLiftEnv::new();

        // Default setting off -> not registered.
        env.setting_enabled = false;
        env.interactive = false;
        env.on_start();
        assert!(!env.tilt_registered);

        // Turn setting on while screen off -> registers tilt sensor.
        env.setting_enabled = true;
        env.on_setting_changed();
        assert!(env.tilt_registered);

        // Lift event (0.0f) -> wakes device.
        assert!(env.on_tilt_event(0.0));
        assert_eq!(1, env.wake_count);
        env.interactive = true;
        env.keyguard_locked_in_front = true;
        env.on_screen_on();

        // Tilt sensor MUST stay registered for 4000 ms after lift wake!
        assert!(env.tilt_registered);

        // Duplicate screen-on within 750 ms must not cancel the 4000 ms window.
        env.advance_ms(200);
        env.on_screen_on();
        assert!(env.tilt_registered);

        // Put down (1.0f) at t+1000 ms -> sleeps 500 ms later while still on lockscreen.
        env.advance_ms(800);
        assert!(env.on_tilt_event(1.0));
        env.advance_ms(499);
        assert_eq!(0, env.sleep_count);
        env.advance_ms(1);
        assert_eq!(1, env.sleep_count);
        assert!(!env.interactive);

        // Next screen-off re-arms tilt sensor cleanly.
        env.on_screen_off();
        assert!(env.tilt_registered);

        // Lift again, then user unlocks before 500 ms put-down -> must NOT sleep.
        assert!(env.on_tilt_event(0.0));
        assert_eq!(2, env.wake_count);
        env.interactive = true;
        env.keyguard_locked_in_front = false;
        env.on_screen_on();
        assert!(env.on_tilt_event(1.0));
        env.advance_ms(600);
        assert_eq!(1, env.sleep_count);

        // After 4000 ms total since lift wake, tilt sensor unregisters.
        env.advance_ms(3500);
        assert!(!env.tilt_registered);

        // Non-lift wake (e.g. power button) unregisters immediately after >750 ms.
        env.interactive = false;
        env.on_screen_off();
        assert!(env.tilt_registered);
        env.advance_ms(1000);
        env.interactive = true;
        env.on_screen_on();
        env.advance_ms(0);
        assert!(!env.tilt_registered);

        // Unknown value returns false.
        assert!(!env.on_tilt_event(2.0));
    }

    // 1:1 port of GestureLogicTest.liftToWakePutDownCancelledByLiftOrDisable
    #[test]
    fn lift_to_wake_put_down_cancelled_by_lift_or_disable() {
        let mut env = FakeLiftEnv::new();
        env.setting_enabled = true;
        env.interactive = false;
        env.on_start();
        env.on_tilt_event(0.0);
        env.interactive = true;
        env.keyguard_locked_in_front = true;
        env.on_screen_on();

        // Put down, then lifted back up at 300 ms -> put-down sleep cancelled.
        env.on_tilt_event(1.0);
        env.advance_ms(300);
        env.on_tilt_event(0.0);
        env.advance_ms(500);
        assert_eq!(0, env.sleep_count);

        // Put down, then setting disabled at 200 ms -> cancelled & unregistered.
        env.on_tilt_event(1.0);
        env.advance_ms(200);
        env.setting_enabled = false;
        env.on_setting_changed();
        assert!(!env.tilt_registered);
        env.advance_ms(500);
        assert_eq!(0, env.sleep_count);
    }

    // 1:1 port of GestureLogicTest.liftToWakeNonLiftScreenOnBeforeFirstLiftUnregistersImmediately
    #[test]
    fn lift_to_wake_non_lift_screen_on_before_first_lift_unregisters_immediately() {
        let mut env = FakeLiftEnv::new();
        env.now_ms = 100; // Early monotonic clock (< 750 ms debounce).
        env.setting_enabled = true;
        env.interactive = false;
        env.on_start();
        assert!(env.tilt_registered);

        env.interactive = true;
        env.on_screen_on();
        env.advance_ms(0);
        assert!(!env.tilt_registered);
    }

    // 1:1 port of GestureLogicTest.liftToWakeRegistersImmediatelyWhenEnabledWhileInteractive
    #[test]
    fn lift_to_wake_registers_immediately_when_enabled_while_interactive() {
        let mut env = FakeLiftEnv::new();

        // User enables "Raise to wake" in Settings while screen is ON (stock $x.onChange).
        env.interactive = true;
        env.setting_enabled = true;
        env.on_setting_changed();
        assert!(env.tilt_registered);

        // Lift event while already interactive must not trigger wake or set lift-wake flag.
        assert!(env.on_tilt_event(0.0));
        assert_eq!(0, env.wake_count);

        // Put down while unlocked (keyguard not locked) must not sleep.
        env.keyguard_locked_in_front = false;
        assert!(env.on_tilt_event(1.0));
        env.advance_ms(600);
        assert_eq!(0, env.sleep_count);

        // Screen off keeps tilt sensor armed; lift wakes device.
        env.interactive = false;
        env.on_screen_off();
        assert!(env.tilt_registered);
        assert!(env.on_tilt_event(0.0));
        assert_eq!(1, env.wake_count);
    }

    // 1:1 port of GestureLogicTest.liftToWakeUserSwitchMatchesStockL1SyncWithScreenState
    #[test]
    fn lift_to_wake_user_switch_matches_stock_l1_sync_with_screen_state() {
        let mut env = FakeLiftEnv::new();

        // User switch while screen is ON with setting enabled: explicitly unregisters.
        env.interactive = true;
        env.setting_enabled = true;
        env.on_setting_changed();
        assert!(env.tilt_registered);

        env.on_user_switched();
        assert!(!env.tilt_registered);

        // Subsequent screen-off arms the tilt sensor for the newly active user.
        env.interactive = false;
        env.on_screen_off();
        assert!(env.tilt_registered);

        // User switch while screen is OFF to a user with setting disabled -> unregisters.
        env.setting_enabled = false;
        env.on_user_switched();
        assert!(!env.tilt_registered);

        // User switch while screen is OFF to a user with setting enabled -> registers.
        env.setting_enabled = true;
        env.on_user_switched();
        assert!(env.tilt_registered);

        // User switch while screen is ON during 4 s post-lift window cancels pending put-down
        // sleep and unregisters immediately (matching stock $s.B() + l1()).
        assert!(env.on_tilt_event(0.0));
        env.interactive = true;
        env.keyguard_locked_in_front = true;
        env.on_screen_on();
        assert!(env.tilt_registered);
        assert!(env.on_tilt_event(1.0));
        env.on_user_switched();
        assert!(!env.tilt_registered);
        env.advance_ms(1000);
        assert_eq!(0, env.sleep_count);
    }

    // 1:1 port of GestureLogicTest.liftToWakePutDownWhileScreenOffDoesNotSleepLaterPowerButtonWake
    #[test]
    fn lift_to_wake_put_down_while_screen_off_does_not_sleep_later_power_button_wake() {
        let mut env = FakeLiftEnv::new();
        env.setting_enabled = true;
        env.interactive = false;
        env.on_start();
        assert!(env.tilt_registered);

        // Put-down event while screen is already off must not schedule a sleep timer.
        assert!(env.on_tilt_event(1.0));
        env.interactive = true;
        env.keyguard_locked_in_front = true;
        env.on_screen_on();
        env.advance_ms(600);
        assert_eq!(0, env.sleep_count);
        assert!(!env.tilt_registered);
    }

    // 1:1 port of GestureLogicTest.shouldReprobeTiltSensorTriggersOnMissingOrNonWakeupCache
    #[test]
    fn should_reprobe_tilt_sensor_triggers_on_missing_or_non_wakeup_cache() {
        assert!(should_reprobe_tilt_sensor(false, false));
        assert!(should_reprobe_tilt_sensor(true, false));
        assert!(!should_reprobe_tilt_sensor(true, true));
    }

    // 1:1 port of GestureLogicTest.selectTiltSensorPriorityAndFallbacks
    #[test]
    fn select_tilt_sensor_priority_and_fallbacks() {
        let accel = Some(TiltSensorInfo::new(
            1,
            Some("android.sensor.accelerometer"),
            Some("lsm6dsv Accelerometer"),
            false,
            0,
        ));
        let one_shot_pickup = Some(TiltSensorInfo::new(
            25,
            Some("android.sensor.pick_up_gesture"),
            Some("pickup"),
            true,
            SENSOR_REPORTING_MODE_ONE_SHOT,
        ));
        let wrist_tilt = Some(TiltSensorInfo::new(
            26,
            Some("android.sensor.wrist_tilt_gesture"),
            Some("wrist_tilt"),
            true,
            3,
        ));
        let non_wake_tilt_22 = Some(TiltSensorInfo::new(
            22,
            Some("android.sensor.tilt_detector"),
            Some("tilt_nonwake"),
            false,
            3,
        ));
        let wake_oplus_65611 = Some(TiltSensorInfo::new(
            65611,
            Some("oplus.sensor.pickup"),
            Some("oplus_pickup"),
            true,
            3,
        ));
        let wake_tilt_22 = Some(TiltSensorInfo::new(
            22,
            Some("android.sensor.tilt_detector"),
            Some("pick_up_motion"),
            true,
            3,
        ));
        let non_wake_oplus_65611 = Some(TiltSensorInfo::new(
            65611,
            Some("oplus.sensor.pickup"),
            Some("oplus_pickup_nw"),
            false,
            3,
        ));
        let by_string_type = Some(TiltSensorInfo::new(
            33171099,
            Some("android.sensor.tilt_detector"),
            Some("custom_sensor"),
            true,
            3,
        ));
        let by_name = Some(TiltSensorInfo::new(
            33171098,
            Some("qti.sensor.custom"),
            Some("oplus_pick_up_motion"),
            false,
            1,
        ));

        // Prefers wakeup type 22 over wakeup 65611 and non-wakeup 22.
        assert_eq!(
            5,
            select_tilt_sensor(Some(&[
                accel.clone(),
                one_shot_pickup.clone(),
                wrist_tilt.clone(),
                non_wake_tilt_22.clone(),
                wake_oplus_65611.clone(),
                wake_tilt_22,
            ]))
        );

        // Prefers wakeup 65611 over non-wakeup 22.
        assert_eq!(
            2,
            select_tilt_sensor(Some(&[
                accel.clone(),
                non_wake_tilt_22.clone(),
                wake_oplus_65611
            ]))
        );

        // Falls back to non-wakeup type 22 when no wakeup 22/65611 exists.
        assert_eq!(
            1,
            select_tilt_sensor(Some(&[
                accel.clone(),
                non_wake_tilt_22,
                non_wake_oplus_65611.clone(),
            ]))
        );

        // Falls back to non-wakeup 65611 over string-type match.
        assert_eq!(
            1,
            select_tilt_sensor(Some(&[
                accel.clone(),
                non_wake_oplus_65611,
                by_string_type.clone()
            ]))
        );

        // Falls back to android.sensor.tilt_detector stringType over name match.
        assert_eq!(
            1,
            select_tilt_sensor(Some(&[accel.clone(), by_string_type, by_name.clone()]))
        );

        // Falls back to pickup/tilt name match (excluding one-shot and wrist_tilt).
        assert_eq!(
            3,
            select_tilt_sensor(Some(&[
                accel.clone(),
                one_shot_pickup.clone(),
                wrist_tilt.clone(),
                by_name,
            ]))
        );

        // Never selects one-shot sensors or wrist_tilt.
        assert_eq!(
            -1,
            select_tilt_sensor(Some(&[accel, one_shot_pickup, wrist_tilt]))
        );
        assert_eq!(-1, select_tilt_sensor(Some(&[])));
        assert_eq!(-1, select_tilt_sensor(None));
    }

    // 1:1 port of GestureLogicTest.formatSensorSummaryProducesSingleLine
    #[test]
    fn format_sensor_summary_produces_single_line() {
        assert_eq!("sensors(0)=[]", format_sensor_summary(Some(&[])));
        let summary = format_sensor_summary(Some(&[
            Some(TiltSensorInfo::new(
                1,
                Some("android.sensor.accelerometer"),
                Some("lsm6dsv"),
                false,
                0,
            )),
            Some(TiltSensorInfo::new(
                22,
                Some("android.sensor.tilt_detector"),
                Some("pick_up_motion"),
                true,
                3,
            )),
        ]));
        assert_eq!(
            "sensors(2)=[1:lsm6dsv:non-wakeup:m0, 22:pick_up_motion:wakeup:m3]",
            summary
        );
        assert!(!summary.contains('\n'));
    }

    // --- W4.9 tests ---

    // 1:1 port of GestureLogicTest.palmToSleepNodeValueAndAllowList
    #[test]
    fn palm_to_sleep_node_value_and_allow_list() {
        assert_eq!("1", palm_to_sleep_node_value(true, true));
        assert_eq!("0", palm_to_sleep_node_value(true, false));
        assert_eq!("0", palm_to_sleep_node_value(false, true));
        assert_eq!("0", palm_to_sleep_node_value(false, false));

        let allowed = [
            "com.android.systemui",
            "com.heytap.pictorial",
            "com.oplus.camera",
            "com.oplus.secondaryhome",
            "android.server.wm.app",
            "com.android.camera2",
        ];
        assert!(is_palm_sleep_allowed_package(
            Some("com.android.systemui"),
            Some(&allowed)
        ));
        assert!(is_palm_sleep_allowed_package(
            Some("com.android.camera2"),
            Some(&allowed)
        ));
        assert!(!is_palm_sleep_allowed_package(
            Some("com.android.launcher3"),
            Some(&allowed)
        ));
        assert!(!is_palm_sleep_allowed_package(None, Some(&allowed)));
    }

    #[test]
    fn gesture_edge_cases_match_java_semantics() {
        // Negative zero does NOT match Float.compare(value, 0.0f) == 0.
        let mut sm = LiftToWakeStateMachine::new();
        assert!(!sm.on_tilt_event(-0.0, true, false).tilt_recognized);

        // Malformed x:y field skips that field before parsing clockwise/device.
        let ev = parse_gesture_event(Some("6,10:20,bad:pt,1,0"));
        assert_eq!(6, ev.gesture_type);
        assert_eq!(1, ev.point_count());
        assert_eq!(1, ev.clockwise);
        assert_eq!(0, ev.device);

        // Null/non-positive threshold falls back to DEFAULT_SAME_POINT_DISTANCE_SQ (1000.0).
        let mut synth = SingleTapSynthesizer::new(0.0);
        assert_eq!(
            TapOutcome::SingleTap,
            synth.on_single_tap(0, 0, true, 100, true)
        );
        assert_eq!(
            TapOutcome::DoubleTap,
            synth.on_single_tap(30, 10, true, 200, true)
        );
        synth.clear();

        // Format summary handles None slot and None name.
        let summary = format_sensor_summary(Some(&[
            None,
            Some(TiltSensorInfo::new(9, None, None, false, 1)),
        ]));
        assert_eq!("sensors(2)=[null, 9:?:non-wakeup:m1]", summary);
    }
}

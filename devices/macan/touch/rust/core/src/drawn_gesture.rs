// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Pure logic for stock OnePlus screen-off drawn gestures on macan (W4.5).
//!
//! Ported 1:1 from `DrawnGestureLogic.java`. Covers node 21 bitmask calculation, action
//! encoding/decoding for customizable gestures (`^`, `M`, `W`), wake/keyguard/deferral policies,
//! active-music gating, and flashlight strength validation
//! (`review/drawn-gestures-spec-2026-12-14.md`).

use std::fmt;

use crate::trim_java;

// --- Stock node 2 gesture type IDs (da.b.e / syna_get_gesture) ---

/// V (`UP_VEE`, tip down) -> toggle flashlight.
pub const TYPE_V: i32 = 2;
/// `^` (`DOWN_VEE`, tip up) -> customizable gesture.
pub const TYPE_UP_V: i32 = 3;
/// `>` (`LEFT_VEE`, tip right, "Right arrow") -> next track (`KEYCODE_MEDIA_NEXT`).
pub const TYPE_RIGHT_ARROW: i32 = 4;
/// `<` (`RIGHT_VEE`, tip left, "Left arrow") -> previous track (`KEYCODE_MEDIA_PREVIOUS`).
pub const TYPE_LEFT_ARROW: i32 = 5;
/// O (`CIRCLE`) -> open camera.
pub const TYPE_O: i32 = 6;
/// `||` (`DOUBLE_SWIP`, two-finger vertical swipe) -> play/pause (`KEYCODE_MEDIA_PLAY_PAUSE`).
pub const TYPE_DOUBLE_SWIPE: i32 = 7;
/// M -> customizable gesture.
pub const TYPE_M: i32 = 12;
/// W -> customizable gesture.
pub const TYPE_W: i32 = 13;
/// Heart (`com.oplus.cupid`, absent on macan; constant documented for completeness).
pub const TYPE_HEART: i32 = 17;
/// Note (stylus screen-off note, unsupported on macan / dropped by `libs3910.so`).
pub const TYPE_NOTE: i32 = 18;

// --- Stock node 21 bitmask bits (1 << type) ---

/// Node 21 bit for V gesture (`0x0004`).
pub const MASK_V: i32 = 1 << TYPE_V;
/// Node 21 bit for `^` gesture (`0x0008`).
pub const MASK_UP_V: i32 = 1 << TYPE_UP_V;
/// Node 21 bit for `>` gesture (`0x0010`).
pub const MASK_RIGHT_ARROW: i32 = 1 << TYPE_RIGHT_ARROW;
/// Node 21 bit for `<` gesture (`0x0020`).
pub const MASK_LEFT_ARROW: i32 = 1 << TYPE_LEFT_ARROW;
/// Node 21 bit for O gesture (`0x0040`).
pub const MASK_O: i32 = 1 << TYPE_O;
/// Node 21 bit for `||` gesture (`0x0080`).
pub const MASK_DOUBLE_SWIPE: i32 = 1 << TYPE_DOUBLE_SWIPE;
/// Combined music-control bitmask (`||`, `<`, `>`) = `0xB0` (`176`).
pub const MASK_MUSIC: i32 = MASK_RIGHT_ARROW | MASK_LEFT_ARROW | MASK_DOUBLE_SWIPE;
/// Node 21 bit for M gesture (`0x1000`).
pub const MASK_M: i32 = 1 << TYPE_M;
/// Node 21 bit for W gesture (`0x2000`).
pub const MASK_W: i32 = 1 << TYPE_W;
/// All drawn-gesture bits managed on macan (strictly disjoint from SystemUI `0x810002`).
pub const DRAWN_MASK_ALL: i32 = MASK_V | MASK_UP_V | MASK_MUSIC | MASK_O | MASK_M | MASK_W;

/// Stock `ScreenOffGestureService$v` delay (ms) after `USER_PRESENT` before running deferred
/// action.
pub const USER_PRESENT_DELAY_MS: i64 = 100;

/// Stock `SpecialAction.m()` delay (ms) when toggling torch while camera is top activity.
pub const CAMERA_TOP_TORCH_DELAY_MS: i64 = 1_000;

/// Stock wake reason string passed to `PowerManager.wakeUp` (`ScreenOffGestureService.A1`).
pub const WAKE_REASON_BLACK_GESTURE: &str = "blackGestureWake";

const PREFIX_UNLOCK: &str = "unlock";
const PREFIX_APP: &str = "app:";
const PREFIX_CALL: &str = "call:";

/// Kind of drawn-gesture action; ordinal matches Java `ActionKind`.
#[repr(i32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub enum ActionKind {
    /// No action / unbound.
    None = 0,
    /// Open camera.
    Camera = 1,
    /// Toggle flashlight.
    Flashlight = 2,
    /// Play/pause media.
    MusicPlayPause = 3,
    /// Next media track.
    MusicNext = 4,
    /// Previous media track.
    MusicPrevious = 5,
    /// Wake and dismiss keyguard.
    Unlock = 6,
    /// Place a phone call.
    Call = 7,
    /// Launch a specific app activity.
    OpenApp = 8,
}

impl ActionKind {
    /// Converts a Java enum ordinal to an [`ActionKind`], defaulting unknown values to `None`.
    pub fn from_ordinal(ordinal: i32) -> Self {
        match ordinal {
            1 => Self::Camera,
            2 => Self::Flashlight,
            3 => Self::MusicPlayPause,
            4 => Self::MusicNext,
            5 => Self::MusicPrevious,
            6 => Self::Unlock,
            7 => Self::Call,
            8 => Self::OpenApp,
            _ => Self::None,
        }
    }

    /// Returns the Java enum constant name (matching `ActionKind.toString()`).
    pub fn java_name(self) -> &'static str {
        match self {
            Self::None => "NONE",
            Self::Camera => "CAMERA",
            Self::Flashlight => "FLASHLIGHT",
            Self::MusicPlayPause => "MUSIC_PLAY_PAUSE",
            Self::MusicNext => "MUSIC_NEXT",
            Self::MusicPrevious => "MUSIC_PREVIOUS",
            Self::Unlock => "UNLOCK",
            Self::Call => "CALL",
            Self::OpenApp => "OPEN_APP",
        }
    }
}

/// Immutable description of a drawn-gesture action.
#[derive(Clone, Debug, PartialEq, Eq, Hash)]
pub struct ActionSpec {
    /// Action kind.
    pub kind: ActionKind,
    /// Package name for `OpenApp`, display name for `Call`, else `""`.
    pub arg1: String,
    /// Activity class name for `OpenApp`, phone number for `Call`, else `""`.
    pub arg2: String,
}

impl ActionSpec {
    /// Constructs a new `ActionSpec` with explicit fields (normalizing `None` args to `""`).
    pub fn new(kind: ActionKind, arg1: Option<&str>, arg2: Option<&str>) -> Self {
        Self {
            kind,
            arg1: arg1.unwrap_or("").to_owned(),
            arg2: arg2.unwrap_or("").to_owned(),
        }
    }

    /// `ActionSpec.NONE`.
    pub fn none() -> Self {
        Self::new(ActionKind::None, None, None)
    }

    /// `ActionSpec.CAMERA`.
    pub fn camera() -> Self {
        Self::new(ActionKind::Camera, None, None)
    }

    /// `ActionSpec.FLASHLIGHT`.
    pub fn flashlight() -> Self {
        Self::new(ActionKind::Flashlight, None, None)
    }

    /// `ActionSpec.MUSIC_PLAY_PAUSE`.
    pub fn music_play_pause() -> Self {
        Self::new(ActionKind::MusicPlayPause, None, None)
    }

    /// `ActionSpec.MUSIC_NEXT`.
    pub fn music_next() -> Self {
        Self::new(ActionKind::MusicNext, None, None)
    }

    /// `ActionSpec.MUSIC_PREVIOUS`.
    pub fn music_previous() -> Self {
        Self::new(ActionKind::MusicPrevious, None, None)
    }

    /// `ActionSpec.UNLOCK`.
    pub fn unlock() -> Self {
        Self::new(ActionKind::Unlock, None, None)
    }

    /// Constructs an `OpenApp` spec, or `NONE` if either package or class name is blank/null.
    pub fn open_app(package_name: Option<&str>, class_name: Option<&str>) -> Self {
        let Some(pkg) = package_name.map(trim_java).filter(|s| !s.is_empty()) else {
            return Self::none();
        };
        let Some(cls) = class_name.map(trim_java).filter(|s| !s.is_empty()) else {
            return Self::none();
        };
        Self {
            kind: ActionKind::OpenApp,
            arg1: pkg.to_owned(),
            arg2: cls.to_owned(),
        }
    }

    /// Constructs a `Call` spec, or `NONE` if `phone_number` is blank/null.
    pub fn call(display_name: Option<&str>, phone_number: Option<&str>) -> Self {
        let Some(num_raw) = phone_number else {
            return Self::none();
        };
        if trim_java(num_raw).is_empty() {
            return Self::none();
        }
        let clean_name = match display_name {
            None => String::new(),
            Some(n) => {
                let replaced = n.replace('\t', " ");
                trim_java(&replaced).to_owned()
            }
        };
        let num_replaced = num_raw.replace('\t', " ");
        let clean_num = trim_java(&num_replaced).to_owned();
        Self {
            kind: ActionKind::Call,
            arg1: clean_name,
            arg2: clean_num,
        }
    }

    /// Returns `true` if this action is bound and executable.
    pub fn is_bound(&self) -> bool {
        match self.kind {
            ActionKind::None => false,
            ActionKind::OpenApp => !self.arg1.is_empty() && !self.arg2.is_empty(),
            ActionKind::Call => !self.arg2.is_empty(),
            _ => true,
        }
    }

    /// Whether executing this action should wake the screen first.
    pub fn requires_wake_up(&self) -> bool {
        matches!(
            self.kind,
            ActionKind::Camera | ActionKind::Unlock | ActionKind::Call | ActionKind::OpenApp
        )
    }

    /// Whether keyguard dismissal should be requested (stock `!K0 + m0`).
    pub fn requires_dismiss_keyguard(&self, keyguard_secure: bool) -> bool {
        match self.kind {
            ActionKind::Unlock | ActionKind::Call | ActionKind::OpenApp => true,
            ActionKind::Camera => !keyguard_secure,
            _ => false,
        }
    }

    /// Whether execution must wait for `USER_PRESENT` (+100 ms) when keyguard is secure and
    /// locked (stock `CallAction` / `OpenAppAction`).
    pub fn defers_while_keyguard_secure_locked(&self) -> bool {
        matches!(self.kind, ActionKind::Call | ActionKind::OpenApp)
    }

    /// Whether the gesture is ignored when no audio is actively playing (stock `H0`: applies
    /// to next/previous track, NOT play/pause).
    pub fn requires_active_music(&self) -> bool {
        matches!(self.kind, ActionKind::MusicNext | ActionKind::MusicPrevious)
    }
}

impl fmt::Display for ActionSpec {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        if self.arg1.is_empty() && self.arg2.is_empty() {
            f.write_str(self.kind.java_name())
        } else {
            write!(f, "{}({},{})", self.kind.java_name(), self.arg1, self.arg2)
        }
    }
}

/// Encodes a customizable action (`NONE`, `UNLOCK`, `CALL`, `OPEN_APP`) for `Settings.Secure`
/// storage.
pub fn encode_custom_action(spec: Option<&ActionSpec>) -> String {
    let Some(spec) = spec else {
        return String::new();
    };
    if !spec.is_bound() {
        return String::new();
    }
    match spec.kind {
        ActionKind::Unlock => PREFIX_UNLOCK.to_owned(),
        ActionKind::OpenApp => format!("{PREFIX_APP}{}/{}", spec.arg1, spec.arg2),
        ActionKind::Call => format!("{PREFIX_CALL}{}\t{}", spec.arg2, spec.arg1),
        _ => String::new(),
    }
}

/// Decodes a customizable action string from `Settings.Secure`; invalid strings return `NONE`.
pub fn decode_custom_action(raw: Option<&str>) -> ActionSpec {
    let Some(raw) = raw else {
        return ActionSpec::none();
    };
    let s = trim_java(raw);
    if s.is_empty() {
        return ActionSpec::none();
    }
    if s == PREFIX_UNLOCK {
        return ActionSpec::unlock();
    }
    if let Some(rest) = s.strip_prefix(PREFIX_APP) {
        let Some(slash) = rest.find('/') else {
            return ActionSpec::none();
        };
        if slash == 0 || slash >= rest.len() - 1 {
            return ActionSpec::none();
        }
        let pkg = &rest[..slash];
        let cls_raw = &rest[slash + 1..];
        let cls = if cls_raw.starts_with('.') {
            format!("{pkg}{cls_raw}")
        } else {
            cls_raw.to_owned()
        };
        return ActionSpec::open_app(Some(pkg), Some(&cls));
    }
    if let Some(rest) = s.strip_prefix(PREFIX_CALL) {
        return match rest.find('\t') {
            None => ActionSpec::call(Some(""), Some(rest)),
            Some(tab) => ActionSpec::call(Some(&rest[tab + 1..]), Some(&rest[..tab])),
        };
    }
    ActionSpec::none()
}

/// Snapshot of all drawn-gesture switches and customizable bindings.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct GestureConfig {
    /// Master switch (`openType && openTypeUx`).
    pub master_enabled: bool,
    /// O -> Camera enabled.
    pub o_enabled: bool,
    /// V -> Flashlight enabled.
    pub v_enabled: bool,
    /// Music controls (`||`, `<`, `>`) enabled.
    pub music_enabled: bool,
    /// `^` custom gesture enabled.
    pub up_v_enabled: bool,
    /// `^` bound action.
    pub up_v_action: ActionSpec,
    /// `M` custom gesture enabled.
    pub m_enabled: bool,
    /// `M` bound action.
    pub m_action: ActionSpec,
    /// `W` custom gesture enabled.
    pub w_enabled: bool,
    /// `W` bound action.
    pub w_action: ActionSpec,
}

impl GestureConfig {
    /// Returns the node 21 drawn-gesture bitmask (`0` if master is off or all gestures off).
    pub fn compute_drawn_mask(&self) -> i32 {
        if !self.master_enabled {
            return 0;
        }
        let mut mask = 0;
        if self.o_enabled {
            mask |= MASK_O;
        }
        if self.v_enabled {
            mask |= MASK_V;
        }
        if self.music_enabled {
            mask |= MASK_MUSIC;
        }
        if self.up_v_enabled && self.up_v_action.is_bound() {
            mask |= MASK_UP_V;
        }
        if self.m_enabled && self.m_action.is_bound() {
            mask |= MASK_M;
        }
        if self.w_enabled && self.w_action.is_bound() {
            mask |= MASK_W;
        }
        mask
    }

    /// Resolves the action to execute for a node 2 gesture type, or `ActionSpec::none()`.
    pub fn resolve_action(&self, gesture_type: i32) -> ActionSpec {
        if !self.master_enabled {
            return ActionSpec::none();
        }
        match gesture_type {
            TYPE_O => {
                if self.o_enabled {
                    ActionSpec::camera()
                } else {
                    ActionSpec::none()
                }
            }
            TYPE_V => {
                if self.v_enabled {
                    ActionSpec::flashlight()
                } else {
                    ActionSpec::none()
                }
            }
            TYPE_DOUBLE_SWIPE => {
                if self.music_enabled {
                    ActionSpec::music_play_pause()
                } else {
                    ActionSpec::none()
                }
            }
            TYPE_RIGHT_ARROW => {
                if self.music_enabled {
                    ActionSpec::music_next()
                } else {
                    ActionSpec::none()
                }
            }
            TYPE_LEFT_ARROW => {
                if self.music_enabled {
                    ActionSpec::music_previous()
                } else {
                    ActionSpec::none()
                }
            }
            TYPE_UP_V => {
                if self.up_v_enabled && self.up_v_action.is_bound() {
                    self.up_v_action.clone()
                } else {
                    ActionSpec::none()
                }
            }
            TYPE_M => {
                if self.m_enabled && self.m_action.is_bound() {
                    self.m_action.clone()
                } else {
                    ActionSpec::none()
                }
            }
            TYPE_W => {
                if self.w_enabled && self.w_action.is_bound() {
                    self.w_action.clone()
                } else {
                    ActionSpec::none()
                }
            }
            _ => ActionSpec::none(),
        }
    }

    /// Returns `true` if one of the OTHER custom gestures (`3`, `12`, `13`) is currently enabled
    /// and bound to `UNLOCK`.
    pub fn is_unlock_used_by_other(&self, custom_type: i32) -> bool {
        if custom_type != TYPE_UP_V
            && self.up_v_enabled
            && self.up_v_action.kind == ActionKind::Unlock
        {
            return true;
        }
        if custom_type != TYPE_M && self.m_enabled && self.m_action.kind == ActionKind::Unlock {
            return true;
        }
        if custom_type != TYPE_W && self.w_enabled && self.w_action.kind == ActionKind::Unlock {
            return true;
        }
        false
    }
}

/// Returns `true` if `gesture_type` is one of the macan drawn gestures (`2,3,4,5,6,7,12,13`).
pub fn is_drawn_gesture_type(gesture_type: i32) -> bool {
    matches!(
        gesture_type,
        TYPE_V
            | TYPE_UP_V
            | TYPE_RIGHT_ARROW
            | TYPE_LEFT_ARROW
            | TYPE_O
            | TYPE_DOUBLE_SWIPE
            | TYPE_M
            | TYPE_W
    )
}

/// Validates a persisted flashlight strength level (`Settings.Secure.flashlight_strength_level`)
/// against the HAL's `1..=max_level` range, falling back to `default_level` (clamped to
/// `1..=max_level`).
pub fn validate_torch_strength_level(saved_level: i32, default_level: i32, max_level: i32) -> i32 {
    if max_level <= 1 {
        return 1;
    }
    if (1..=max_level).contains(&saved_level) {
        return saved_level;
    }
    if (1..=max_level).contains(&default_level) {
        return default_level;
    }
    1
}

/// Returns `true` when `VibeOSMacanCharging` / `TorchHeat` has activated hard thermal flashlight
/// protection (`oplus_settings_hightemp_protect == 1` or `flashlight_hide_icon == 1` on user 0).
pub fn is_torch_blocked_by_high_temp(high_temp_protect: i32, flashlight_hide_icon: i32) -> bool {
    high_temp_protect == 1 || flashlight_hide_icon == 1
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::gesture;

    fn empty_config(master: bool) -> GestureConfig {
        GestureConfig {
            master_enabled: master,
            o_enabled: false,
            v_enabled: false,
            music_enabled: false,
            up_v_enabled: false,
            up_v_action: ActionSpec::none(),
            m_enabled: false,
            m_action: ActionSpec::none(),
            w_enabled: false,
            w_action: ActionSpec::none(),
        }
    }

    // 1:1 port of DrawnGestureLogicTest.node21BitsMatchStockExactValues
    #[test]
    fn node21_bits_match_stock_exact_values() {
        assert_eq!(0x4, MASK_V);
        assert_eq!(0x8, MASK_UP_V);
        assert_eq!(0x10, MASK_RIGHT_ARROW);
        assert_eq!(0x20, MASK_LEFT_ARROW);
        assert_eq!(0x40, MASK_O);
        assert_eq!(0x80, MASK_DOUBLE_SWIPE);
        assert_eq!(0xB0, MASK_MUSIC);
        assert_eq!(0x1000, MASK_M);
        assert_eq!(0x2000, MASK_W);
        assert_eq!(0x30FC, DRAWN_MASK_ALL);

        // Drawn mask must be strictly disjoint from SystemUI bits (0x2, 0x10000, 0x800000).
        let sys_ui_bits =
            gesture::MASK_DOUBLE_TAP | gesture::MASK_SINGLE_TAP | gesture::MASK_SWIPE_UP;
        assert_eq!(0, DRAWN_MASK_ALL & sys_ui_bits);
    }

    // 1:1 port of DrawnGestureLogicTest.combinedMaskPreservesTapToWakeAndAodSingleTap
    #[test]
    fn combined_mask_preserves_tap_to_wake_and_aod_single_tap() {
        // Default state (no drawn gestures): TapToWake stays exact 2.
        assert_eq!(0x2, gesture::compute_gesture_mask(true, false, true, 0));

        // TapToWake + O (0x40) + V (0x4) = 0x46 (70).
        let ov = MASK_O | MASK_V;
        assert_eq!(0x46, gesture::compute_gesture_mask(true, false, true, ov));

        // AOD single tap (secure) + O + V + music (0xB0) = 0x810000 | 0xF4 = 0x8100F4.
        // Double-tap bit 0x2 must remain cleared in single-tap mode.
        let ovm = ov | MASK_MUSIC;
        let combined = gesture::compute_gesture_mask(true, true, true, ovm);
        assert_eq!(0x8100F4, combined);
        assert_eq!(0, combined & gesture::MASK_DOUBLE_TAP);

        // Drawn gestures enabled while double tap and AOD are both off: node 21 has only drawn bits.
        assert_eq!(
            0x40,
            gesture::compute_gesture_mask(false, false, false, MASK_O)
        );
        assert!(gesture::should_arm_gesture_enable(false, false, MASK_O));
        assert!(!gesture::should_arm_gesture_enable(false, false, 0));

        // Bogus bits outside DRAWN_MASK_ALL (e.g. 0x2 or 0x800000) in drawnMask are masked out.
        assert_eq!(
            0x10000,
            gesture::compute_gesture_mask(false, true, false, 0x2 | 0x800000)
        );
    }

    // 1:1 port of DrawnGestureLogicTest.parseNode2FullSixPointsClockwiseAndDevice
    #[test]
    fn parse_node2_full_six_points_clockwise_and_device() {
        let o = gesture::parse_gesture_event(Some(
            "6,400:900,600:700,800:900,600:1100,400:900,410:890,1,0\n",
        ));
        assert_eq!(TYPE_O, o.gesture_type);
        assert!(o.has_point);
        assert_eq!(6, o.point_count());
        assert_eq!(400, o.x);
        assert_eq!(900, o.y);
        assert_eq!(600, o.points_x[1]);
        assert_eq!(700, o.points_y[1]);
        assert_eq!(410, o.points_x[5]);
        assert_eq!(890, o.points_y[5]);
        assert_eq!(1, o.clockwise);
        assert_eq!(0, o.device);

        // Counter-clockwise O with 0 clockwise flag.
        let ccw = gesture::parse_gesture_event(Some(
            "6,100:200,110:210,120:220,130:230,140:240,150:250,0,0",
        ));
        assert_eq!(0, ccw.clockwise);
        assert_eq!(0, ccw.device);

        // Short format without clockwise/device still works.
        let short_ev = gesture::parse_gesture_event(Some("2,500:800,600:1200"));
        assert_eq!(TYPE_V, short_ev.gesture_type);
        assert_eq!(2, short_ev.point_count());
        assert_eq!(-1, short_ev.clockwise);
        assert_eq!(-1, short_ev.device);
    }

    // 1:1 port of DrawnGestureLogicTest.configMaskAndActionResolution
    #[test]
    fn config_mask_and_action_resolution() {
        let calc = ActionSpec::open_app(
            Some("com.android.calculator2"),
            Some("com.android.calculator2.Calculator"),
        );
        let call = ActionSpec::call(Some("Alice"), Some("+15551234567"));

        let cfg = GestureConfig {
            master_enabled: true,
            o_enabled: true,
            v_enabled: true,
            music_enabled: true,
            up_v_enabled: true,
            up_v_action: calc.clone(),
            m_enabled: true,
            m_action: ActionSpec::none(),
            w_enabled: true,
            w_action: call.clone(),
        };

        // M must NOT set bit 0x1000 because it has no bound action.
        let expected_mask = MASK_O | MASK_V | MASK_MUSIC | MASK_UP_V | MASK_W;
        assert_eq!(expected_mask, cfg.compute_drawn_mask());

        assert_eq!(ActionSpec::camera(), cfg.resolve_action(TYPE_O));
        assert_eq!(ActionSpec::flashlight(), cfg.resolve_action(TYPE_V));
        assert_eq!(
            ActionSpec::music_play_pause(),
            cfg.resolve_action(TYPE_DOUBLE_SWIPE)
        );
        // Stock: type 4 = Right arrow (>) = next track; type 5 = Left arrow (<) = previous track.
        assert_eq!(
            ActionSpec::music_next(),
            cfg.resolve_action(TYPE_RIGHT_ARROW)
        );
        assert_eq!(
            ActionSpec::music_previous(),
            cfg.resolve_action(TYPE_LEFT_ARROW)
        );
        assert_eq!(calc, cfg.resolve_action(TYPE_UP_V));
        assert_eq!(ActionSpec::none(), cfg.resolve_action(TYPE_M));
        assert_eq!(call, cfg.resolve_action(TYPE_W));
        assert_eq!(ActionSpec::none(), cfg.resolve_action(TYPE_HEART));
        assert_eq!(ActionSpec::none(), cfg.resolve_action(TYPE_NOTE));

        // Master off disables all drawn gestures.
        let master_off = GestureConfig {
            master_enabled: false,
            o_enabled: true,
            v_enabled: true,
            music_enabled: true,
            up_v_enabled: true,
            up_v_action: calc,
            m_enabled: true,
            m_action: ActionSpec::unlock(),
            w_enabled: true,
            w_action: call,
        };
        assert_eq!(0, master_off.compute_drawn_mask());
        assert_eq!(ActionSpec::none(), master_off.resolve_action(TYPE_O));
    }

    // 1:1 port of DrawnGestureLogicTest.wakeKeyguardDeferralAndMusicPoliciesMatchStock
    #[test]
    fn wake_keyguard_deferral_and_music_policies_match_stock() {
        // Flashlight: no wake, no keyguard dismiss, no defer.
        assert!(!ActionSpec::flashlight().requires_wake_up());
        assert!(!ActionSpec::flashlight().requires_dismiss_keyguard(true));
        assert!(!ActionSpec::flashlight().requires_dismiss_keyguard(false));
        assert!(!ActionSpec::flashlight().defers_while_keyguard_secure_locked());

        // Music controls: no wake, no keyguard dismiss; next/prev require active music, play/pause does not.
        assert!(!ActionSpec::music_play_pause().requires_wake_up());
        assert!(!ActionSpec::music_play_pause().requires_active_music());
        assert!(ActionSpec::music_next().requires_active_music());
        assert!(ActionSpec::music_previous().requires_active_music());

        // Camera: wakes screen; dismisses keyguard ONLY when insecure (secure uses STILL_IMAGE_CAMERA_SECURE).
        assert!(ActionSpec::camera().requires_wake_up());
        assert!(!ActionSpec::camera().requires_dismiss_keyguard(true));
        assert!(ActionSpec::camera().requires_dismiss_keyguard(false));
        assert!(!ActionSpec::camera().defers_while_keyguard_secure_locked());

        // Unlock: wakes + dismisses keyguard, no post-unlock deferral.
        assert!(ActionSpec::unlock().requires_wake_up());
        assert!(ActionSpec::unlock().requires_dismiss_keyguard(true));
        assert!(!ActionSpec::unlock().defers_while_keyguard_secure_locked());

        // OpenApp & Call: wake + dismiss keyguard + defer until USER_PRESENT when secure & locked.
        let app = ActionSpec::open_app(Some("a.b"), Some("a.b.Main"));
        let call = ActionSpec::call(Some("Bob"), Some("12345"));
        assert!(app.requires_wake_up());
        assert!(app.requires_dismiss_keyguard(true));
        assert!(app.defers_while_keyguard_secure_locked());
        assert!(call.requires_wake_up());
        assert!(call.requires_dismiss_keyguard(true));
        assert!(call.defers_while_keyguard_secure_locked());
    }

    // 1:1 port of DrawnGestureLogicTest.customActionEncodingRoundTrip
    #[test]
    fn custom_action_encoding_round_trip() {
        assert_eq!("", encode_custom_action(Some(&ActionSpec::none())));
        assert_eq!(ActionSpec::none(), decode_custom_action(None));
        assert_eq!(ActionSpec::none(), decode_custom_action(Some("")));
        assert_eq!(ActionSpec::none(), decode_custom_action(Some("garbage")));

        let u = encode_custom_action(Some(&ActionSpec::unlock()));
        assert_eq!("unlock", u);
        assert_eq!(ActionSpec::unlock(), decode_custom_action(Some(&u)));

        let app = ActionSpec::open_app(
            Some("com.example.pkg"),
            Some("com.example.pkg.MainActivity"),
        );
        let encoded_app = encode_custom_action(Some(&app));
        assert_eq!(
            "app:com.example.pkg/com.example.pkg.MainActivity",
            encoded_app
        );
        assert_eq!(app, decode_custom_action(Some(&encoded_app)));
        // Shorthand relative class name expands properly.
        assert_eq!(
            app,
            decode_custom_action(Some("app:com.example.pkg/.MainActivity"))
        );
        // Malformed app strings return NONE.
        assert_eq!(
            ActionSpec::none(),
            decode_custom_action(Some("app:noslash"))
        );
        assert_eq!(
            ActionSpec::none(),
            decode_custom_action(Some("app:/onlyclass"))
        );

        let call = ActionSpec::call(Some("Doe, Jane"), Some("+1 (555) 010-9999"));
        let encoded_call = encode_custom_action(Some(&call));
        assert_eq!(call, decode_custom_action(Some(&encoded_call)));

        // Call without display name still decodes.
        let num_only = decode_custom_action(Some("call:5551234"));
        assert_eq!(ActionKind::Call, num_only.kind);
        assert_eq!("", num_only.arg1);
        assert_eq!("5551234", num_only.arg2);
    }

    // 1:1 port of DrawnGestureLogicTest.unlockUsedByOtherMutualExclusion
    #[test]
    fn unlock_used_by_other_mutual_exclusion() {
        let cfg = GestureConfig {
            master_enabled: true,
            o_enabled: false,
            v_enabled: false,
            music_enabled: false,
            up_v_enabled: true,
            up_v_action: ActionSpec::unlock(),
            m_enabled: false,
            m_action: ActionSpec::none(),
            w_enabled: false,
            w_action: ActionSpec::none(),
        };
        assert!(!cfg.is_unlock_used_by_other(TYPE_UP_V));
        assert!(cfg.is_unlock_used_by_other(TYPE_M));
        assert!(cfg.is_unlock_used_by_other(TYPE_W));

        // Turning off the gesture bound to UNLOCK frees UNLOCK for other custom gestures (B-11).
        let disabled_unlock = GestureConfig {
            master_enabled: true,
            o_enabled: false,
            v_enabled: false,
            music_enabled: false,
            up_v_enabled: false,
            up_v_action: ActionSpec::unlock(),
            m_enabled: false,
            m_action: ActionSpec::none(),
            w_enabled: false,
            w_action: ActionSpec::none(),
        };
        assert!(!disabled_unlock.is_unlock_used_by_other(TYPE_UP_V));
        assert!(!disabled_unlock.is_unlock_used_by_other(TYPE_M));
        assert!(!disabled_unlock.is_unlock_used_by_other(TYPE_W));

        assert!(!empty_config(true).is_unlock_used_by_other(TYPE_M));
    }

    // 1:1 port of DrawnGestureLogicTest.highTempTorchBlockMatchesTorchHeatHardTier
    #[test]
    fn high_temp_torch_block_matches_torch_heat_hard_tier() {
        assert!(!is_torch_blocked_by_high_temp(0, 0));
        assert!(is_torch_blocked_by_high_temp(1, 0));
        assert!(is_torch_blocked_by_high_temp(0, 1));
        assert!(is_torch_blocked_by_high_temp(1, 1));
        assert!(!is_torch_blocked_by_high_temp(2, 0));
    }

    // 1:1 port of DrawnGestureLogicTest.torchStrengthValidation
    #[test]
    fn torch_strength_validation() {
        // macan: default=2, max=4.
        assert_eq!(4, validate_torch_strength_level(4, 2, 4));
        assert_eq!(1, validate_torch_strength_level(1, 2, 4));
        assert_eq!(2, validate_torch_strength_level(0, 2, 4));
        assert_eq!(2, validate_torch_strength_level(-1, 2, 4));
        assert_eq!(2, validate_torch_strength_level(5, 2, 4));
        assert_eq!(1, validate_torch_strength_level(3, 1, 1));
    }

    #[test]
    fn action_spec_display_and_drawn_type_classification() {
        assert_eq!("CAMERA", ActionSpec::camera().to_string());
        assert_eq!(
            "OPEN_APP(a.b,a.b.Main)",
            ActionSpec::open_app(Some("a.b"), Some("a.b.Main")).to_string()
        );
        assert_eq!(
            "CALL(,123)",
            ActionSpec::call(None, Some("123")).to_string()
        );
        assert_eq!(
            "CALL(A B,1 2)",
            ActionSpec::call(Some("A\tB"), Some("1\t2")).to_string()
        );
        assert!(is_drawn_gesture_type(TYPE_V));
        assert!(is_drawn_gesture_type(TYPE_UP_V));
        assert!(is_drawn_gesture_type(TYPE_RIGHT_ARROW));
        assert!(is_drawn_gesture_type(TYPE_LEFT_ARROW));
        assert!(is_drawn_gesture_type(TYPE_O));
        assert!(is_drawn_gesture_type(TYPE_DOUBLE_SWIPE));
        assert!(is_drawn_gesture_type(TYPE_M));
        assert!(is_drawn_gesture_type(TYPE_W));
        assert!(!is_drawn_gesture_type(TYPE_HEART));
        assert!(!is_drawn_gesture_type(TYPE_NOTE));
        assert!(!is_drawn_gesture_type(gesture::GESTURE_DOUBLE_TAP));
    }
}

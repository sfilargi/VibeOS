// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

/**
 * Stock OxygenOS Settings keys for touch modes (verified in review/touchmodes-spec-2026-12-14.md).
 */
final class TouchKeys {
    private TouchKeys() {}

    /** Settings.Secure (per-user int 0/1, default 0): Gloves mode (node 192). */
    static final String SECURE_GLOVE_MODE = "oplus_glove_mode";

    /** Settings.Global (String "00".."11", default "00"): bag (bit 1) + membrane (bit 0) (node 179). */
    static final String GLOBAL_SMART_TOUCH_VALUE = "smart_touch_value";
    /** Settings.Global (long epoch ms deadline, -1 when off): 12 h waterproof pouch timer. */
    static final String GLOBAL_SMART_TOUCH_BAG_ON_TIME = "smart_touch_bag_on_time";

    /** Settings.Global (int 0/1, default 0): Rain touch mode (node 247). */
    static final String GLOBAL_RAINSTORM_SWITCH = "smart_touch_rainstorm_switch";
    /** Settings.Global (long epoch ms deadline, -1 when off): 12 h rain touch timer. */
    static final String GLOBAL_RAINSTORM_ON_TIME = "smart_touch_rainstorm_on_time";

    /** Settings.System (per-user String "0"/"1", default "0"): Quick access to camera underwater (node 195). */
    static final String SYSTEM_UNDERWATER_MASTER = "underwater_camera_master";
    /** Settings.System (per-user long epoch ms deadline): 12 h underwater master timer. */
    static final String SYSTEM_UNDERWATER_ALARM_TIME = "underwater_camera_alarm_time";
    /** Settings.System (per-user int 0/1, default 0): active underwater camera session (node 193 + speaker_mute). */
    static final String SYSTEM_UNDERWATER_STATUS = "under_water_camera_status";

    /** Settings.System (int 0..3, default 0 in EdgeTouchService): edge mistouch prevention gear. */
    static final String SYSTEM_EDGE_MISTOUCH = "edge_mistouch_prevention";

    /** Settings.System (int 0/1, default 0): Developer options pointer location (node 249). */
    static final String SYSTEM_POINTER_LOCATION = "pointer_location";

    /** Settings.Secure (per-user int 0/1, default 0): Raise to wake (stock OplusGestureUI). */
    static final String SECURE_WAKE_UP_AROUSE = "oplus_customize_gesture_wake_up_arouse";

    /**
     * Settings.System (per-user int bitfield, default 0x800): stock screen-off gesture bitfield;
     * bit 0x800 enables AOD single-tap (gesture type 16) when AOD is enabled.
     */
    static final String SYSTEM_OEM_BLACKSCREEN_GESTURE = "oem_acc_blackscreen_gestrue_enable";

    // --- W4.5: Screen-off drawn gestures (stock OplusGestureUI) ---

    /** Settings.Secure (per-user int 0/1, default 1 on OnePlus EXP): master screen-off gestures switch. */
    static final String SECURE_GESTURE_OPEN_TYPE = "oplus_customize_gesture_open_type";
    /** Settings.Secure (per-user int 0/1, default 1 on OnePlus EXP): drawn-gestures UX master switch. */
    static final String SECURE_GESTURE_OPEN_TYPE_UX = "oplus_customize_gesture_open_type_ux";

    /** Settings.Secure (per-user int 0/1, default 0): Draw O to open camera (type 6, bit 0x40). */
    static final String SECURE_GESTURE_O = "gesture_0";
    /** Settings.Secure (per-user int 0/1, default 0): Draw V to toggle flashlight (type 2, bit 0x4). */
    static final String SECURE_GESTURE_V = "gesture_v";
    /** Settings.Secure (per-user int 0/1, default 0): Music control || / < / > (types 7/5/4, bits 0xB0). */
    static final String SECURE_GESTURE_MUSIC = "gesture_music";

    /** Settings.Secure (per-user int 0/1, default 0): Draw ^ custom gesture (type 3, bit 0x8). */
    static final String SECURE_UP_V_GESTURE = "oplus_customize_up_v_black_gesture";
    /** Settings.Secure (per-user int 0/1, default 0): Draw M custom gesture (type 12, bit 0x1000). */
    static final String SECURE_M_GESTURE = "oplus_customize_m_black_gesture";
    /** Settings.Secure (per-user int 0/1, default 0): Draw W custom gesture (type 13, bit 0x2000). */
    static final String SECURE_W_GESTURE = "oplus_customize_w_black_gesture";

    /** Settings.Secure (per-user String): bound action for Draw ^ (encoded DrawnGestureLogic.ActionSpec). */
    static final String SECURE_UP_V_ACTION = "oplus_customize_up_v_black_gesture_action";
    /** Settings.Secure (per-user String): bound action for Draw M (encoded DrawnGestureLogic.ActionSpec). */
    static final String SECURE_M_ACTION = "oplus_customize_m_black_gesture_action";
    /** Settings.Secure (per-user String): bound action for Draw W (encoded DrawnGestureLogic.ActionSpec). */
    static final String SECURE_W_ACTION = "oplus_customize_w_black_gesture_action";

    /** Settings.System (per-user int 0/1): mirrored state, 1 iff any screen-off gesture is enabled. */
    static final String SYSTEM_SCREEN_OFF_GESTURE_STATE = "oplus_screen_off_gesture_state";
    /** Settings.System (user 0, int 0/1): hard high-temperature protection (written by VibeOSMacanCharging). */
    static final String SYSTEM_HIGHTEMP_PROTECT = "oplus_settings_hightemp_protect";
    /** Settings.System (user 0, int 0/1): flashlight blocked by hard high-temp tier (written by TorchHeat). */
    static final String SYSTEM_FLASHLIGHT_HIDE_ICON = "flashlight_hide_icon";
    /** Settings.Secure (per-user int 1..4): persisted flashlight torch strength level (W7.35). */
    static final String SECURE_FLASHLIGHT_STRENGTH_LEVEL = "flashlight_strength_level";
}

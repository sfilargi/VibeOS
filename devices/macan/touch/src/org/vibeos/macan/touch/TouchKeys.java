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
}

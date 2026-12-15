// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.screenshotalarm.core;

/**
 * Canonical stock OnePlus 15R (CPH2771) Settings keys and default values for:
 * - W7.29 Screenshot, long screenshot & scroll capture
 * - W4.18 Three-finger swipe-down screenshot gesture
 * - W7.30 Screen recorder privacy protection switch
 * - W7.13 Power-off alarm
 *
 * Every key name, table, polarity, and default is verified from stock Screenshot.apk,
 * OplusScreenRecorder.apk, Settings.apk, and SettingsProvider.apk.
 */
public final class ScreenshotSettingsDefaults {
    // --- Screenshot gestures (Settings.System) ---
    /** Stock 3-finger swipe-down screenshot switch. Default: 1 (ON). */
    public static final String SYS_THREE_FINGER_SWIPE_DOWN =
            "oplus_customize_smart_apperceive_screen_capture";
    public static final int DEFAULT_THREE_FINGER_SWIPE_DOWN = 1;

    /** Stock Power + Volume Down buttons switch. Default: 1 (ON). */
    public static final String SYS_PHYSICAL_KEYS_SCREENSHOT =
            "oplus_customize_screenshot_enable_physical_keys";
    public static final int DEFAULT_PHYSICAL_KEYS_SCREENSHOT = 1;

    // --- Screenshot privacy, sound, and preview ---
    /**
     * Stock screenshot sound key in Settings.Secure (INVERTED: 0 = sound ON, 1 = sound OFF).
     * Default: 0 (sound ON).
     */
    public static final String SECURE_DISABLE_SCREEN_CAPTURE_SOUND =
            "disable_screen_capture_sound";
    public static final int DEFAULT_DISABLE_SCREEN_CAPTURE_SOUND = 0;

    /**
     * Stock "Screenshot notifications" ("Notify me when apps detect screenshots.")
     * in Settings.Secure. Default: 1 (ON).
     */
    public static final String SECURE_NOTIFY_APP_LISTENERS =
            "oplus_screenshot_capture_notify_app_listeners";
    public static final int DEFAULT_NOTIFY_APP_LISTENERS = 1;

    /**
     * Hide status bar & navigation bar in screenshots (stock uses private SharedPref
     * pref_key_screenshot_hide_system_bar; mirrored to Settings.System so WMS can read it).
     * Default: 0 (OFF).
     */
    public static final String SYS_HIDE_SYSTEM_BAR = "vibeos_screenshot_hide_system_bar";
    public static final int DEFAULT_HIDE_SYSTEM_BAR = 0;

    /**
     * Screenshot preview floating window toggle (stock uses private SharedPref
     * pref_key_screenshot_show_preview_window; mirrored to Settings.System so SystemUI reads it).
     * Default: 1 (ON).
     */
    public static final String SYS_SHOW_PREVIEW_WINDOW = "vibeos_screenshot_show_preview_window";
    public static final int DEFAULT_SHOW_PREVIEW_WINDOW = 1;

    // --- Screen recorder privacy protection (Settings.System) ---
    /**
     * Stock persistent Screen Recorder Privacy Protection switch in Settings.System
     * (OplusScreenRecorder.apk com.oplus.screenrecorder.common.e0). Default: 0 (OFF).
     */
    public static final String SYS_RECORD_PRIVACY_PROTECTION =
            "recording_settings_enable_block_notify";
    public static final int DEFAULT_RECORD_PRIVACY_PROTECTION = 0;

    /**
     * Stock active recording runtime state bitmask in Settings.System:
     * bit 0 (1) = show touches active, bit 1 (2) = privacy protection active.
     */
    public static final String SYS_RECORD_RUNTIME_STATE = "record_notify_touches_state";
    public static final int RECORD_STATE_BIT_TOUCHES = 1;
    public static final int RECORD_STATE_BIT_PRIVACY = 2;

    // --- Stock preview timeout (ms) ---
    /** Stock ScreenshotUI CAPTURE_FLOAT_TIMEOUT = 4500 ms. */
    public static final int STOCK_PREVIEW_TIMEOUT_MS = 4500;

    private ScreenshotSettingsDefaults() {}

    /** Converts stock inverted disable_screen_capture_sound int (0=ON, 1=OFF) to enabled boolean. */
    public static boolean isScreenshotSoundEnabled(int disableSettingValue) {
        return disableSettingValue == 0;
    }

    /** Converts user-facing sound-enabled boolean to stock inverted disable_screen_capture_sound int. */
    public static int toDisableSoundSetting(boolean soundEnabled) {
        return soundEnabled ? 0 : 1;
    }

    /** Encodes active recording runtime bitmask (stock c6/h.java:576-583). */
    public static int encodeRecordRuntimeState(boolean showTouches, boolean privacyProtection) {
        return (showTouches ? RECORD_STATE_BIT_TOUCHES : 0)
                | (privacyProtection ? RECORD_STATE_BIT_PRIVACY : 0);
    }

    /** Decodes whether privacy protection is currently active from record_notify_touches_state. */
    public static boolean isRecordPrivacyActive(int runtimeState) {
        return (runtimeState & RECORD_STATE_BIT_PRIVACY) != 0;
    }
}

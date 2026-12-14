// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.haptics;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Pure-Java stock OxygenOS haptics rules for OnePlus 15R (macan), shared between
 * {@code VibeOSMacanHaptics} and host JUnit tests.
 */
public final class HapticsPolicy {
    // Stock Settings.System keys.
    public static final String SETTING_TOUCH_STRENGTH = "touch_stepless_vibration_intensity";
    public static final String SETTING_RING_STRENGTH = "ring_stepless_vibration_intensity";
    public static final String SETTING_NOTIFICATION_STRENGTH =
            "notification_stepless_vibration_intensity";
    public static final String SETTING_TOUCH_STYLE = "touch_style_vibration_intensity";
    public static final String SETTING_HAPTIC_FEEDBACK_ENABLED = "haptic_feedback_enabled";
    // Stock Settings.Secure key.
    public static final String SETTING_RINGTONE_VIBRATE_TYPE = "ringtone_vibrate_type";

    // Stock ranges, steps, and defaults.
    public static final int TOUCH_MIN = 1200;
    public static final int RING_MIN = 700;
    public static final int NOTIFICATION_MIN = 700;
    public static final int STRENGTH_MAX = 2400;
    public static final int STRENGTH_STEP = 100;

    public static final int DEFAULT_TOUCH = 2000;
    public static final int DEFAULT_RING = 2400;
    public static final int DEFAULT_NOTIFICATION = 1800;
    public static final int DEFAULT_FALLBACK = 1200;

    public static final int TOUCH_STYLE_CRISP = 0;
    public static final int TOUCH_STYLE_GENTLE = 1;

    // Stock feature flag gating the "How touches feel" (Crisp/Gentle) Settings selector
    // (SysFeatureUtils.isVibratorStyleSwitchSupport -> HapticsStyleController). Not declared on
    // macan, so the selector stays hidden while the framework still applies the stored setting
    // (default 0 = Crisp).
    public static final String FEATURE_VIBRATOR_STYLE_SWITCH =
            "oplus.hardware.vibrator_style_switch";

    // Stock Settings.Secure.ringtone_vibrate_type values.
    public static final int RINGTONE_SYNC = 64;
    public static final int RINGTONE_WALTZ = 4;
    public static final int RINGTONE_SYNCOPATION = 5;
    public static final int RINGTONE_HEARTBEAT = 6;
    public static final int RINGTONE_LONG = 7;
    public static final int RINGTONE_VOLLEY = 8;
    public static final int RINGTONE_NONE = 67;

    // Stock preview effect IDs.
    public static final int PREVIEW_EFFECT_TOUCH = 0;        // RAM wf 1, 35ms
    public static final int PREVIEW_EFFECT_NOTIFICATION = 1; // RAM wf 2, 45ms
    public static final int EFFECT_NOTIFICATION_REMIND = 399; // RTP wf 369, 330ms

    // Stock short-click completion threshold.
    public static final long SHORT_EFFECT_COMPLETE_THRESHOLD_MS = 66L;

    private HapticsPolicy() {}

    public static int clampTouchStrength(int value) {
        return snapToStep(value, TOUCH_MIN, STRENGTH_MAX, STRENGTH_STEP);
    }

    public static int clampRingStrength(int value) {
        return snapToStep(value, RING_MIN, STRENGTH_MAX, STRENGTH_STEP);
    }

    public static int clampNotificationStrength(int value) {
        return snapToStep(value, NOTIFICATION_MIN, STRENGTH_MAX, STRENGTH_STEP);
    }

    /** Matches stock OplusVibratorManager.setVmax rounding: nearest 100, clamped [0, 2400]. */
    public static int roundVmax(int value) {
        int rounded = Math.round(value / 100.0f) * 100;
        return Math.max(0, Math.min(STRENGTH_MAX, rounded));
    }

    public static int snapToStep(int value, int min, int max, int step) {
        int clamped = Math.max(min, Math.min(max, value));
        int offset = Math.round((clamped - min) / (float) step) * step;
        return Math.max(min, Math.min(max, min + offset));
    }

    public static int normalizeTouchStyle(int style) {
        return style == TOUCH_STYLE_GENTLE ? TOUCH_STYLE_GENTLE : TOUCH_STYLE_CRISP;
    }

    public static boolean isValidRingtonePattern(int pattern) {
        return pattern == RINGTONE_SYNC
                || pattern == RINGTONE_WALTZ
                || pattern == RINGTONE_SYNCOPATION
                || pattern == RINGTONE_HEARTBEAT
                || pattern == RINGTONE_LONG
                || pattern == RINGTONE_VOLLEY
                || pattern == RINGTONE_NONE;
    }

    /**
     * Resolves the effect ID to preview for a ringtone vibration pattern.
     * Returns -1 when {@link #RINGTONE_NONE} is selected.
     */
    public static int previewEffectForRingtonePattern(int pattern, int syncedEffectId) {
        if (pattern == RINGTONE_NONE) {
            return -1;
        }
        if (pattern >= RINGTONE_WALTZ && pattern <= RINGTONE_VOLLEY) {
            return pattern;
        }
        return syncedEffectId >= 0 ? syncedEffectId : RINGTONE_LONG;
    }

    /** Stock HapticFeedbackConstants -> effect_id table. */
    public static int mapHapticConstantToEffectId(int constant) {
        switch (constant) {
            case 0:   // LONG_PRESS
            case 1:   // VIRTUAL_KEY
            case 3:   // KEYBOARD_TAP / KEYBOARD_PRESS
            case 7:   // KEYBOARD_RELEASE
            case 8:   // VIRTUAL_KEY_RELEASE
            case 11:  // DRAG_CROSSING
            case 12:  // GESTURE_START
            case 13:  // GESTURE_END
            case 15:  // EDGE_RELEASE
            case 16:  // CONFIRM
            case 303: // Oplus 303
                return 1;
            case 4:   // CLOCK_TICK
            case 6:   // CONTEXT_CLICK
            case 9:   // TEXT_HANDLE_MOVE
            case 302: // Oplus 302
            case 308: // Oplus 308
                return 0;
            case 5:   // CALENDAR_DATE
                return 2;
            case 14:  // EDGE_SQUEEZE
            case 307: // Oplus 307
                return 68;
            case 17:  // REJECT
            case 304: // Oplus 304
                return 3;
            case 305:
                return 152;
            case 306:
                return 154;
            case 309:
                return 69;
            case 10001:
                return 70;
            default:
                return -1;
        }
    }

    /** Stock VibrationEffectConvertor.transferImeEffectId. */
    public static int transferImeEffectId(int effectId) {
        switch (effectId) {
            case 0:
            case 68:
                return 157;
            case 1:
                return 158;
            case 69:
                return 159;
            default:
                return effectId;
        }
    }

    /** Stock StepSegment duration bucketing (0 < ms <= 102); returns -1 for pauses/out-of-range. */
    public static int mapStepDurationToEffectId(long durationMs, boolean isIme) {
        if (durationMs <= 0L || durationMs > 102L) {
            return -1;
        }
        if (durationMs <= 12L) {
            return isIme ? 157 : 68;
        }
        if (durationMs <= 52L) {
            return isIme ? 158 : 1;
        }
        return isIme ? 159 : 69;
    }

    /** Stock PrebakedSegment effectStrength (0/1/2) -> 800/1600/2400. */
    public static int convertPrebakedStrength(int effectStrength) {
        if (effectStrength < 0) {
            return -1;
        }
        return Math.min((effectStrength + 1) * 800, STRENGTH_MAX);
    }

    /** Stock StepSegment float amplitude -> -1 (DEFAULT_AMPLITUDE) or clamp(2400*amp, 800, 2400). */
    public static int convertStepAmplitude(float amplitude) {
        if (amplitude < 0.0f) {
            return -1;
        }
        int val = (int) (STRENGTH_MAX * amplitude);
        return Math.max(800, Math.min(STRENGTH_MAX, val));
    }

    /** Parses the UTF-8 properties payload returned by IOplusVibrator.getSupportFeatures(). */
    public static Map<String, Boolean> parseSupportFeatures(String payload) {
        if (payload == null || payload.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Boolean> result = new HashMap<>();
        for (String line : payload.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int eq = trimmed.indexOf('=');
            if (eq <= 0 || eq >= trimmed.length() - 1) {
                continue;
            }
            String key = trimmed.substring(0, eq).trim();
            String val = trimmed.substring(eq + 1).trim();
            result.put(key, "1".equals(val) || "true".equalsIgnoreCase(val));
        }
        return result;
    }
}

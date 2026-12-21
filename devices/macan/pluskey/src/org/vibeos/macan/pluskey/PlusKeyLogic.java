// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.pluskey;

/**
 * The Plus key's decisions that need no Android: stock OxygenOS's rules (review/
 * oplus-charging-actionkey-spec-2026-12-14.md, section B), kept free of Android classes so a
 * host test can run them.
 */
final class PlusKeyLogic {
    private PlusKeyLogic() {}

    // Settings.System vibeos_action_key_action values.
    static final String ACTION_RING_MODE = "ring_mode";
    static final String ACTION_NO_DISTURB = "no_disturb";
    static final String ACTION_CAMERA = "camera";
    static final String ACTION_FLASH_LIGHT = "flash_light";
    static final String ACTION_SCREEN_SHOT = "screen_shot";
    static final String ACTION_NOTHING = "nothing";

    /** The actions VibeOS offers, in stock's display order. The default is nothing. */
    static final String[] ACTIONS = {
        ACTION_RING_MODE, ACTION_NO_DISTURB, ACTION_CAMERA, ACTION_FLASH_LIGHT,
        ACTION_SCREEN_SHOT, ACTION_NOTHING,
    };

    // AudioManager ringer modes.
    static final int RINGER_SILENT = 0;
    static final int RINGER_VIBRATE = 1;
    static final int RINGER_NORMAL = 2;

    /** Standard AOSP VibrationEffect predefined IDs (matching VibrationEffect.EFFECT_*). */
    static final int HAPTIC_NONE = -1;
    static final int HAPTIC_CLICK = 0;         // VibrationEffect.EFFECT_CLICK
    static final int HAPTIC_DOUBLE_CLICK = 1;  // VibrationEffect.EFFECT_DOUBLE_CLICK
    static final int HAPTIC_HEAVY_CLICK = 5;   // VibrationEffect.EFFECT_HEAVY_CLICK

    /** The stored value as an action: anything missing or unknown is nothing (our default). */
    static String normalizeAction(String stored) {
        if (stored != null) {
            for (String a : ACTIONS) {
                if (a.equals(stored)) {
                    return a;
                }
            }
        }
        return ACTION_NOTHING;
    }

    /** Ring, vibrate, silent, ring. */
    static int nextRinger(int mode) {
        switch (mode) {
            case RINGER_NORMAL:
                return RINGER_VIBRATE;
            case RINGER_VIBRATE:
                return RINGER_SILENT;
            default:
                return RINGER_NORMAL;
        }
    }

    /** Long-press AOSP predefined haptic effect id, chosen from ringer mode before it changes. */
    static int hapticFor(String action, int ringerMode) {
        switch (action) {
            case ACTION_NOTHING:
            case ACTION_SCREEN_SHOT:
                return HAPTIC_NONE;
            case ACTION_RING_MODE:
                if (ringerMode == RINGER_SILENT) {
                    return HAPTIC_HEAVY_CLICK;
                }
                if (ringerMode == RINGER_NORMAL) {
                    return HAPTIC_DOUBLE_CLICK;
                }
                return HAPTIC_CLICK;
            default:
                return HAPTIC_CLICK;
        }
    }

    /** Stock's pocket guard (a covered sensor drops the press) does not apply to ring mode. */
    static boolean pocketExempt(String action) {
        return ACTION_RING_MODE.equals(action);
    }

    /** Whether wake-up pocket sensor 33171075 should be registered while locked for [action]. */
    static boolean shouldUsePocketGuard(String action) {
        return action != null && !ACTION_NOTHING.equals(action) && !pocketExempt(action);
    }

    /**
     * Resolves a persisted torch strength level (`Settings.Secure.flashlight_strength_level`)
     * against the camera's `FLASH_INFO_STRENGTH_MAXIMUM_LEVEL`. Returns `1..maxLevel` when valid
     * and multi-level torch is supported, or `0` to fall back to `setTorchMode(id, true)`.
     */
    static int resolveTorchStrengthLevel(int savedLevel, int maxLevel) {
        if (maxLevel > 1 && savedLevel >= 1 && savedLevel <= maxLevel) {
            return savedLevel;
        }
        return 0;
    }

    /** Actions that close open system dialogs first (all but ring mode and screenshot). */
    static boolean closesSystemDialogs(String action) {
        return !ACTION_RING_MODE.equals(action) && !ACTION_SCREEN_SHOT.equals(action);
    }

    /**
     * Long press while the screen was off: the device is woken for every action; ring mode,
     * Do Not Disturb and the torch then run at once, a screenshot is not taken, and the camera
     * waits for the device to finish waking.
     */
    static final int SCREEN_OFF_NOW = 0;
    static final int SCREEN_OFF_WAIT = 1;
    static final int SCREEN_OFF_WAKE_ONLY = 2;

    static int screenOffPlan(String action) {
        switch (action) {
            case ACTION_SCREEN_SHOT:
                return SCREEN_OFF_WAKE_ONLY;
            case ACTION_CAMERA:
                return SCREEN_OFF_WAIT;
            default:
                return SCREEN_OFF_NOW;
        }
    }

    /** Stock's 5 s rule: the side hint of a tap shows only if the last hint was this recent. */
    static final long GLOW_WINDOW_MS = 5000;

    static boolean showGlow(long lastHintTime, long now) {
        return lastHintTime > 0 && now - lastHintTime < GLOW_WINDOW_MS;
    }

    /** The Do Not Disturb switch: on if off, else off. 0 = off, 1 = priority only. */
    static int nextZen(int zen) {
        return zen != 0 ? 0 : 1;
    }
}

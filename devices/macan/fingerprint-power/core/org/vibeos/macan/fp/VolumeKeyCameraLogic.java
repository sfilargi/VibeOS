// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.fp;

import java.util.Set;

/**
 * Pure-Java state machine implementing stock OnePlus
 * {@code StrategyVolumeKeyLaunchCamera} (W4.19).
 *
 * <p>When {@code Settings.Secure["com.oplus.camera quick launch"] == 1} and the screen
 * is non-interactive, pressing the same internal volume key (Volume Up or Volume Down)
 * twice within {@link #DOUBLE_PRESS_WINDOW_MS} (500 ms) triggers a camera launch if
 * not in a call, not playing audio, and not covered by the proximity sensor.
 */
public final class VolumeKeyCameraLogic {
    /** Exact stock Settings.Secure key (StrategyVolumeKeyLaunchCamera.QUICK_LAUNCH_CAMERA_KEY). */
    public static final String SETTING_KEY = "com.oplus.camera quick launch";
    /** Stock default is 0 (disabled). */
    public static final int DEFAULT_SETTING = 0;

    /** Exact stock double-press window (VOLUME_MAX_DELAY_TIME = 500 ms). */
    public static final long DOUBLE_PRESS_WINDOW_MS = 500L;
    /** Exact stock wake/proximity guard delay when camera_volume_quick_launch is absent (600 ms). */
    public static final long WAKE_DELAY_MS = 600L;
    /** Exact stock wakelock timeout (ACQUIRE_WAKE_TIME = 1000 ms). */
    public static final long WAKE_LOCK_MS = 1000L;

    /** Android KeyEvent keycodes mirrored as constants so core stays pure Java. */
    public static final int KEYCODE_VOLUME_UP = 24;
    public static final int KEYCODE_VOLUME_DOWN = 25;

    /** Exact stock launch intent flags: NEW_TASK | SINGLE_TOP | CLEAR_TOP (872415232). */
    public static final int LAUNCH_INTENT_FLAGS = 0x34000000;
    public static final String EXTRA_LAUNCH_TYPE = "android_camera_launch_type";
    public static final String EXTRA_LAUNCH_VALUE = "quick_launch_from_framework";

    public static final String ACTION_CAMERA_SECURE =
            "android.media.action.STILL_IMAGE_CAMERA_SECURE";
    public static final String ACTION_CAMERA =
            "android.media.action.STILL_IMAGE_CAMERA";

    public enum Decision {
        /** Ignore key; no gesture state change or launch. */
        IGNORE,
        /** First valid press recorded; arm proximity check if needed. */
        ARM_FIRST_PRESS,
        /** Second press within 500 ms passed all guards; launch camera. */
        LAUNCH_CAMERA
    }

    private long mLastVolumeUpTimeMs;
    private long mLastVolumeDownTimeMs;

    public void reset() {
        mLastVolumeUpTimeMs = 0L;
        mLastVolumeDownTimeMs = 0L;
    }

    public static boolean isAllowedInputDevice(
            String deviceName, boolean isExternal, Set<String> allowList) {
        if (isExternal || deviceName == null || deviceName.isEmpty()) {
            return false;
        }
        return allowList == null || allowList.isEmpty() || allowList.contains(deviceName);
    }

    public static String selectCameraAction(boolean keyguardSecure, boolean keyguardLocked) {
        return (keyguardSecure && keyguardLocked) ? ACTION_CAMERA_SECURE : ACTION_CAMERA;
    }

    /**
     * Evaluates a key event before queueing.
     *
     * @param keyCode key code
     * @param down true for ACTION_DOWN
     * @param repeatCount key repeat count
     * @param eventTimeMs monotonic key event timestamp in ms
     * @param interactive true if the display is interactive (screen on)
     * @param settingEnabled true if Settings.Secure["com.oplus.camera quick launch"] == 1
     * @param deviceAllowed true if internal allowed volume input device
     * @param inCall true if TelecomManager reports an active call
     * @param musicActive true if AudioManager reports active playback
     * @param proximityNear true if proximity sensor currently reads near
     */
    public Decision onKey(
            int keyCode,
            boolean down,
            int repeatCount,
            long eventTimeMs,
            boolean interactive,
            boolean settingEnabled,
            boolean deviceAllowed,
            boolean inCall,
            boolean musicActive,
            boolean proximityNear) {
        if (keyCode != KEYCODE_VOLUME_UP && keyCode != KEYCODE_VOLUME_DOWN) {
            reset();
            return Decision.IGNORE;
        }
        if (!down) {
            return Decision.IGNORE;
        }
        if (!settingEnabled || interactive || repeatCount != 0 || !deviceAllowed) {
            reset();
            return Decision.IGNORE;
        }

        if (keyCode == KEYCODE_VOLUME_UP) {
            mLastVolumeDownTimeMs = 0L;
            if (mLastVolumeUpTimeMs > 0L
                    && eventTimeMs >= mLastVolumeUpTimeMs
                    && (eventTimeMs - mLastVolumeUpTimeMs) <= DOUBLE_PRESS_WINDOW_MS) {
                mLastVolumeUpTimeMs = 0L;
                if (!inCall && !musicActive && !proximityNear) {
                    return Decision.LAUNCH_CAMERA;
                }
                return Decision.IGNORE;
            }
            mLastVolumeUpTimeMs = eventTimeMs;
            return Decision.ARM_FIRST_PRESS;
        }

        // KEYCODE_VOLUME_DOWN
        mLastVolumeUpTimeMs = 0L;
        if (mLastVolumeDownTimeMs > 0L
                && eventTimeMs >= mLastVolumeDownTimeMs
                && (eventTimeMs - mLastVolumeDownTimeMs) <= DOUBLE_PRESS_WINDOW_MS) {
            mLastVolumeDownTimeMs = 0L;
            if (!inCall && !musicActive && !proximityNear) {
                return Decision.LAUNCH_CAMERA;
            }
            return Decision.IGNORE;
        }
        mLastVolumeDownTimeMs = eventTimeMs;
        return Decision.ARM_FIRST_PRESS;
    }
}

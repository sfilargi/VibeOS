// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio.core;

/**
 * Pure policy for W7.33 camcorder microphone orientation switching.
 *
 * Matches stock OplusCamcorderSwitchMic.java:63-99 quantization and defaultMicConfig=2
 * (Multimedia_Daemon_List.xml:554-555), plus emits vendor_audiorecord_orientation=<angle>
 * consumed directly by vendor libaudiocorehal.qti.so OplusAudAlgoManager::setParameters.
 */
public final class CamcorderMicPolicy {
    public static final int ORIENTATION_UNKNOWN = -1;
    public static final int DEFAULT_MIC_CONFIG_MACAN = 2;

    private final int mDefaultMicConfig;
    private int mLastQuantizedAngle = ORIENTATION_UNKNOWN;

    public CamcorderMicPolicy() {
        this(DEFAULT_MIC_CONFIG_MACAN);
    }

    public CamcorderMicPolicy(int defaultMicConfig) {
        mDefaultMicConfig = defaultMicConfig;
    }

    /** Stock OplusCamcorderSwitchMic angle quantization into {0, 90, 180, 270}. */
    public static int quantizeOrientation(int rawDegrees) {
        if (rawDegrees == ORIENTATION_UNKNOWN || rawDegrees < 0) {
            return ORIENTATION_UNKNOWN;
        }
        return (((rawDegrees + 45) / 90) * 90) % 360;
    }

    /**
     * Stock SwitchMicConfig value (0 or 1) for a quantized orientation and config (1 or 2).
     * Returns -1 if config is disabled (not 1 or 2) or angle is unknown.
     */
    public static int switchMicConfigValue(int quantizedAngle, int defaultMicConfig) {
        if (quantizedAngle < 0) {
            return -1;
        }
        if (defaultMicConfig == 1) {
            return (quantizedAngle == 90) ? 1 : 0;
        }
        if (defaultMicConfig == 2) {
            return (quantizedAngle == 90) ? 0 : 1;
        }
        return -1;
    }

    /** Reset state when camera closes or screen turns off. */
    public void reset() {
        mLastQuantizedAngle = ORIENTATION_UNKNOWN;
    }

    /**
     * Process a raw orientation sensor reading while a camera is active and screen is on.
     *
     * @return the HAL parameter string ("vendor_audiorecord_orientation=<0|90|180|270>")
     *         when orientation changes, or null if unchanged / unknown.
     */
    public String onOrientationChanged(int rawDegrees) {
        int q = quantizeOrientation(rawDegrees);
        if (q == ORIENTATION_UNKNOWN || q == mLastQuantizedAngle) {
            return null;
        }
        mLastQuantizedAngle = q;
        return "vendor_audiorecord_orientation=" + q;
    }

    public int getDefaultMicConfig() {
        return mDefaultMicConfig;
    }
}

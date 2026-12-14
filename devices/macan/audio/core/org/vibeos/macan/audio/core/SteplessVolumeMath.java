// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio.core;

/**
 * Reference implementation of stock macan stepless volume tables and persistence math,
 * mirroring the AudioService and SoundDoseHelper framework patch so host JUnit tests
 * verify every boundary condition and migration case.
 */
public final class SteplessVolumeMath {
    public static final int STEPLESS_FLAG = 0x1000;
    public static final int STEPLESS_MASK = 0x0FFF;
    public static final int STEPLESS_SCALE = 10;

    public static final int STREAM_VOICE_CALL = 0;
    public static final int STREAM_MUSIC = 3;

    public static final int[] MACAN_MAX_BASE = {7, 16, 16, 16, 16, 16, 15, 16, 16, 16, 15, 16};
    public static final int[] MACAN_MIN_BASE = {1, 0, 0, 0, 1, 0, 1, 0, 0, 0, 1, 0};
    public static final int[] MACAN_DEFAULT_BASE = {5, 14, 14, 10, 12, 11, 8, 16, 12, 12, 11, 10};

    private SteplessVolumeMath() {}

    public static int maxStreamVolume(int stream, int vcCallSteps, boolean stepless) {
        int max = MACAN_MAX_BASE[stream];
        if (stream == STREAM_VOICE_CALL && vcCallSteps > 0) {
            max = vcCallSteps;
        }
        if (stream == STREAM_MUSIC && stepless && max <= 100) {
            max *= STEPLESS_SCALE;
        }
        return max;
    }

    public static int defaultStreamVolume(int stream, int vcCallSteps, boolean stepless) {
        int def = MACAN_DEFAULT_BASE[stream];
        if (stream == STREAM_VOICE_CALL && vcCallSteps > 0) {
            def = (vcCallSteps * 3) / 4;
        }
        if (stream == STREAM_MUSIC && stepless && MACAN_MAX_BASE[stream] <= 100) {
            def *= STEPLESS_SCALE;
        }
        return def;
    }

    /** Encode public index (0..160) for Settings.System persistence on a stepless stream. */
    public static int encodePersistedIndex(int publicIndex, int vssIndexMax, boolean stepless) {
        if (stepless && vssIndexMax > 1000) {
            return publicIndex | STEPLESS_FLAG;
        }
        return publicIndex;
    }

    /**
     * Decode persisted Settings.System value back to a public index (0..160), handling
     * unset (-1), flagged stepless (val | 0x1000), and legacy 0..16 migration (* 10).
     */
    public static int decodePersistedIndex(
            int rawSettingValue, int defaultIndex, int vssIndexMax, boolean stepless) {
        if (rawSettingValue == -1) {
            return defaultIndex;
        }
        if (stepless && vssIndexMax > 1000) {
            if ((rawSettingValue & STEPLESS_FLAG) != 0) {
                return rawSettingValue & STEPLESS_MASK;
            }
            return rawSettingValue * STEPLESS_SCALE;
        }
        return rawSettingValue;
    }

    /** Key-press step in internal VSS space (10 = 1 public index; 100 = 10 public indices). */
    public static int keyStepVss(int vssIndexMax, boolean stepless) {
        return (stepless && vssIndexMax > 1000) ? 100 : 10;
    }

    /** Safe media volume index in VSS space (config * 10 normally, * 100 when stepless). */
    public static int safeMediaVolumeVss(int configSafeMediaIndex, boolean stepless) {
        return configSafeMediaIndex * (stepless ? 100 : 10);
    }
}

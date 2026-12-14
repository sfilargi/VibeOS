// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure policy for W7.31 audio HAL parameters on OnePlus 15R (macan).
 *
 * Emits only parameters verified to have real consumers in stock vendor HALs
 * (vendor/lib64/libopluspal.so and vendor/lib64/hw/libaudiocorehal.qti.so)
 * via our QTI VString ParameterParser bridge.
 */
public final class AudioParamsPolicy {
    public static final String KEY_SPEAKER_MUTE = "speaker_mute";
    public static final String KEY_AUDIO_DET_ENABLE = "audio_det_enable";
    public static final String KEY_INIT_ATLAS = "init_atlas";
    public static final String KEY_RINGER_MODE = "ringer_mode";
    public static final String KEY_RING_NOT_DUPLICATE_OUTPUT = "ring_not_duplicate_output";
    public static final String KEY_VOICE_CALL_NC_ENABLED = "op_voice_call_nc_enabled";
    public static final String KEY_VOICE_CALL_NC_STATE = "update_voice_call_nc_state";

    /** Stock AudioManager mode constants (avoiding android.media imports in core/). */
    public static final int MODE_NORMAL = 0;
    public static final int MODE_RINGTONE = 1;
    public static final int MODE_IN_CALL = 2;
    public static final int MODE_IN_COMMUNICATION = 3;

    /** Stock AudioDeviceInfo type constants relevant to Voice Isolation v2. */
    public static final int DEVICE_BUILTIN_EARPIECE = 1;
    public static final int DEVICE_BUILTIN_SPEAKER = 2;

    /** Delay (ms) before re-sending audio_det_enable after audioserver restart, matching stock. */
    public static final long AUDIO_SERVER_RESTART_DETECT_DELAY_MS = 30_000L;

    public static final class Snapshot {
        public final boolean underWaterCameraActive;
        public final int ringerMode;
        public final boolean ringNotDuplicateOutput;
        public final boolean voiceIsolationEnabled;
        public final boolean voiceIsolationActive;
        public final boolean audioDetectEnabled;

        public Snapshot(
                boolean underWaterCameraActive,
                int ringerMode,
                boolean ringNotDuplicateOutput,
                boolean voiceIsolationEnabled,
                boolean voiceIsolationActive,
                boolean audioDetectEnabled) {
            this.underWaterCameraActive = underWaterCameraActive;
            this.ringerMode = ringerMode;
            this.ringNotDuplicateOutput = ringNotDuplicateOutput;
            this.voiceIsolationEnabled = voiceIsolationEnabled;
            this.voiceIsolationActive = voiceIsolationActive;
            this.audioDetectEnabled = audioDetectEnabled;
        }
    }

    private AudioParamsPolicy() {}

    /**
     * Exact boot-time HAL parameter sequence matching stock OplusAtlasService.onCreate()
     * (speaker_mute=Off, audio_det_enable=1, init_atlas=1) and AudioServiceExtImpl init
     * (ringer_mode, ring_not_duplicate_output, op_voice_call_nc_enabled, update_voice_call_nc_state).
     */
    public static List<String> bootParameters(Snapshot s) {
        List<String> out = new ArrayList<>(7);
        out.add(speakerMuteParam(s.underWaterCameraActive));
        out.add(ringerModeParam(s.ringerMode));
        out.add(ringNotDuplicateOutputParam(s.ringNotDuplicateOutput));
        out.add(voiceIsolationEnabledParam(s.voiceIsolationEnabled));
        out.add(voiceIsolationStateParam(s.voiceIsolationActive));
        out.add(audioDetectEnableParam(s.audioDetectEnabled));
        out.add(KEY_INIT_ATLAS + "=1");
        return Collections.unmodifiableList(out);
    }

    /**
     * Immediate parameter re-sync when audioserver restarts (audio_det_enable is re-sent
     * separately after AUDIO_SERVER_RESTART_DETECT_DELAY_MS, matching stock).
     */
    public static List<String> audioServerRestartImmediateParameters(Snapshot s) {
        List<String> out = new ArrayList<>(6);
        out.add(speakerMuteParam(s.underWaterCameraActive));
        out.add(ringerModeParam(s.ringerMode));
        out.add(ringNotDuplicateOutputParam(s.ringNotDuplicateOutput));
        out.add(voiceIsolationEnabledParam(s.voiceIsolationEnabled));
        out.add(voiceIsolationStateParam(s.voiceIsolationActive));
        out.add(KEY_INIT_ATLAS + "=1");
        return Collections.unmodifiableList(out);
    }

    public static String speakerMuteParam(boolean mute) {
        return KEY_SPEAKER_MUTE + "=" + (mute ? "On" : "Off");
    }

    public static String ringerModeParam(int ringerMode) {
        int clamped = Math.max(0, Math.min(2, ringerMode));
        return KEY_RINGER_MODE + "=" + clamped;
    }

    public static String ringNotDuplicateOutputParam(boolean btOnly) {
        return KEY_RING_NOT_DUPLICATE_OUTPUT + "=" + (btOnly ? "1" : "0");
    }

    public static String audioDetectEnableParam(boolean enabled) {
        return KEY_AUDIO_DET_ENABLE + "=" + (enabled ? "1" : "0");
    }

    public static String voiceIsolationEnabledParam(boolean enabled) {
        return KEY_VOICE_CALL_NC_ENABLED + "=" + (enabled ? "1" : "0");
    }

    public static String voiceIsolationStateParam(boolean active) {
        return KEY_VOICE_CALL_NC_STATE + "=" + (active ? "1" : "0");
    }

    /**
     * Stock AudioServiceExtImpl voice_isolation_support_v2 evaluation:
     * active only during MODE_IN_CALL or MODE_IN_COMMUNICATION when the user switch is on,
     * super power-save mode is off, and output is earpiece or speaker.
     */
    public static boolean computeVoiceIsolationActive(
            boolean userEnabled,
            boolean superPowerSave,
            int audioMode,
            int activeOutputDeviceType) {
        if (!userEnabled || superPowerSave) {
            return false;
        }
        boolean inCallOrVoip = (audioMode == MODE_IN_CALL || audioMode == MODE_IN_COMMUNICATION);
        if (!inCallOrVoip) {
            return false;
        }
        return activeOutputDeviceType == DEVICE_BUILTIN_EARPIECE
                || activeOutputDeviceType == DEVICE_BUILTIN_SPEAKER;
    }
}

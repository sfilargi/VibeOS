// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio.core;

/**
 * Pure state machine implementing stock OplusMuteOnCall (OplusAtlasService.apk):
 * mutes STREAM_MUSIC during cellular calls (RINGING / OFFHOOK) when music is active
 * and restores it on IDLE, using stock's exact delays and headset/Bluetooth exemptions.
 */
public final class MuteOnCallPolicy {
    public static final int CALL_STATE_IDLE = 0;
    public static final int CALL_STATE_RINGING = 1;
    public static final int CALL_STATE_OFFHOOK = 2;

    public static final int MODE_NORMAL = 0;

    /** Stock OplusMuteOnCall.java delays. */
    public static final long SPEAKER_MUTE_DELAY_MS = 500L;
    public static final long IDLE_UNMUTE_NON_NORMAL_DELAY_MS = 200L;

    public enum ActionType {
        NONE,
        MUTE_NOW,
        MUTE_DELAYED,
        UNMUTE_NOW,
        UNMUTE_DELAYED
    }

    public static final class Decision {
        public final ActionType action;
        public final long delayMs;

        public Decision(ActionType action, long delayMs) {
            this.action = action;
            this.delayMs = delayMs;
        }
    }

    private boolean mMutedByPolicy;

    public boolean isMutedByPolicy() {
        return mMutedByPolicy;
    }

    /**
     * Evaluate a call state transition and return the action to schedule.
     */
    public Decision onCallStateChanged(
            boolean featureEnabled,
            int callState,
            boolean musicActive,
            boolean musicAlreadyMuted,
            boolean wiredHeadsetConnected,
            boolean btAudioActive,
            int audioMode) {
        if (callState == CALL_STATE_IDLE) {
            if (!mMutedByPolicy) {
                return new Decision(ActionType.NONE, 0L);
            }
            if (audioMode == MODE_NORMAL) {
                return new Decision(ActionType.UNMUTE_NOW, 0L);
            }
            return new Decision(ActionType.UNMUTE_DELAYED, IDLE_UNMUTE_NON_NORMAL_DELAY_MS);
        }

        if (!featureEnabled || mMutedByPolicy || musicAlreadyMuted || !musicActive) {
            return new Decision(ActionType.NONE, 0L);
        }

        // Stock exemptions:
        // - RINGING with wired headset or BT headset: do not mute music
        // - OFFHOOK with BT SCO/A2DP active: do not mute music
        if (callState == CALL_STATE_RINGING && (wiredHeadsetConnected || btAudioActive)) {
            return new Decision(ActionType.NONE, 0L);
        }
        if (callState == CALL_STATE_OFFHOOK && btAudioActive) {
            return new Decision(ActionType.NONE, 0L);
        }

        if (wiredHeadsetConnected) {
            return new Decision(ActionType.MUTE_NOW, 0L);
        }
        return new Decision(ActionType.MUTE_DELAYED, SPEAKER_MUTE_DELAY_MS);
    }

    /** Called when a MUTE_NOW or MUTE_DELAYED actually mutes STREAM_MUSIC. */
    public boolean commitMute(boolean musicStillActive, boolean musicAlreadyMuted) {
        if (mMutedByPolicy || musicAlreadyMuted || !musicStillActive) {
            return false;
        }
        mMutedByPolicy = true;
        return true;
    }

    /** Called when an UNMUTE_NOW or UNMUTE_DELAYED unmutes STREAM_MUSIC. */
    public boolean commitUnmute() {
        if (!mMutedByPolicy) {
            return false;
        }
        mMutedByPolicy = false;
        return true;
    }
}

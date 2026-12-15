// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.callvoice.core;

import java.util.Collection;

/**
 * Pure state machine and HAL parameter policy for stock OxygenOS Voice Isolation v2
 * ("Clear Voice", backlog W1.5) on OnePlus 15R (macan).
 *
 * Mirrors stock {@code AudioServiceExtImpl.oplusJudgeVocalProminence()},
 * {@code oplusSetVocalProminence()}, {@code notifyNcStatetoHal()},
 * {@code updateVPSwitchtoHal()}, and {@code AudioService.onUpdateAudioMode()}.
 */
public final class VoiceIsolationPolicy {

    /** Vendor HAL parameter keys consumed by libaudiocorehal.qti.so OplusModulePrimary. */
    public static final String PARAM_SWITCH_ENABLED = "op_voice_call_nc_enabled";
    public static final String PARAM_STATE_ACTIVE = "update_voice_call_nc_state";

    /** Stock AudioManager mode constants (plain-Java mirrors for host tests). */
    public static final int MODE_NORMAL = 0;
    public static final int MODE_RINGTONE = 1;
    public static final int MODE_IN_CALL = 2;
    public static final int MODE_IN_COMMUNICATION = 3;

    /** Stock TelephonyManager call state constants. */
    public static final int CALL_STATE_IDLE = 0;
    public static final int CALL_STATE_RINGING = 1;
    public static final int CALL_STATE_OFFHOOK = 2;

    /** Native AudioSystem.DEVICE_OUT_* bitmask constants for STREAM_VOICE_CALL. */
    public static final int DEVICE_OUT_EARPIECE = 0x1;
    public static final int DEVICE_OUT_SPEAKER = 0x2;
    public static final int DEVICE_OUT_WIRED_HEADSET = 0x4;
    public static final int DEVICE_OUT_WIRED_HEADPHONE = 0x8;
    public static final int DEVICE_OUT_BLUETOOTH_SCO = 0x10;
    public static final int DEVICE_OUT_BLUETOOTH_SCO_HEADSET = 0x20;
    public static final int DEVICE_OUT_BLUETOOTH_SCO_CARKIT = 0x40;
    public static final int DEVICE_OUT_USB_HEADSET = 0x4000000;
    public static final int DEVICE_OUT_BLE_HEADSET = 0x20000000;

    private static final int SUPPORTED_VOICE_OUT_MASK =
            DEVICE_OUT_EARPIECE | DEVICE_OUT_SPEAKER;

    private static final int UNSUPPORTED_HEADSET_OUT_MASK =
            DEVICE_OUT_WIRED_HEADSET
                    | DEVICE_OUT_WIRED_HEADPHONE
                    | DEVICE_OUT_BLUETOOTH_SCO
                    | DEVICE_OUT_BLUETOOTH_SCO_HEADSET
                    | DEVICE_OUT_BLUETOOTH_SCO_CARKIT
                    | DEVICE_OUT_USB_HEADSET
                    | DEVICE_OUT_BLE_HEADSET;

    /** AudioDeviceInfo.TYPE_* constants (matching stock VoiceCallNcSettingsHelper). */
    public static final int DEVICE_TYPE_UNKNOWN = 0;
    public static final int DEVICE_TYPE_BUILTIN_EARPIECE = 1;
    public static final int DEVICE_TYPE_BUILTIN_SPEAKER = 2;
    public static final int DEVICE_TYPE_WIRED_HEADSET = 3;
    public static final int DEVICE_TYPE_WIRED_HEADPHONES = 4;
    public static final int DEVICE_TYPE_BLUETOOTH_SCO = 7;
    public static final int DEVICE_TYPE_USB_HEADSET = 22;
    public static final int DEVICE_TYPE_BLE_HEADSET = 26;

    /**
     * Exact stock timings from AudioService / AudioServiceExtImpl:
     *  - 500 ms debounce for MSG_OTHER_CHECK_VOCAL_PROMINENCE (116/117)
     *  - 2000 ms delayed switch sync for MSG 170 (updateVPSwitchtoHal)
     *  - 3000 ms follow-up NC-off broadcast for MSG 171 (sendVocalProminenceBroadcast)
     */
    public static final long EVAL_DEBOUNCE_MS = 500L;
    public static final long SWITCH_HAL_SYNC_DELAY_MS = 2_000L;
    public static final long DEACTIVATE_REBROADCAST_DELAY_MS = 3_000L;

    public static final class Evaluation {
        public final boolean halActive;
        public final boolean uiActive;
        public final String activePackage;
        public final boolean unsupportedHeadsetInCall;

        public Evaluation(
                boolean halActive,
                boolean uiActive,
                String activePackage,
                boolean unsupportedHeadsetInCall) {
            this.halActive = halActive;
            this.uiActive = uiActive;
            this.activePackage = activePackage;
            this.unsupportedHeadsetInCall = unsupportedHeadsetInCall;
        }
    }

    /** Sentinel user id indicating no user currently holds a posted notification. */
    public static final int USER_NONE = -10000;

    /** Result of evaluating a per-user notification transition. */
    public static final class NotificationAction {
        public final int cancelUserId;
        public final int showUserId;

        public NotificationAction(int cancelUserId, int showUserId) {
            this.cancelUserId = cancelUserId;
            this.showUserId = showUserId;
        }
    }

    /**
     * Tracks which user currently has a Clear Voice notification posted so
     * multi-user switches cancel the previous user's notification and re-post
     * to the active foreground user cleanly.
     */
    public static final class UserNotificationTracker {
        private int mPostedUserId = USER_NONE;

        public NotificationAction update(boolean shouldShow, int currentUserId) {
            if (shouldShow) {
                if (mPostedUserId == currentUserId) {
                    return new NotificationAction(USER_NONE, USER_NONE);
                }
                int prev = mPostedUserId;
                mPostedUserId = currentUserId;
                return new NotificationAction(prev, currentUserId);
            }
            if (mPostedUserId == USER_NONE) {
                return new NotificationAction(USER_NONE, USER_NONE);
            }
            int prev = mPostedUserId;
            mPostedUserId = USER_NONE;
            return new NotificationAction(prev, USER_NONE);
        }

        public int clear() {
            int prev = mPostedUserId;
            mPostedUserId = USER_NONE;
            return prev;
        }

        public void markPosted(int userId) {
            mPostedUserId = userId;
        }

        public int postedUserId() {
            return mPostedUserId;
        }
    }

    /**
     * Stateful deduplicator matching stock AudioServiceExtImpl's mLastVocalProminenceHalState
     * and mLastVocalProminenceDbState, with clean reset on audioserver restart.
     */
    public static final class HalSyncTracker {
        private Boolean mLastSwitchSent;
        private Boolean mLastHalStateSent;
        private boolean mLastDbStatePublished;

        public String nextSwitchParam(boolean userEnabled) {
            if (mLastSwitchSent != null && mLastSwitchSent.booleanValue() == userEnabled) {
                return null;
            }
            mLastSwitchSent = userEnabled;
            return switchParam(userEnabled);
        }

        public String nextStateParam(boolean halActive) {
            if (mLastHalStateSent != null && mLastHalStateSent.booleanValue() == halActive) {
                return null;
            }
            mLastHalStateSent = halActive;
            return stateParam(halActive);
        }

        /**
         * Returns true iff Settings.Global.op_voice_call_nc_state and
         * ACTION_AUDIO_NCSTATE_UPDATE must be updated for a DB state transition.
         */
        public boolean consumeDbStateChange(boolean uiActive) {
            if (mLastDbStatePublished == uiActive) {
                return false;
            }
            mLastDbStatePublished = uiActive;
            return true;
        }

        public boolean isLastDbStateActive() {
            return mLastDbStatePublished;
        }

        /**
         * Called on AudioServerStateCallback.onAudioServerUp(): forces the next
         * switch and active-state evaluations to re-emit to the freshly restarted HAL
         * without disturbing the published DB state.
         */
        public void resetHalCacheForRestart() {
            mLastSwitchSent = null;
            mLastHalStateSent = null;
        }
    }

    private VoiceIsolationPolicy() {}

    public static String switchParam(boolean enabled) {
        return PARAM_SWITCH_ENABLED + "=" + (enabled ? "1" : "0");
    }

    public static String stateParam(boolean active) {
        return PARAM_STATE_ACTIVE + "=" + (active ? "1" : "0");
    }

    /**
     * Returns the SharedPreferences key in user 0's CE storage used to persist the
     * per-user one-time unsupported-headset notice flag without crossing Linux DAC
     * boundaries into secondary users' 0700 data directories.
     */
    public static String firstHeadsetPrefKey(String baseKey, int userId) {
        return userId == 0 ? baseKey : baseKey + "_" + userId;
    }

    /**
     * Stock AudioService.onUpdateAudioMode (DEX pc 01fb..021f): mode transitions to
     * MODE_NORMAL or MODE_RINGTONE deactivate Voice Isolation immediately (0 ms).
     */
    public static boolean shouldDeactivateImmediately(int audioMode) {
        return audioMode == MODE_NORMAL || audioMode == MODE_RINGTONE;
    }

    /**
     * Voice Isolation v2 supports earpiece and speaker only (no wired/USB/BT/BLE headset).
     * Prefers the native STREAM_VOICE_CALL device bitmask (matching stock getDeviceForStream(0));
     * falls back to AudioDeviceInfo communication device type when mask is 0.
     */
    public static boolean isSupportedOutputRoute(int voiceStreamDeviceMask, int commDeviceType) {
        if (voiceStreamDeviceMask != 0) {
            return (voiceStreamDeviceMask & SUPPORTED_VOICE_OUT_MASK) != 0
                    && (voiceStreamDeviceMask & ~SUPPORTED_VOICE_OUT_MASK) == 0;
        }
        return commDeviceType == DEVICE_TYPE_BUILTIN_EARPIECE
                || commDeviceType == DEVICE_TYPE_BUILTIN_SPEAKER;
    }

    /**
     * True when the active call output is a headset type unsupported by Clear Voice v2
     * (matching stock VoiceCallNcSettingsHelper.isNotSupportDeviceFirstCommunication:
     * types 3, 4, 7, 22, 26 or matching AudioSystem.DEVICE_OUT_* headset bits).
     */
    public static boolean isUnsupportedHeadsetRoute(int voiceStreamDeviceMask, int commDeviceType) {
        if (voiceStreamDeviceMask != 0) {
            return (voiceStreamDeviceMask & UNSUPPORTED_HEADSET_OUT_MASK) != 0;
        }
        return commDeviceType == DEVICE_TYPE_WIRED_HEADSET
                || commDeviceType == DEVICE_TYPE_WIRED_HEADPHONES
                || commDeviceType == DEVICE_TYPE_BLUETOOTH_SCO
                || commDeviceType == DEVICE_TYPE_USB_HEADSET
                || commDeviceType == DEVICE_TYPE_BLE_HEADSET;
    }

    /**
     * Evaluates whether Voice Isolation v2 should be active in the vendor HAL and
     * reported as active to UI listeners, matching stock AudioServiceExtImpl.
     *
     * @param userEnabled Settings.System.op_voice_call_nc_enabled == 1
     * @param superPowerSave Settings.System.super_powersave_mode_state == 1
     * @param audioMode AudioManager.getMode()
     * @param callState TelephonyManager call state (IDLE/RINGING/OFFHOOK)
     * @param voiceStreamDeviceMask AudioManager.getDevicesForStream(STREAM_VOICE_CALL)
     * @param commDeviceType AudioManager.getCommunicationDevice().getType() or 0
     * @param activeRecordingPackages package names of active non-silenced mic recordings
     * @param enforceWhitelist true for stock 45-package vocalprominence-whitelist.xml gating
     */
    public static Evaluation evaluate(
            boolean userEnabled,
            boolean superPowerSave,
            int audioMode,
            int callState,
            int voiceStreamDeviceMask,
            int commDeviceType,
            Collection<String> activeRecordingPackages,
            boolean enforceWhitelist) {
        boolean inCall = (audioMode == MODE_IN_CALL);
        boolean inComm = (audioMode == MODE_IN_COMMUNICATION);
        if (!inCall && !inComm) {
            return new Evaluation(false, false, "", false);
        }

        boolean unsupportedHeadset = isUnsupportedHeadsetRoute(voiceStreamDeviceMask, commDeviceType);
        boolean supportedRoute = isSupportedOutputRoute(voiceStreamDeviceMask, commDeviceType);

        if (!userEnabled || superPowerSave) {
            return new Evaluation(false, false, "", false);
        }

        if (!supportedRoute) {
            // In stock VoiceCallNcStateReceiver, first-time headset prompt triggers when
            // user enabled Clear Voice, is in an active call/VoIP, and output is a headset.
            boolean activeCallForHeadsetNotice =
                    (inCall && callState == CALL_STATE_OFFHOOK)
                            || (inComm && findMatchingVoipPackage(activeRecordingPackages, enforceWhitelist) != null);
            return new Evaluation(false, false, "", unsupportedHeadset && activeCallForHeadsetNotice);
        }

        if (inCall) {
            // Stock AudioServiceExtImpl.java:3688-3697:
            // HAL activates as soon as MODE_IN_CALL is on earpiece/speaker so DSP graph
            // switches before/as speech begins; UI indicator waits for OFFHOOK (mCallstate == 2).
            boolean uiActive = (callState == CALL_STATE_OFFHOOK);
            return new Evaluation(true, uiActive, VoiceIsolationWhitelist.TELECOM_PACKAGE, false);
        }

        // MODE_IN_COMMUNICATION (VoIP): requires an active non-silenced mic recording
        // matching the stock vocalprominence-whitelist.xml (or any app if whitelist disabled).
        String matchedPkg = findMatchingVoipPackage(activeRecordingPackages, enforceWhitelist);
        if (matchedPkg == null) {
            return new Evaluation(false, false, "", false);
        }
        return new Evaluation(true, true, matchedPkg, false);
    }

    private static String findMatchingVoipPackage(
            Collection<String> activeRecordingPackages, boolean enforceWhitelist) {
        if (activeRecordingPackages == null || activeRecordingPackages.isEmpty()) {
            return null;
        }
        for (String pkg : activeRecordingPackages) {
            if (pkg == null || pkg.isEmpty()) {
                continue;
            }
            if (!enforceWhitelist || VoiceIsolationWhitelist.contains(pkg)) {
                return pkg;
            }
        }
        return null;
    }
}

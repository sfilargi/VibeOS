// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

/**
 * Pure-Java state machine for stock's flashlight high-temperature protection (spec
 * review/torch-heat-spec-2026-12-14.md): Battery.apk's TorchControl (rb/r.java) +
 * oplus-services' TorchManagerService.
 *
 * Two tiers driven by horae's thermal policy row:
 * - Soft tier (disTorch == 1, oplus.camera.torch = 1; gear >= 12 on macan): when the torch
 *   is on, post a 30 s warning notification ("Turn off now") and turn the torch off after
 *   30 s, then post the "turned off" notification.
 * - Hard tier (restrict == 5, oplus_settings_hightemp_protect = 1; gear >= 14 on macan):
 *   set flashlight_hide_icon = 1, post the "unavailable" notification, and immediately turn
 *   the torch off (including if re-enabled while still in hard protection).
 *
 * On cooling or startup, keys and timers are always cleared so the torch is never left stuck.
 */
final class TorchHeatLogic {
    /** Stock TorchManagerService.HIGH_TEMPERATURE_DISABLE_FLASH_COUNTDOWN_TIME (30 s). */
    static final int COUNTDOWN_SECONDS = 30;
    static final long COUNTDOWN_MS = COUNTDOWN_SECONDS * 1000L;

    interface Host {
        /** Turn off any active torch via CameraManager.setTorchMode(id, false). Returns true if a call was attempted. */
        boolean setTorchOff();
        /** Notify horae (IHoraeService tx 19) of the aggregate torch on/off state. */
        void reportHoraeTorch(boolean on);
        void putCameraTorch(int value);
        void putFlashlightHideIcon(int value);
        void notifyCountdown(int seconds);
        void notifyUnavailable();
        void notifyTurnedOff();
        void cancelNotifyIn();
        void cancelNotifyOut();
        void scheduleOff(long delayMs);
        void cancelScheduledOff();
    }

    private final Host mHost;
    private int mLastCameraTorch = -1;
    private boolean mTorchOn;
    private boolean mHoraeTorchOn;
    private boolean mDisTorch;
    private boolean mHighTempProtect;
    private boolean mCountdownActive;
    private boolean mTurnedOffByUs;
    private boolean mNotifyInShown;
    private boolean mNotifyOutShown;

    TorchHeatLogic(Host host) {
        mHost = host;
    }

    /** Reset persisted keys at startup so a prior crash/reboot never leaves torch blocked. */
    void onStart() {
        mLastCameraTorch = 0;
        mHost.putCameraTorch(0);
        mHost.putFlashlightHideIcon(0);
    }

    /** Called from Thermal.steps() on every policy evaluation. */
    void onPolicy(int disTorch, boolean highTempProtect) {
        int norm = disTorch < 0 ? 0 : disTorch;
        if (norm != mLastCameraTorch) {
            mLastCameraTorch = norm;
            mHost.putCameraTorch(norm);
        }

        boolean newDisTorch = norm == 1;
        boolean protectChanged = highTempProtect != mHighTempProtect;
        if (protectChanged) {
            mHighTempProtect = highTempProtect;
            if (mHighTempProtect) {
                enterHighTempProtect();
            } else {
                exitHighTempProtect();
            }
        }

        if (newDisTorch != mDisTorch) {
            mDisTorch = newDisTorch;
            if (!mDisTorch && !mHighTempProtect) {
                mHost.putFlashlightHideIcon(0);
            }
            if (!mHighTempProtect) {
                if (mDisTorch) {
                    if (mTorchOn && !mCountdownActive && !mNotifyInShown) {
                        startCountdown();
                    }
                } else {
                    cancelCountdownAndNotifyIn();
                    cancelNotifyOut();
                }
            }
        }
    }

    /** Called when CameraManager.TorchCallback reports a torch on/off transition. */
    void onTorchChanged(boolean enabled) {
        mTorchOn = enabled;
        setHoraeTorch(enabled);
        if (!enabled) {
            if (mTurnedOffByUs) {
                mTurnedOffByUs = false;
            } else if (!mHighTempProtect) {
                cancelCountdownAndNotifyIn();
            }
            return;
        }
        // Torch just turned on.
        mTurnedOffByUs = false;
        cancelNotifyOut();
        if (mHighTempProtect) {
            // AOSP SystemUI does not read flashlight_hide_icon; enforce stock's hard block here.
            if (!mNotifyInShown) {
                mNotifyInShown = true;
                mHost.notifyUnavailable();
            }
            turnOffTorch();
        } else if (mDisTorch && !mCountdownActive && !mNotifyInShown) {
            startCountdown();
        }
    }

    /** Called if CameraManager.setTorchMode(false) throws (e.g. camera in use). */
    void onTorchOffFailed() {
        mTurnedOffByUs = false;
        mTorchOn = false;
        setHoraeTorch(false);
    }

    /** 30 s timer fired (stock MSG_NOTIFY_OUT -> handleNotifyOut). */
    void onCountdownExpired() {
        if (!mCountdownActive) {
            return;
        }
        mCountdownActive = false;
        if (mTorchOn) {
            turnOffTorch();
        }
        cancelNotifyIn();
        mNotifyOutShown = true;
        mHost.notifyTurnedOff();
    }

    /** User tapped "Turn off now" on the warning notification (stock NOTIFY_ACTION). */
    void onUserCloseNow() {
        cancelScheduledOff();
        if (mTorchOn) {
            turnOffTorch();
        }
        if (!mHighTempProtect) {
            cancelNotifyIn();
        }
    }

    boolean isTorchOn() {
        return mTorchOn;
    }

    boolean isCountdownActive() {
        return mCountdownActive;
    }

    boolean isHighTempProtect() {
        return mHighTempProtect;
    }

    private void enterHighTempProtect() {
        cancelScheduledOff();
        mHost.putFlashlightHideIcon(1);
        mNotifyInShown = true;
        mHost.notifyUnavailable();
        if (mTorchOn) {
            turnOffTorch();
        }
    }

    private void exitHighTempProtect() {
        cancelCountdownAndNotifyIn();
        cancelNotifyOut();
        mHost.putFlashlightHideIcon(0);
    }

    private void startCountdown() {
        mCountdownActive = true;
        mNotifyInShown = true;
        mHost.notifyCountdown(COUNTDOWN_SECONDS);
        mHost.scheduleOff(COUNTDOWN_MS);
    }

    private void turnOffTorch() {
        if (mHost.setTorchOff()) {
            mTurnedOffByUs = true;
        }
    }

    private void setHoraeTorch(boolean on) {
        if (on != mHoraeTorchOn) {
            mHoraeTorchOn = on;
            mHost.reportHoraeTorch(on);
        }
    }

    private void cancelScheduledOff() {
        if (mCountdownActive) {
            mCountdownActive = false;
            mHost.cancelScheduledOff();
        }
    }

    private void cancelCountdownAndNotifyIn() {
        cancelScheduledOff();
        cancelNotifyIn();
    }

    private void cancelNotifyIn() {
        if (mNotifyInShown) {
            mNotifyInShown = false;
            mHost.cancelNotifyIn();
        }
    }

    private void cancelNotifyOut() {
        if (mNotifyOutShown) {
            mNotifyOutShown = false;
            mHost.cancelNotifyOut();
        }
    }
}

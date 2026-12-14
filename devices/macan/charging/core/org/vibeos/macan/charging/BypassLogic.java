// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

/**
 * Bypass charging's decisions, event for event as stock's BypassChargeController (a9/a.java;
 * spec A.4). The Android side feeds the events and carries out what {@link Out} is told.
 */
final class BypassLogic {
    /** a9/a: every "switch=1" re-arms a 180 s watchdog. */
    static final long WATCHDOG_MS = 180_000L;
    /** bypass_charge_status (common/plc) value that means the kernel timed out. */
    static final int STATUS_TIMEOUT = 5;

    interface Out {
        /** setChgConfig(25, "1+switch=<on>", 2). */
        void send(boolean on, String reason);
        /** bypass_charge_state = 0. */
        void stateOff();
        void postNotification();
        void cancelNotification();
        void armWatchdog(long delayMs);
        void cancelWatchdog();
        /** The switch changed: suspend or re-arm the charge protections (a9/a D()). */
        void couplingChanged(boolean bypassOn);
    }

    private final Out mOut;
    private boolean mOn;          // f238k == 1
    private int mValue;           // f239l
    private int mLevel;           // f235h
    private boolean mInteractive; // f240m
    private int mPlug;            // f236i
    private int mStatus;          // f237j, bypass_charge_status
    private boolean mActive;      // f243p, the last send was "switch=1"
    private boolean mUser0;       // f242o

    BypassLogic(Out out, int state, int value, boolean interactive, boolean user0) {
        mOut = out;
        mOn = state == 1;
        mValue = value;
        mInteractive = interactive;
        mUser0 = user0;
    }

    boolean active() {
        return mActive;
    }

    boolean on() {
        return mOn;
    }

    private boolean plugged() {
        return mPlug == 1 || mPlug == 2;
    }

    private void send(boolean on, String reason) {
        mOut.send(on, reason);
        if (on) {
            mActive = true;
            mOut.cancelWatchdog();
            mOut.armWatchdog(WATCHDOG_MS);
        } else {
            mActive = false;
            mOut.cancelWatchdog();
        }
    }

    /** Controller start (a9/a B()): the notification is back if the switch is on. */
    void start() {
        if (mOn) {
            mOut.postNotification();
        }
    }

    /** bypass_charge_state changed (observer b). */
    void onState(int state) {
        mOn = state == 1;
        if (mOn) {
            mOut.postNotification();
            if (mLevel >= mValue) {
                send(true, "switch on");
            }
        } else {
            mOut.cancelNotification();
            send(false, "switch off");
        }
        mOut.couplingChanged(mOn);
    }

    /** bypass_charge_value changed (observer c). */
    void onValue(int value) {
        mValue = value;
        if (mOn) {
            if (mLevel < mValue) {
                send(false, "switch level big");
            } else if (!mActive && mInteractive && plugged()) {
                send(true, "switch level small");
            }
        }
    }

    /** SCREEN_OFF (event 201); the send is for the main user only (handler msg 1, f242o). */
    void onScreenOff() {
        mInteractive = false;
        if (mActive && mUser0) {
            send(false, "screen off");
        }
    }

    /** SCREEN_ON (event 202); main user only (handler msg 2). */
    void onScreenOn() {
        mInteractive = true;
        if (mOn && plugged() && mLevel >= mValue && mUser0) {
            send(true, "screen on");
        }
    }

    /** ACTION_SHUTDOWN (event 203). */
    void onShutdown() {
        mOut.stateOff();
        send(false, "shutdown");
    }

    /** BATTERY_CHANGED level (event 204, y() and F()). */
    void onLevel(int level) {
        if (level == mLevel) {
            return;
        }
        mLevel = level;
        if (mLevel < mValue) {
            if (mActive) {
                send(false, "batterylevel small");
            }
        } else if (mInteractive && mOn && !mActive && plugged() && mUser0) {
            send(true, "batterylevel big");
        }
    }

    /** The ADDITIONAL_BATTERY_CHANGED extras stock reads (event 229, x()). */
    void onAdditional(int plug, int bypassStatus) {
        if (plug != mPlug) {
            mPlug = plug;
            if (!plugged()) {
                mOut.cancelNotification();
                mOut.stateOff();
                send(false, "plug out");
            }
        }
        if (bypassStatus != mStatus) {
            mStatus = bypassStatus;
            if (bypassStatus == STATUS_TIMEOUT) {
                send(mOn && plugged() && mLevel >= mValue && mUser0, "timeout");
            }
        }
    }

    /** The 180 s watchdog (z()). */
    void onWatchdog() {
        send(mOn && mInteractive && mLevel >= mValue && plugged(), "watchDog");
    }

    /** The current user changed (event 218, s()). */
    void onUser(boolean user0) {
        mUser0 = user0;
        if (mOn && plugged() && mLevel >= mValue) {
            send(mUser0, "user change");
        }
    }

    /** The notification's "Turn off" (oplus.intent.action.bypass_charge_close). */
    void onNotificationClose() {
        mOut.cancelNotification();
        mOut.stateOff();
        send(false, "noti off");
    }
}

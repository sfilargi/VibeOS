// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.content.Context;
import android.util.Log;

/**
 * Thin hardware charging-limit controller over {@code vendor.oplus.hardware.charger.ICharger}.
 * Defaults to 80% limit enabled (owner decision 2026-12-14) and releases the hold on unplug.
 */
final class ChargeLimitController {
    private static final String TAG = Charging.TAG;

    private final Charging mC;
    private final Context mCtx;
    private final ChargerHal mHal;
    private int mLimitLevel;
    private boolean mLimitHeld;

    ChargeLimitController(Charging c) {
        mC = c;
        mCtx = c.context;
        mHal = c.hal;
    }

    void start() {
        Keys.writeLimitDefaults(mCtx);
        mLimitLevel = Keys.limitLevel(mCtx);
        // Clear any stale hold left across a restart before re-evaluating.
        mHal.setChgConfig(ChgConfig.SET_CHG_UP_LIMIT_VALUE,
                ChgConfig.regularHold(false, mLimitLevel));
        Keys.put(mCtx, Keys.LIMIT_STATUS, 0);
        mLimitHeld = false;

        int sw = Keys.limitSwitch(mCtx);
        mHal.setChgConfig(ChgConfig.SET_CHG_UP_LIMIT_STATE,
                ChgConfig.chgUpLimitState(sw, mLimitLevel));
        if (sw == 1) {
            holdLimitIfDue();
        }

        mC.observe(Keys.LIMIT_SWITCH, this::onLimitSwitchChanged);
        mC.observe(Keys.LIMIT_LEVEL, this::onLimitLevelChanged);
    }

    private void onLimitSwitchChanged() {
        mLimitLevel = Keys.limitLevel(mCtx);
        int sw = Keys.limitSwitch(mCtx);
        if (sw != 1) {
            if (mLimitHeld) {
                releaseLimit();
            }
        } else {
            holdLimitIfDue();
        }
        mHal.setChgConfig(ChgConfig.SET_CHG_UP_LIMIT_STATE,
                ChgConfig.chgUpLimitState(sw, mLimitLevel));
    }

    private void onLimitLevelChanged() {
        mHal.setChgConfig(ChgConfig.SET_CHG_UP_LIMIT_STATE,
                ChgConfig.chgUpLimitState(0, mLimitLevel));
        mLimitLevel = Keys.limitLevel(mCtx);
        if (mLimitHeld) {
            releaseLimit();
        }
        int sw = Keys.limitSwitch(mCtx);
        mHal.setChgConfig(ChgConfig.SET_CHG_UP_LIMIT_STATE,
                ChgConfig.chgUpLimitState(sw, mLimitLevel));
        if (sw == 1) {
            holdLimitIfDue();
        }
    }

    void onBattery(int oldPlugged) {
        if (oldPlugged > 0 && mC.plugged <= 0 && mLimitHeld) {
            releaseLimit();
        }
        if (Keys.limitSwitch(mCtx) == 1) {
            holdLimitIfDue();
        }
    }

    private void holdLimitIfDue() {
        if (mLimitHeld || mLimitLevel >= 100 || mC.plugged <= 0 || mC.level < mLimitLevel) {
            return;
        }
        Log.i(TAG, "charge limit reached (" + mC.level + "% >= " + mLimitLevel + "%): holding");
        mHal.setChgConfig(ChgConfig.SET_CHG_UP_LIMIT_VALUE,
                ChgConfig.regularHold(true, mLimitLevel));
        Keys.put(mCtx, Keys.LIMIT_STATUS, 1);
        mLimitHeld = true;
    }

    private void releaseLimit() {
        Log.i(TAG, "releasing charge limit hold");
        mHal.setChgConfig(ChgConfig.SET_CHG_UP_LIMIT_VALUE,
                ChgConfig.regularHold(false, mLimitLevel));
        Keys.put(mCtx, Keys.LIMIT_STATUS, 0);
        mLimitHeld = false;
    }
}

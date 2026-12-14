// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.provider.Settings;
import android.util.Log;

/**
 * Stock's SmartChargeController (aa/a.java; spec A.1b): "Smart rapid charging". The switch
 * selects the HAL's hyper-charge table with setCustomSelectChgMode(3, on); while it is on,
 * a 65 W+ adapter is plugged in and nothing holds the charge, the "speed mode" lets the
 * thermal policy add speedChargeAdd to the cool-down level. Shown only if the device's
 * charger power (getChgConfig(2)) is at least 80 W.
 */
final class SmartRapid {
    private static final String TAG = Charging.TAG;
    /** aa/a G(): the adapter wattage from which speed mode applies. */
    static final int MIN_CPA_WATT = 65;
    /** ChargeUtil.u() >= 80: the feature is shown. */
    static final int MIN_DEVICE_POWER = 80;
    /** t6.g f20684d, f20685e, f20686f: guide limits. */
    private static final int GUIDE_MAX = 3;
    private static final int GUIDE_NEVER = -1;
    private static final long GUIDE_GAP_MS = 172_800_000L;   // 48 h
    private static final long GUIDE_LATE_MS = 604_800_000L;  // 7 days
    private static final int GUIDE_LOW_LEVEL = 20;

    private final Charging mC;
    private final Context mCtx;
    private boolean mSpeed;     // f268u == 3
    private Integer mDevicePower;

    SmartRapid(Charging c) {
        mC = c;
        mCtx = c.context;
    }

    /** ChargeUtil.u(), cached as stock does. */
    synchronized int devicePower() {
        if (mDevicePower == null || mDevicePower <= 0) {
            mDevicePower = ChgConfig.devicePower(mC.hal.getChgConfig(ChgConfig.GET_DEVICE_POWER));
        }
        return mDevicePower;
    }

    boolean visible() {
        return devicePower() >= MIN_DEVICE_POWER;
    }

    static boolean switchOn(Context c) {
        return Keys.get(c, Keys.RAPID_SWITCH, 0) == 1;
    }

    /** aa/a msg 100. */
    void start() {
        if (Keys.get(mCtx, Keys.RAPID_SWITCH, -1) == -1) {
            Keys.put(mCtx, Keys.RAPID_SWITCH, 0);
        }
        mC.hal.setCustomSelectChgMode(3, switchOn(mCtx));
        Keys.put(mCtx, Keys.SINGLE_SPEED, 0);
        mC.hal.setCustomSelectChgMode(4, false);
        mC.observe(Keys.RAPID_SWITCH, this::onSwitchChanged);
    }

    /** The UI's switch (f9/a j()): any use of it also sets the "opened" flag, ending the guide. */
    void setSwitch(boolean on) {
        Keys.put(mCtx, Keys.RAPID_SWITCH, on ? 1 : 0);
        Keys.put(mCtx, Keys.RAPID_OPENED, 1);
    }

    private void onSwitchChanged() {
        boolean on = switchOn(mCtx);
        mC.hal.setCustomSelectChgMode(3, on);
        if (on) {
            mC.notifier.cancel(Notifier.ID_RAPID_GUIDE);
        }
        updateSpeed();
    }

    /** aa/a G(): a 65 W+ adapter is plugged in. */
    private boolean fastAdapter() {
        return mC.cpaWatt >= MIN_CPA_WATT && (mC.plugged & 15) != 0;
    }

    /** aa/a J(): Smart charging may run (not single-speed, not bypass). */
    boolean protectionAllowed() {
        return Keys.get(mCtx, Keys.SINGLE_SPEED, 0) != 1 && !mC.bypass.logic.on();
    }

    boolean speedMode() {
        return mSpeed;
    }

    void updateSpeed() {
        boolean want = switchOn(mCtx) && fastAdapter()
                && mC.status != BatteryManager.BATTERY_STATUS_FULL
                && !mC.protection.smartHolding()
                && !mC.protection.limitHeld()
                && !mC.bypass.logic.on();
        if (want != mSpeed) {
            mSpeed = want;
            Log.i(TAG, "speed charge mode " + (want ? 3 : 0));
            mC.thermal.apply("speed mode");
        }
    }

    void onBattery(int oldPlugged, int oldStatus, int oldCpa) {
        updateSpeed();
        if (mC.cpaWatt != oldCpa && !switchOn(mCtx) && fastAdapter()) {
            maybeGuide();
        }
    }

    void onBypassChanged() {
        updateSpeed();
    }

    private SharedPreferences prefs() {
        return mCtx.createDeviceProtectedStorageContext().getSharedPreferences("charging", Context.MODE_PRIVATE);
    }

    /**
     * aa/a B(): the "Turn on Smart rapid charging" notification. Stock also waits for the
     * keyguard charging animation (Secure oplus_keyguard_charge_anim_show) to be gone; that
     * key is never set on VibeOS, so it reads as stock's default 0.
     */
    private void maybeGuide() {
        if (!visible() || Keys.get(mCtx, Keys.RAPID_OPENED, 0) == 1) {
            return;
        }
        if (Settings.Secure.getInt(mCtx.getContentResolver(), "oplus_keyguard_charge_anim_show", 0) != 0) {
            return;
        }
        SharedPreferences p = prefs();
        int times = p.getInt("smart_charge_notificate_times_guide_open", 0);
        long since = System.currentTimeMillis() - p.getLong("smart_charge_notificate_time_guide_open", 0L);
        if (times == GUIDE_NEVER) {
            return;
        }
        if (times < GUIDE_MAX && since > GUIDE_GAP_MS) {
            p.edit().putLong("smart_charge_notificate_time_guide_open", System.currentTimeMillis())
                    .putInt("smart_charge_notificate_times_guide_open", times + 1).apply();
            mC.notifier.rapidGuide(false);
        } else if (since > GUIDE_LATE_MS && mC.level <= GUIDE_LOW_LEVEL) {
            // The "trip coming up" variant is skipped on macan (one_key_power_save), as stock.
            p.edit().putLong("smart_charge_notificate_time_guide_open", System.currentTimeMillis()).apply();
            mC.notifier.rapidGuide(true);
        }
    }

    /** aa/a msg 118. */
    void onGuideNoMore() {
        mC.notifier.cancel(Notifier.ID_RAPID_GUIDE);
        prefs().edit().putInt("smart_charge_notificate_times_guide_open", GUIDE_NEVER).apply();
    }
}

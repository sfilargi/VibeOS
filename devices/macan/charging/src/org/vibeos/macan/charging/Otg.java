// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;

/**
 * OTG (spec A.12). Stock splits it over three components; VibeOS keeps all of it here:
 * <ul>
 * <li>Settings' switch: setPsyOtgSwitch("1"|"0"), then Global persist.sys.oplus.otg_support;
 *     its checked state is the kernel's (getPsyOtgSwitch() == 1) after setOtgRealState;</li>
 * <li>Settings' BootCompletedService: setOtgRealState at BOOT_COMPLETED, the only restore;</li>
 * <li>SystemUI's OtgHelper: turn OTG off after 10 minutes without a device.</li>
 * </ul>
 */
final class Otg {
    private static final String TAG = Charging.TAG;
    /** OtgHelper: 10 minutes without a device. */
    static final long AUTO_OFF_MS = 600_000L;

    private final Charging mC;
    private final Context mCtx;
    private int mOnline = -1;

    Otg(Charging c) {
        mC = c;
        mCtx = c.context;
    }

    // ---- Settings' half (also used by the switch provider, from any thread)

    static boolean isChecked(Context c) {
        setOtgRealState(c);
        return ChargerHal.get().getPsyOtgSwitch() == 1;
    }

    /** Settings' toggle. */
    static void setChecked(Context c, boolean on) {
        ChargerHal.get().setPsyOtgSwitch(on ? "1" : "0");
        Keys.putGlobal(c, Keys.GLOBAL_OTG, on ? 1 : 0);
    }

    /** Stock greys the switch out while a device is attached (online not -1 or 0). */
    static boolean deviceAttached() {
        int online = ChargerHal.get().getPsyOtgOnline();
        return online != -1 && online != 0;
    }

    /** Settings' setOtgRealState: make the kernel match the Global setting. */
    static void setOtgRealState(Context c) {
        int g = Keys.global(c, Keys.GLOBAL_OTG, -1);
        ChargerHal hal = ChargerHal.get();
        int h = hal.getPsyOtgSwitch();
        if (g != -1 && g != h) {
            hal.setPsyOtgSwitch(Integer.toString(g));
            int again = hal.getPsyOtgSwitch();
            if (again != g) {
                Log.w(TAG, "otg: kernel stays at " + again + ", setting follows");
                Keys.putGlobal(c, Keys.GLOBAL_OTG, again);
            }
        }
    }

    // ---- SystemUI's half

    void start() {
        Uri u = Keys.globalUri(Keys.GLOBAL_OTG);
        mCtx.getContentResolver().registerContentObserver(u, false,
                new android.database.ContentObserver(mC.handler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        onSettingChanged();
                    }
                });
        if (Keys.global(mCtx, Keys.GLOBAL_OTG, 0) == 1) {
            Log.i(TAG, "otg: restoreAlarm");
            arm();
        }
    }

    private void onSettingChanged() {
        if (mOnline != 1) {
            arm();
        } else {
            cancel();
        }
        OtgSwitchProvider.notifyChanged(mCtx);
    }

    /** OtgHelper on BATTERY_CHANGED: watch the online state. */
    void onBattery() {
        int online = mC.hal.getPsyOtgOnline();
        if (online == -1 || online == mOnline) {
            return;
        }
        mOnline = online;
        if (online == 0 && Keys.global(mCtx, Keys.GLOBAL_OTG, 0) == 1) {
            arm();
        } else if (online == 1) {
            cancel();
        }
    }

    private PendingIntent alarm() {
        return PendingIntent.getBroadcast(mCtx, 0, ActionReceiver.intent(mCtx, ActionReceiver.OTG_AUTO_OFF),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void arm() {
        mCtx.getSystemService(AlarmManager.class).setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + AUTO_OFF_MS, alarm());
    }

    private void cancel() {
        mCtx.getSystemService(AlarmManager.class).cancel(alarm());
    }

    /** The alarm: off only if no device is attached now. */
    void onAlarm() {
        int online = mC.hal.getPsyOtgOnline();
        Log.i(TAG, "otg: idle alarm, online " + online);
        if (online == 0) {
            mC.hal.setPsyOtgSwitch("0");
            Keys.putGlobal(mCtx, Keys.GLOBAL_OTG, 0);
        }
    }
}

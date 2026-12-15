// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.TetheringManager;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.UserHandle;
import android.util.Log;
import android.util.Xml;
import android.view.WindowManager;

import org.xmlpull.v1.XmlPullParser;

import java.io.FileInputStream;
import java.io.InputStream;
import java.util.List;

/**
 * Thermal charge levels and high-temperature protection (spec A.5; thermal-side.md): the
 * Battery app's ThermalControlCenter, ThermalControlUtils.D1 and ThermalHandler, for the
 * inputs VibeOS has.
 *
 * The level D comes from horae's listener; gear = D + the power-mode offset; the stock odm
 * policy file gives the row for the gear in the table that applies (screen, call, foreground
 * package); its charge and speedChargeAdd go to setSmartCoolDown(cool, normal, pkg) while
 * plugged in, exactly as D1 does. Its restrict and disWifiHotSpot columns drive the first
 * and second protection steps; D itself the third; the battery temperature the final one.
 */
final class Thermal {
    private static final String TAG = Charging.TAG;
    /** odm/etc/temperature_profile, macan's project file (24877). */
    static final String SHUTDOWN_XML = "/odm/etc/temperature_profile/sys_high_temp_protect_OPPO_24877.xml";
    /** The first step's hotspot countdown (TM DialogTime, built-in 30 s). */
    private static final int HOTSPOT_COUNTDOWN_S = 30;
    /** TM DoubleCheckTime: the final step re-checks the temperature after 60 s. */
    private static final long SHUTDOWN_RECHECK_MS = 60_000L;
    private static final int RESTRICT_SECOND_STEP = 5;

    private final Charging mC;
    private final Context mCtx;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final ThermalBroadcastLogic mBroadcasts;
    private ThermalPolicy mPolicy;
    private HighTempConfig mShutdown = HighTempConfig.DEFAULTS;

    private boolean mHasLevel;
    private int mLevel;                  // D, from horae
    private String mPkg = "";
    private boolean mKeyguardWindow;     // f14029d0
    private String mLastWrite;
    private boolean mFirstStep;
    private boolean mSecondStep;
    private boolean mThirdStep;
    private int mCountdown;
    private boolean mShutdownPending;
    private AlertDialog mShutdownDialog;
    private int mShutdownLeft;

    Thermal(Charging c) {
        mC = c;
        mCtx = c.context;
        mBroadcasts = new ThermalBroadcastLogic(mBroadcastHost);
    }

    private final ThermalBroadcastLogic.Host mBroadcastHost = new ThermalBroadcastLogic.Host() {
        @Override
        public void sendThermalLevelChange(int level, int tempC, int cpuHeatContribution) {
            Intent intent = new Intent(ThermalBroadcastLogic.ACTION_THERMAL_LEVEL_CHANGE)
                    .putExtra(ThermalBroadcastLogic.EXTRA_THERMAL_LEVEL, level)
                    .putExtra(ThermalBroadcastLogic.EXTRA_CURRENT_TEMPERATURE, tempC)
                    .putExtra(ThermalBroadcastLogic.EXTRA_CPU_HEAT_CONTRIBUTION, cpuHeatContribution);
            try {
                mCtx.sendBroadcastAsUser(intent, UserHandle.ALL,
                        ThermalBroadcastLogic.PERMISSION_OPLUS_COMPONENT_SAFE);
                Log.i(TAG, "broadcast THERMAL_LEVEL_CHANGE: level=" + level
                        + " temp=" + tempC + " cpuHeat=" + cpuHeatContribution);
            } catch (RuntimeException e) {
                Log.w(TAG, "broadcast THERMAL_LEVEL_CHANGE: " + e);
            }
        }

        @Override
        public void sendThermalThrottlingPw(String state) {
            Intent intent = new Intent(ThermalBroadcastLogic.ACTION_THERMAL_THROTTLING_PW)
                    .putExtra(ThermalBroadcastLogic.EXTRA_THERMAL_THROTTLING, state);
            try {
                mCtx.sendBroadcastAsUser(intent, UserHandle.ALL,
                        ThermalBroadcastLogic.PERMISSION_OPLUS_COMPONENT_SAFE);
                Log.i(TAG, "broadcast THERMAL_THROTTLING_PW: ThermalThrottling=" + state);
            } catch (RuntimeException e) {
                Log.w(TAG, "broadcast THERMAL_THROTTLING_PW: " + e);
            }
        }
    };

    void start() {
        try (InputStream in = new FileInputStream(ThermalPolicy.PATH)) {
            XmlPullParser p = Xml.newPullParser();
            p.setInput(in, null);
            mPolicy = ThermalPolicy.parse(p);
            Log.i(TAG, "thermal policy " + mPolicy.version() + ", enabled " + mPolicy.enabled());
        } catch (Exception e) {
            Log.w(TAG, "thermal policy: " + e);
        }
        try (InputStream in = new FileInputStream(SHUTDOWN_XML)) {
            XmlPullParser p = Xml.newPullParser();
            p.setInput(in, null);
            mShutdown = HighTempConfig.parse(p);
        } catch (Exception e) {
            Log.w(TAG, "high temperature config: " + e + ", using stock defaults");
        }
        mPkg = foreground();
        try {
            android.app.ActivityTaskManager.getService().registerTaskStackListener(new android.app.TaskStackListener() {
                @Override
                public void onTaskStackChanged() {
                    mC.post(() -> {
                        String pkg = foreground();
                        if (!pkg.equals(mPkg)) {
                            mPkg = pkg;
                            apply("foreground");
                        }
                    });
                }
            });
        } catch (Exception e) {
            Log.w(TAG, "task stack listener: " + e);
        }
    }

    private String foreground() {
        try {
            List<ActivityManager.RunningTaskInfo> t =
                    mCtx.getSystemService(ActivityManager.class).getRunningTasks(1);
            if (!t.isEmpty() && t.get(0).topActivity != null) {
                return t.get(0).topActivity.getPackageName();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "foreground: " + e);
        }
        return "";
    }

    boolean isAtLevel(int level) {
        return mHasLevel && mLevel == level;
    }

    /** horae's listener (codes 3, 6, 8) and initial state query. */
    void onLevel(int level, int tempMilliC, String heatInfo) {
        if (mHasLevel && level == mLevel) {
            return;
        }
        Log.i(TAG, "thermal level " + (mHasLevel ? String.valueOf(mLevel) : "unset")
                + " -> " + level + " (shell " + tempMilliC + " m°C)");
        mHasLevel = true;
        mLevel = level;
        boolean enabled = mPolicy == null || mPolicy.enabled();
        mBroadcasts.onLevel(enabled, level, tempMilliC, heatInfo);
        apply("level");
    }

    void onScreen(boolean on) {
        if (!on && !mC.inCall()) {
            // TCU.t1(false): screen off lifts the limit; nothing more is written until it is on.
            cancelLimit();
        }
        apply("screen");
    }

    void onUserPresent() {
        apply("unlock");
    }

    void onBattery(boolean plugChanged) {
        if (plugChanged) {
            mLastWrite = null;
            mC.handler.removeCallbacks(mWindowEnd);
            mKeyguardWindow = false;
            // TCU.p1: plugging in on the lock screen lifts the limit for 15 s.
            if (mC.plugged > 0 && mC.interactive && mC.keyguardLocked()
                    && ActivityManager.getCurrentUser() == 0) {
                mKeyguardWindow = true;
                long ms = (mPolicy == null ? 15 : mPolicy.keyguardCancelSeconds()) * 1000L;
                mC.handler.postDelayed(mWindowEnd, ms);
            }
            apply("plug");
        }
        finalStep();
    }

    private final Runnable mWindowEnd = () -> {
        mKeyguardWindow = false;
        apply("keyguard window");
    };

    private int gear() {
        boolean saver = mCtx.getSystemService(PowerManager.class).isPowerSaveMode();
        return mLevel + (mPolicy == null ? 0 : mPolicy.modeOffset(saver));
    }

    /** Re-evaluate and apply: TCC policy decision, then TCU.D1. */
    void apply(String why) {
        if (mPolicy == null) {
            return;
        }
        boolean inCall = mC.inCall();
        ThermalPolicy.Decision d = mPolicy.decide(gear(), mC.interactive, inCall, mPkg);
        mBroadcasts.onPolicy(mPolicy.enabled(), d.disFrameInsert);
        steps(d);

        int level = d.charge;
        int add = d.speedAdd;
        if (mC.interactive) {
            if (mC.keyguardLocked() && mC.plugged > 0 && !inCall && mKeyguardWindow) {
                cancelLimit();
                return;
            }
        } else if (!inCall) {
            return;
        }
        if (mC.plugged <= 0) {
            return;
        }
        int cool = level;
        if (mC.rapid.speedMode() && level != 0) {
            cool = level + Math.max(add, 0);
        }
        write(cool, level, why + " " + d);
    }

    /** TCU.A(pkg): no limit (lb.h.o0 is 0 on a phone). */
    private void cancelLimit() {
        write(0, 0, "cancel");
    }

    private void write(int cool, int normal, String why) {
        String key = cool + "," + normal + "," + mPkg;
        if (key.equals(mLastWrite)) {
            return;
        }
        mLastWrite = key;
        Log.i(TAG, "cool down: " + why);
        mC.hal.setSmartCoolDown(cool, normal, mPkg);
    }

    // ---------------------------------------------------------------- protection steps

    private void steps(ThermalPolicy.Decision d) {
        boolean first = d.disWifiHotSpot == 1;
        if (first != mFirstStep) {
            mFirstStep = first;
            if (first) {
                firstStepIn();
            } else {
                firstStepOut();
            }
        }
        boolean second = d.restrict == RESTRICT_SECOND_STEP;
        if (second != mSecondStep) {
            mSecondStep = second;
            if (second) {
                secondStepIn();
            } else {
                secondStepOut();
            }
        }
        boolean third = mLevel >= mPolicy.safetyLevel();
        if (third != mThirdStep) {
            mThirdStep = third;
            if (third) {
                mC.handler.postDelayed(mThirdIn, 1000L);
            } else {
                mC.handler.removeCallbacks(mThirdIn);
                Keys.put(mCtx, Keys.HIGHTEMP_SAFETY, 0);
            }
        }
        mC.torchHeat.onPolicy(d.disTorch, second);
    }

    private boolean hotspotOn() {
        WifiManager wm = mCtx.getSystemService(WifiManager.class);
        return wm != null && wm.isWifiApEnabled();
    }

    /** ThermalHandler.v(): count down, then turn the hotspot off. */
    private void firstStepIn() {
        if (!hotspotOn()) {
            return;
        }
        mCountdown = HOTSPOT_COUNTDOWN_S;
        mC.notifier.hotspotClosing(mCountdown);
        mC.handler.postDelayed(mTick, 1000L);
    }

    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            mCountdown--;
            if (mCountdown <= 0) {
                closeHotspot();
            } else {
                mC.notifier.hotspotClosing(mCountdown);
                mC.handler.postDelayed(this, 1000L);
            }
        }
    };

    private void firstStepOut() {
        mC.handler.removeCallbacks(mTick);
        mC.notifier.cancel(Notifier.ID_HOTSPOT_CLOSING);
    }

    /** "Turn off now". */
    void onHotspotCloseNow() {
        if (mC.handler.hasCallbacks(mTick)) {
            closeHotspot();
        }
    }

    private void closeHotspot() {
        mC.handler.removeCallbacks(mTick);
        mC.notifier.cancel(Notifier.ID_HOTSPOT_CLOSING);
        if (hotspotOn()) {
            mCtx.getSystemService(TetheringManager.class).stopTethering(TetheringManager.TETHERING_WIFI);
            mC.notifier.hotspotClosed();
        }
    }

    /** ThermalHandler.z(). App cleaning (athena) is not on VibeOS. */
    private void secondStepIn() {
        Log.i(TAG, "high temperature: second step in");
        Keys.put(mCtx, Keys.HIGHTEMP_PROTECT, 1);
        Keys.put(mCtx, Keys.THERMAL_HIGH, 1);
        if (!mThirdStep) {
            goHome();
        }
        mC.notifier.highTemp();
    }

    /** ThermalHandler.A(). */
    private void secondStepOut() {
        Log.i(TAG, "high temperature: second step out");
        Keys.put(mCtx, Keys.HIGHTEMP_PROTECT, 0);
        Keys.put(mCtx, Keys.THERMAL_HIGH, 0);
        mC.hal.setChargerCycle("user_enable");
        mC.notifier.cancel(Notifier.ID_HIGHTEMP);
    }

    /** ThermalHandler.C(); its app blocking and dialog need Osense/athena (README). */
    private final Runnable mThirdIn = this::thirdIn;

    private void thirdIn() {
        Log.i(TAG, "high temperature: third step in");
        Keys.put(mCtx, Keys.HIGHTEMP_SAFETY, 1);
        goHome();
    }

    private void goHome() {
        mCtx.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    // ---------------------------------------------------------------- final step: shutdown

    /** TM.w() on every BATTERY_CHANGED, then the 60 s double check (msg 1013, 1006). */
    private void finalStep() {
        if (!mShutdown.shutdownSwitch || mShutdownPending || mShutdownDialog != null) {
            return;
        }
        if (mC.temperature >= mShutdown.shutdownTemp) {
            Log.w(TAG, "high temperature: battery " + mC.temperature + ", re-check in 60 s");
            mShutdownPending = true;
            mC.handler.postDelayed(() -> {
                mShutdownPending = false;
                if (mC.temperature >= mShutdown.shutdownTemp) {
                    mMain.post(this::showShutdown);
                }
            }, SHUTDOWN_RECHECK_MS);
        }
    }

    private String shutdownMessage() {
        return mCtx.getString(R.string.high_temperature_shutdown_message, mShutdownLeft);
    }

    private void showShutdown() {
        mShutdownLeft = mShutdown.shutdownSeconds;
        mShutdownDialog = new AlertDialog.Builder(mCtx,
                com.android.internal.R.style.Theme_DeviceDefault_Dialog_Alert_DayNight)
                .setMessage(shutdownMessage())
                .setPositiveButton(R.string.high_temperature_shutdown_now, (d, w) -> shutdown())
                .setNegativeButton(R.string.high_temperature_shutdown_auto, null)
                .setCancelable(false)
                .create();
        mShutdownDialog.getWindow().setType(WindowManager.LayoutParams.TYPE_KEYGUARD_DIALOG);
        mShutdownDialog.show();
        mCtx.getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VibeOSCharging:shutdown")
                .acquire(mShutdownLeft * 1000L + 5000L);
        mMain.postDelayed(mShutdownTick, 1000L);
    }

    private final Runnable mShutdownTick = new Runnable() {
        @Override
        public void run() {
            mShutdownLeft--;
            if (mShutdownLeft <= 0) {
                shutdown();
                return;
            }
            if (mShutdownDialog != null) {
                mShutdownDialog.setMessage(shutdownMessage());
            }
            mMain.postDelayed(this, 1000L);
        }
    };

    /** ThermalHandler.M(). */
    private void shutdown() {
        mMain.removeCallbacks(mShutdownTick);
        Log.w(TAG, "High Temperature Shutdown!");
        Keys.put(mCtx, Keys.HIGHTEMP_PROTECT, 0);
        Intent i = new Intent("com.android.internal.intent.action.REQUEST_SHUTDOWN")
                .putExtra("android.intent.extra.KEY_CONFIRM", false)
                .putExtra("android.intent.extra.USER_REQUESTED_SHUTDOWN", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        mCtx.startActivity(i);
    }
}

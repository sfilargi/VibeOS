// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.app.AlarmManager;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.WindowManager;
import android.widget.Toast;

import java.time.DateTimeException;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Stock's SmartChargeProtectionController (x8/k.java) and ChargeProtectionController
 * (x8/f.java): the custom charging limit (A.2), resume at 95 % (A.3), the kernel's
 * long-charge notify bits (A.3b), BMS heating (A.8), the first-use date (A.7) and Smart
 * charging (A.1a) in its fixed-schedule form (owner decision; see README).
 */
final class Protection {
    private static final String TAG = Charging.TAG;
    /** t6.g.f20693m: every third "Charge normally this time" offers to turn Smart charging off. */
    private static final int RECOMMEND_OFF_EVERY = 3;
    /** x8/k msg 120 retry after a DateTimeException. */
    private static final long FIRST_USE_RETRY_MS = 180_000L;

    private final Charging mC;
    private final Context mCtx;
    private final ChargerHal mHal;
    private final Notifier mN;
    private final Handler mMain = new Handler(Looper.getMainLooper());

    // Custom charging limit (x8/k).
    private int mLimitLevel;
    private boolean mLimitHeld;        // U
    private boolean mChargeFullPressed; // X
    private int mNotifyCode;
    private int mBms;
    private boolean mEco;
    private boolean mFullSeen;

    // Smart charging (x8/f).
    private boolean mTonight;          // f21802r: inside a protection window
    private boolean mHeld;             // the "4++1+80+0+80" hold is applied
    private SmartSchedule mWindow;

    Protection(Charging c) {
        mC = c;
        mCtx = c.context;
        mHal = c.hal;
        mN = c.notifier;
    }

    // ---------------------------------------------------------------- start-up

    void start() {
        // Stock (x8/k constructor) writes a missing level as 80 if the switch is on, else 90,
        // and a missing switch reads as off. VibeOS: both default to on at 80 % (owner
        // decision 2026-12-14, ChargeLimit), written only where missing.
        Keys.writeLimitDefaults(mCtx);
        mLimitLevel = Keys.limitLevel(mCtx);
        mEco = ChgConfig.ecoDesign(mHal.getChgConfig(ChgConfig.GET_ECO_DESIGN));
        // x8/f msg 0 first releases the Smart charging slot (callname 2), as stock does at every
        // start, then x8/k msg 100 writes the limit state (the HAL keeps that slot, callname 10,
        // in its partition as well). The hold at the limit (flag 5, the same slot 2 as the
        // release) follows from the first battery event, when plugged in at or above the
        // limit (p0), so the default 80 % limit is re-applied after the release.
        for (ProtectionStart.Call c : ProtectionStart.calls(mEco, Keys.limitSwitch(mCtx), mLimitLevel, resumeOn())) {
            mHal.setChgConfig(c.flag, c.extra);
        }
        Keys.put(mCtx, Keys.BMS_HEAT, 0);
        // x8/f start: no window is open yet.
        Keys.put(mCtx, Keys.SMART_PROTECT_STATUS, 0);
        Keys.putLong(mCtx, Keys.SMART_PROTECT_END, 0L);

        mC.observe(Keys.LIMIT_SWITCH, this::onLimitSwitchChanged);
        mC.observe(Keys.LIMIT_LEVEL, this::onLimitLevelChanged);
        mC.observe(Keys.RESUME_SWITCH, this::onResumeChanged);
        mC.observe(Keys.SMART_PROTECT_SWITCH, this::onSmartSwitchChanged);
        mC.observe(Keys.SMART_READY_BY, this::onReadyByChanged);
        mC.observe(Settings.Secure.getUriFor("wizard_first_power_on_time"), this::onWizardTime);

        if (mEco) {
            ConnectivityManager cm = mCtx.getSystemService(ConnectivityManager.class);
            cm.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    mC.post(Protection.this::firstUseDate);
                }
            }, mC.handler);
        }
    }

    boolean eco() {
        return mEco;
    }

    private boolean resumeOn() {
        return Keys.get(mCtx, Keys.RESUME_SWITCH, 1) == 1;
    }

    // ---------------------------------------------------------------- UI entry points

    /** t6/n M3: the limit switch from the UI; turning it on turns Smart charging off. */
    void setLimitSwitch(boolean on) {
        Keys.put(mCtx, Keys.LIMIT_SWITCH, on ? 1 : 0);
        mHal.setChgConfig(ChgConfig.SET_CHG_UP_LIMIT_STATE, ChgConfig.chgUpLimitState(on ? 1 : 0, mLimitLevel));
        if (on) {
            setSmartSwitch(false);
        }
    }

    /** t6/n K3: the limit level from the UI. */
    void setLimitLevel(int level) {
        Keys.put(mCtx, Keys.LIMIT_LEVEL, level);
    }

    /** t6/n c4: Smart charging from the UI; turning it on turns the limit off. */
    void setSmartSwitch(boolean on) {
        Keys.put(mCtx, Keys.SMART_PROTECT_SWITCH, on ? 1 : 0);
        if (on) {
            setLimitSwitch(false);
        }
    }

    /** t6/n N3: resume at 95 % from the UI. */
    void setResume(boolean on) {
        Keys.put(mCtx, Keys.RESUME_SWITCH, on ? 1 : 0);
        mHal.setChgConfig(ChgConfig.SET_RECHG_SOC_EN, ChgConfig.rechgSoc(on));
    }

    void setReadyBy(int minuteOfDay) {
        Keys.put(mCtx, Keys.SMART_READY_BY, minuteOfDay);
    }

    static int readyBy(Context c) {
        return Keys.get(c, Keys.SMART_READY_BY, SmartSchedule.DEFAULT_MINUTE);
    }

    // ---------------------------------------------------------------- custom charging limit

    /** x8/k msg 117. */
    private void onLimitSwitchChanged() {
        mChargeFullPressed = false;
        mLimitLevel = Keys.limitLevel(mCtx);
        int sw = Keys.limitSwitch(mCtx);
        if (sw != 1) {
            mN.cancel(Notifier.ID_LIMIT_REACHED);
            // Only a hold of ours is released: stock's unconditional release (msg 117) would
            // also clear the Smart charging hold that setSmartSwitch(true) has just applied
            // to the same slot (review of release 11, finding 5). The start-up release leaves
            // no stale hold behind.
            if (mLimitHeld) {
                releaseLimit();
            }
        } else {
            mN.cancelSmartInProgress();
            mN.cancel(Notifier.ID_SMART_RECOMMEND_OFF);
            holdLimitIfDue();
            if (Keys.smartProtectOn(mCtx)) {
                setSmartSwitch(false);
            }
        }
        mHal.setChgConfig(ChgConfig.SET_CHG_UP_LIMIT_STATE, ChgConfig.chgUpLimitState(sw, mLimitLevel));
    }

    /** x8/k g0(). */
    private void onLimitLevelChanged() {
        mChargeFullPressed = false;
        mHal.setChgConfig(ChgConfig.SET_CHG_UP_LIMIT_STATE, ChgConfig.chgUpLimitState(0, mLimitLevel));
        mLimitLevel = Keys.limitLevel(mCtx);
        if (mLimitHeld) {
            mN.cancel(Notifier.ID_LIMIT_REACHED);
            releaseLimit();
        }
        int sw = Keys.limitSwitch(mCtx);
        mHal.setChgConfig(ChgConfig.SET_CHG_UP_LIMIT_STATE, ChgConfig.chgUpLimitState(sw, mLimitLevel));
        if (sw == 1) {
            holdLimitIfDue();
        }
    }

    /** x8/k p0(): hold at the limit once it is reached. */
    private void holdLimitIfDue() {
        if (mLimitHeld || mLimitLevel >= 100 || mChargeFullPressed || mC.plugged <= 0
                || mC.level < mLimitLevel) {
            return;
        }
        mN.limitReached(mLimitLevel);
        mHal.setChgConfig(ChgConfig.SET_CHG_UP_LIMIT_VALUE, ChgConfig.regularHold(true, mLimitLevel));
        Keys.put(mCtx, Keys.LIMIT_STATUS, 1);
        mLimitHeld = true;
        mC.rapid.updateSpeed();
    }

    /** T2(1, 0) and the status key. */
    private void releaseLimit() {
        mHal.setChgConfig(ChgConfig.SET_CHG_UP_LIMIT_VALUE, ChgConfig.regularHold(false, mLimitLevel));
        Keys.put(mCtx, Keys.LIMIT_STATUS, 0);
        mLimitHeld = false;
        mC.rapid.updateSpeed();
    }

    /** The regular limit holds (x8/k U): speed mode ends with it (l0()). */
    boolean limitHeld() {
        return mLimitHeld;
    }

    /** "Charge to full" (x8/k msg 121): charge past the limit until the next unplug. */
    void onChargeToFull() {
        mN.cancel(Notifier.ID_LIMIT_REACHED);
        releaseLimit();
        mHal.setChgConfig(ChgConfig.SET_CHG_UP_LIMIT_STATE, ChgConfig.chgUpLimitState(0, mLimitLevel));
        mChargeFullPressed = true;
    }

    private void onResumeChanged() {
        if (!resumeOn()) {
            mN.cancel(Notifier.ID_RESUME);
        }
    }

    // ---------------------------------------------------------------- battery events

    void onBattery(int oldLevel, int oldPlugged, int oldStatus, boolean first) {
        int level = mC.level;
        boolean plugEdgeIn = oldPlugged <= 0 && mC.plugged > 0;
        boolean plugEdgeOut = oldPlugged > 0 && mC.plugged <= 0;

        // --- Custom charging limit and resume (x8/k).
        if (plugEdgeIn && !first && Keys.get(mCtx, Keys.LIMIT_RECOMMEND, 0) != 1
                && Keys.limitSwitch(mCtx) == 0 && mEco) {
            Keys.put(mCtx, Keys.LIMIT_RECOMMEND, 1);
            mN.limitRecommend();
        }
        if (plugEdgeOut) {
            mN.cancel(Notifier.ID_RESUME);
            mFullSeen = false;
            if (mLimitHeld) {
                // x8/k msg 119.
                mN.cancel(Notifier.ID_LIMIT_REACHED);
                releaseLimit();
            }
            if (mChargeFullPressed) {
                mHal.setChgConfig(ChgConfig.SET_CHG_UP_LIMIT_STATE,
                        ChgConfig.chgUpLimitState(Keys.limitSwitch(mCtx), mLimitLevel));
                mChargeFullPressed = false;
            }
        }
        if (Keys.limitSwitch(mCtx) == 1) {
            holdLimitIfDue();
        }
        if (mEco && resumeOn() && mC.plugged > 0) {
            if (level == 100) {
                mFullSeen = true;
            } else if (level == 99 && oldLevel == 100 && mFullSeen) {
                mN.resumed();
            }
        }
        if (mC.status == BatteryManager.BATTERY_STATUS_FULL && oldStatus != BatteryManager.BATTERY_STATUS_FULL) {
            mN.cancel(Notifier.ID_RESUME);
        }

        // --- Smart charging (x8/f).
        if (plugEdgeIn || (first && mC.pluggedWired())) {
            evaluateSmart("plug in");
        } else if (plugEdgeOut || (mTonight && !mC.pluggedWired())) {
            if (mTonight) {
                exitSmart("unplug");
            }
        } else if (mTonight) {
            if (mC.status == BatteryManager.BATTERY_STATUS_FULL) {
                exitSmart("full");
            } else if (oldLevel == 79 && level == 80 && mWindow != null && now() < mWindow.realStop) {
                hold(true);
                armEnd();
            } else if (mHeld && oldLevel == 71 && level == 70) {
                hold(false);
            }
        }
    }

    /** The notify code and BMS heating status (stock: ADDITIONAL_BATTERY_CHANGED extras). */
    void onNotifyCode(int code, int bms) {
        NotifyCode.Action a = NotifyCode.action(code, mNotifyCode);
        mNotifyCode = code;
        if (code != ChargerHal.ERR_FILE_ACCESS) {
            // x8/k 1721-1748: the dialogs only for the foreground main user (t6.g.C()).
            boolean mainUser = ActivityManager.getCurrentUser() == 0;
            if (a == NotifyCode.Action.RECOMMEND) {
                if (mainUser) {
                    mMain.post(this::showRecommendDialog);
                }
            } else if (a == NotifyCode.Action.OPEN_LIMIT) {
                setLimitSwitch(true);
                setLimitLevel(80);
                if (mainUser) {
                    mMain.post(this::showOpenedDialog);
                }
            }
        }
        if (bms != mBms) {
            mBms = bms;
            Keys.put(mCtx, Keys.BMS_HEAT, bms);
            if (bms == 1) {
                mN.bmsHeat();
            } else {
                mN.cancelBmsHeat();
            }
        }
    }

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(mCtx,
                com.android.internal.R.style.Theme_DeviceDefault_Dialog_Alert_DayNight);
    }

    private void showDialog(AlertDialog d) {
        d.getWindow().setType(WindowManager.LayoutParams.TYPE_SYSTEM_ALERT);
        d.show();
    }

    private void openHealth() {
        mCtx.startActivity(new Intent(mCtx, HealthActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** notify code bit 28: "Set charging limit to 80%". */
    private void showRecommendDialog() {
        showDialog(dialog()
                .setTitle(R.string.regular_charge_protection_recommend_alert_title)
                .setMessage(R.string.regular_charge_protection_recommend_alert_content)
                .setPositiveButton(R.string.regular_charge_protection_recommend_alert_yes, (d, w) -> openHealth())
                .setNegativeButton(R.string.regular_charge_protection_recommend_alert_no, null)
                .create());
    }

    /** notify code bit 29: the limit was turned on at 80 %. */
    private void showOpenedDialog() {
        showDialog(dialog()
                .setTitle(R.string.regular_charge_protection_open_alert_title)
                .setMessage(R.string.regular_charge_protection_open_alert_content)
                .setPositiveButton(R.string.regular_charge_protection_open_alert_know, null)
                .setNegativeButton(R.string.regular_charge_protection_open_alert_set, (d, w) -> openHealth())
                .create());
    }

    // ---------------------------------------------------------------- Smart charging

    private static long now() {
        return System.currentTimeMillis();
    }

    private SharedPreferences prefs() {
        return mCtx.createDeviceProtectedStorageContext().getSharedPreferences("charging", Context.MODE_PRIVATE);
    }

    /** x8/f K(): open a window if now is in one, or set the start alarm if it is close. */
    private void evaluateSmart(String why) {
        Keys.put(mCtx, Keys.SMART_PROTECT_STATUS, 0);
        Keys.putLong(mCtx, Keys.SMART_PROTECT_END, 0L);
        cancelAlarm(ActionReceiver.SMART_START_ALARM);
        cancelAlarm(ActionReceiver.SMART_END_ALARM);
        if (!Keys.smartProtectOn(mCtx) || !mC.pluggedWired()
                || Keys.get(mCtx, Keys.PROTECT_RUS, 1) != 1 || !mC.rapid.protectionAllowed()) {
            return;
        }
        SmartSchedule w = SmartSchedule.at(now(), readyBy(mCtx), TimeZone.getDefault());
        long lastClose = prefs().getLong("close_charg_protect_time", -1L);
        Log.i(TAG, "smart charging (" + why + "): window " + w.start + ".." + w.realStop
                + " end " + w.end + ", level " + mC.level + ", closed in window " + w.closedInWindow(lastClose));
        if (w.now > w.realStop || w.closedInWindow(lastClose)) {
            return;
        }
        // Stock sets the start alarm only when the predicted start is at most an hour away
        // (startSoon()) and relies on its predictions being refreshed; a fixed schedule is
        // not, so the alarm is set whenever the window opens later (README, deviations).
        if (w.start > w.now) {
            setAlarm(ActionReceiver.SMART_START_ALARM, w.start);
        }
        if (!w.inWindow(mC.level)) {
            return;
        }
        mWindow = w;
        mTonight = true;
        mN.smartInProgress(hhmm(w.end));
        Keys.put(mCtx, Keys.SMART_PROTECT_STATUS, 1);
        Keys.putLong(mCtx, Keys.SMART_PROTECT_END, w.end);
        armEnd();
        if (mC.level >= ChgConfig.SMART_LEVEL && mC.level < 100) {
            hold(true);
        }
    }

    private String hhmm(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        return DateFormat.getTimeFormat(mCtx).format(c.getTime());
    }

    private void armEnd() {
        if (mWindow != null) {
            setAlarm(ActionReceiver.SMART_END_ALARM, mWindow.realStop);
        }
    }

    /** x8/f X(): send the hold or its release. */
    private void hold(boolean on) {
        mHeld = on;
        mHal.setChgConfig(ChgConfig.SET_CHG_UP_LIMIT_VALUE, ChgConfig.smartHold(on));
    }

    /** x8/f V(): leave the window. */
    private void exitSmart(String why) {
        Log.i(TAG, "smart charging: exit (" + why + ")");
        mN.cancelSmartInProgress();
        cancelAlarm(ActionReceiver.SMART_START_ALARM);
        cancelAlarm(ActionReceiver.SMART_END_ALARM);
        hold(false);
        Keys.put(mCtx, Keys.SMART_PROTECT_STATUS, 0);
        Keys.putLong(mCtx, Keys.SMART_PROTECT_END, 0L);
        mTonight = false;
        mWindow = null;
    }

    void onSmartStartAlarm() {
        if (!mTonight && mC.pluggedWired()) {
            evaluateSmart("start alarm");
        }
    }

    void onSmartEndAlarm() {
        if (mTonight) {
            exitSmart("end alarm");
        }
    }

    /** x8/k msg 108 / switch observer. */
    private void onSmartSwitchChanged() {
        if (!Keys.smartProtectOn(mCtx)) {
            mN.cancel(Notifier.ID_SMART_RECOMMEND_OFF);
            if (mTonight) {
                exitSmart("switch off");
            } else {
                hold(false);
            }
            mHal.setPsySlowChgEn(ChgConfig.slowChg(ChgConfig.SLOW_PERCENT, ChgConfig.SLOW_WATT, 0));
            Keys.put(mCtx, Keys.SMART_PROTECT_STATUS, 0);
            Keys.putLong(mCtx, Keys.SMART_PROTECT_END, 0L);
        } else {
            if (Keys.limitOn(mCtx)) {
                setLimitSwitch(false);
            }
            if (!mTonight && mC.pluggedWired()) {
                evaluateSmart("switch on");
            }
        }
    }

    /** VibeOS: a new "Charged by" time moves an open window. */
    private void onReadyByChanged() {
        if (mTonight) {
            exitSmart("time changed");
        }
        if (mC.pluggedWired()) {
            evaluateSmart("time changed");
        }
    }

    /** "Charge normally this time" (x8/f msg 6, x8/k msg 113). */
    void onChargeNormally() {
        if (mTonight) {
            mMain.post(() -> Toast.makeText(mCtx, R.string.charge_protection_toast, Toast.LENGTH_SHORT).show());
        }
        int times = Keys.get(mCtx, Keys.SMART_NOTIFY_END_TIMES, 0) + 1;
        Keys.put(mCtx, Keys.SMART_NOTIFY_END_TIMES, times);
        if (times % RECOMMEND_OFF_EVERY == 0) {
            mN.smartRecommendOff();
        }
        if (mTonight) {
            exitSmart("charge normally");
        }
        prefs().edit().putLong("close_charg_protect_time", now()).apply();
        mHal.setChgConfig(ChgConfig.SET_CHG_UP_LIMIT_VALUE, ChgConfig.smartHold(false));
        mHal.setPsySlowChgEn(ChgConfig.slowChg(ChgConfig.SLOW_PERCENT, ChgConfig.SLOW_WATT, 0));
        Keys.put(mCtx, Keys.SMART_PROTECT_STATUS, 0);
        Keys.putLong(mCtx, Keys.SMART_PROTECT_END, 0L);
    }

    /** Bypass on suspends Smart charging; off lets it re-arm (a9/a D()). */
    void onBypassChanged(boolean bypassOn) {
        if (bypassOn) {
            if (mTonight) {
                exitSmart("bypass on");
            }
        } else if (!mTonight && mC.pluggedWired()) {
            evaluateSmart("bypass off");
        }
    }

    boolean smartHolding() {
        return mTonight;
    }

    /** TIME_SET, TIMEZONE_CHANGED, DATE_CHANGED. */
    void onTimeChanged() {
        Keys.put(mCtx, Keys.IGNORE_AI_TIMEZONE, 1);
        if (mTonight) {
            exitSmart("time set");
        }
        if (mEco && Keys.getString(mCtx, Keys.FIRST_INTERNET) == null) {
            mC.handler.postDelayed(this::firstUseDate, 2000L);
        }
    }

    private PendingIntent alarmIntent(String action) {
        return PendingIntent.getBroadcast(mCtx, 0, ActionReceiver.intent(mCtx, action),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void setAlarm(String action, long at) {
        mCtx.getSystemService(AlarmManager.class)
                .setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmIntent(action));
    }

    private void cancelAlarm(String action) {
        mCtx.getSystemService(AlarmManager.class).cancel(alarmIntent(action));
    }

    // ---------------------------------------------------------------- first-use date (A.7)

    /** x8/k f0() and msg 120. */
    private void firstUseDate() {
        if (!HealthDisplay.needsFirstUseDate(mEco, mHal.getChgConfig(ChgConfig.GET_BATT_FIRST_USAGE_DATE))) {
            return;
        }
        ConnectivityManager cm = mCtx.getSystemService(ConnectivityManager.class);
        if (cm.getActiveNetwork() == null) {
            return;
        }
        try {
            Locale l = Locale.getDefault();
            TimeZone tz = TimeZone.getDefault();
            String today = ChgConfig.date(now(), l, tz);
            String net = ChgConfig.date(SystemClock.currentNetworkTimeClock().millis(), l, tz);
            Keys.putString(mCtx, Keys.FIRST_INTERNET, today + ":" + net);
            mHal.setChgConfig(ChgConfig.SET_BATT_FIRST_USAGE_DATE, ChgConfig.firstUsageDate(today, net));
        } catch (DateTimeException e) {
            Log.w(TAG, "first use date: " + e.getMessage());
            mC.handler.postDelayed(this::firstUseDate, FIRST_USE_RETRY_MS);
        }
    }

    /** x8/k observer f: the setup wizard's date, once a first-internet date exists. */
    private void onWizardTime() {
        long wizard = Settings.Secure.getLong(mCtx.getContentResolver(), "wizard_first_power_on_time", -1L);
        if (wizard == -1 || Keys.getString(mCtx, Keys.FIRST_INTERNET) == null) {
            return;
        }
        Locale l = Locale.getDefault();
        TimeZone tz = TimeZone.getDefault();
        String today = ChgConfig.date(now(), l, tz);
        String w = ChgConfig.date(wizard, l, tz);
        Keys.putString(mCtx, Keys.FIRST_INTERNET, today + ":" + w);
        mHal.setChgConfig(ChgConfig.SET_BATT_FIRST_USAGE_DATE, ChgConfig.firstUsageDate(today, w));
    }
}

// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.telephony.TelephonyManager;
import android.util.Log;

/**
 * The background half of stock's Battery app for charging (spec C.2.3): one handler thread
 * that owns the inputs (battery, screen, keyguard, calls, time) and hands them to the
 * feature controllers in stock's order. User 0 only, as stock.
 *
 * Stock gets plug type, notify code, BMS heating, bypass status and adapter wattage from
 * oplus-services' ADDITIONAL_BATTERY_CHANGED broadcast. VibeOS has no such service, so on
 * every ACTION_BATTERY_CHANGED we read the same values from the charger HAL.
 */
final class Charging {
    static final String TAG = ChargerHal.TAG;

    private static volatile Charging sInstance;

    final Context context;
    final Handler handler;
    final ChargerHal hal = ChargerHal.get();
    final Notifier notifier;

    final Otg otg;
    final Bypass bypass;
    final Protection protection;
    final SmartRapid rapid;
    final Thermal thermal;
    final TorchHeat torchHeat;
    final Horae horae;

    // The inputs, as last seen.
    int level = -1;
    int plugged = -1;     // BatteryManager.EXTRA_PLUGGED: 1 AC, 2 USB, 4 wireless, 8 dock
    int status = -1;
    int temperature;      // 0.1 degC
    int notifyCode;
    int bmsHeat;
    int bypassStatus;
    int cpaWatt;
    boolean interactive;

    static Charging get() {
        return sInstance;
    }

    static synchronized void start(Context app) {
        if (sInstance == null) {
            HandlerThread t = new HandlerThread("VibeOSCharging");
            t.start();
            sInstance = new Charging(app, new Handler(t.getLooper()));
            sInstance.handler.post(sInstance::init);
        }
    }

    private Charging(Context c, Handler h) {
        context = c;
        handler = h;
        notifier = new Notifier(c);
        otg = new Otg(this);
        bypass = new Bypass(this);
        protection = new Protection(this);
        rapid = new SmartRapid(this);
        thermal = new Thermal(this);
        torchHeat = new TorchHeat(this);
        horae = new Horae(this);
    }

    void post(Runnable r) {
        handler.post(r);
    }

    boolean pluggedAcUsb() {
        return plugged == BatteryManager.BATTERY_PLUGGED_AC || plugged == BatteryManager.BATTERY_PLUGGED_USB;
    }

    /** Stock's "plugged" for the charging features: any source but wireless (x8/f J()). */
    boolean pluggedWired() {
        return plugged > 0 && plugged != BatteryManager.BATTERY_PLUGGED_WIRELESS;
    }

    boolean inCall() {
        TelephonyManager tm = context.getSystemService(TelephonyManager.class);
        try {
            return tm != null && tm.getCallState() != TelephonyManager.CALL_STATE_IDLE;
        } catch (RuntimeException e) {
            return false;
        }
    }

    boolean keyguardLocked() {
        KeyguardManager km = context.getSystemService(KeyguardManager.class);
        return km != null && km.isKeyguardLocked();
    }

    private void init() {
        PowerManager pm = context.getSystemService(PowerManager.class);
        interactive = pm.isInteractive();
        Intent sticky = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (sticky != null) {
            level = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            plugged = sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            status = sticky.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            temperature = sticky.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
        }
        Log.i(TAG, "start: level " + level + ", plugged " + plugged + ", status " + status
                + ", interactive " + interactive);

        // Stock's start-up order: ChargeProtection/SmartChargeProtection msg 100, then
        // SmartChargeController msg 100, then the bypass controller and thermal control.
        protection.start();
        rapid.start();
        bypass.start();
        thermal.start();
        torchHeat.start();
        horae.start();
        otg.start();

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_SHUTDOWN);
        f.addAction(Intent.ACTION_USER_SWITCHED);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        f.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        f.addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED);
        context.registerReceiver(mReceiver, f, null, handler, Context.RECEIVER_EXPORTED);

        // Battery-changed once with the sticky values, so every controller sees the start state.
        if (sticky != null) {
            onBattery(sticky, true);
        }
    }

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (a == null) {
                return;
            }
            switch (a) {
                case Intent.ACTION_BATTERY_CHANGED:
                    onBattery(i, false);
                    break;
                case Intent.ACTION_SCREEN_ON:
                    interactive = true;
                    horae.screen(true);
                    bypass.logic.onScreenOn();
                    thermal.onScreen(true);
                    break;
                case Intent.ACTION_SCREEN_OFF:
                    interactive = false;
                    horae.screen(false);
                    bypass.logic.onScreenOff();
                    thermal.onScreen(false);
                    break;
                case Intent.ACTION_USER_PRESENT:
                    thermal.onUserPresent();
                    break;
                case Intent.ACTION_SHUTDOWN:
                    bypass.logic.onShutdown();
                    break;
                case Intent.ACTION_USER_SWITCHED:
                    bypass.logic.onUser(i.getIntExtra(Intent.EXTRA_USER_HANDLE, 0) == 0);
                    break;
                case Intent.ACTION_TIME_CHANGED:
                case Intent.ACTION_TIMEZONE_CHANGED:
                case Intent.ACTION_DATE_CHANGED:
                    protection.onTimeChanged();
                    break;
                case PowerManager.ACTION_POWER_SAVE_MODE_CHANGED:
                    thermal.apply("power save");
                    break;
                case TelephonyManager.ACTION_PHONE_STATE_CHANGED:
                    if (!interactive) {
                        horae.screen(false);
                    }
                    thermal.apply("call state");
                    break;
                default:
                    break;
            }
        }
    };

    private void onBattery(Intent i, boolean first) {
        int newLevel = i.getIntExtra(BatteryManager.EXTRA_LEVEL, level);
        int newPlugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        int newStatus = i.getIntExtra(BatteryManager.EXTRA_STATUS, status);
        temperature = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, temperature);
        // What stock's ADDITIONAL_BATTERY_CHANGED carries (spec C.2.3).
        int newNotify = hal.getPsyBatteryNotify();
        int newBms = hal.getBmsHeatingStatus();
        int newBypassStatus = ChgConfig.intOr(hal.getChgConfig(ChgConfig.GET_PLC), 0);
        int newCpa = newPlugged == 0 ? 0 : ChgConfig.intOr(hal.getChgConfig(ChgConfig.GET_CPA_POWER), 0);

        int oldLevel = level;
        int oldPlugged = first ? 0 : plugged;
        int oldStatus = status;
        level = newLevel;
        plugged = newPlugged;
        status = newStatus;

        protection.onBattery(oldLevel, oldPlugged, oldStatus, first);
        protection.onNotifyCode(newNotify, newBms);
        notifyCode = newNotify;
        bmsHeat = newBms;
        bypass.logic.onLevel(level);
        bypass.logic.onAdditional(plugged, newBypassStatus);
        bypassStatus = newBypassStatus;
        int oldCpa = cpaWatt;
        cpaWatt = newCpa;
        rapid.onBattery(oldPlugged, oldStatus, oldCpa);
        thermal.onBattery(oldPlugged != plugged);
        otg.onBattery();
    }

    /** Notification actions and alarms (ActionReceiver). */
    void onAction(String action) {
        if (ActionReceiver.SMART_END.equals(action)) {
            protection.onChargeNormally();
        } else if (ActionReceiver.SMART_START_ALARM.equals(action)) {
            protection.onSmartStartAlarm();
        } else if (ActionReceiver.SMART_END_ALARM.equals(action)) {
            protection.onSmartEndAlarm();
        } else if (ActionReceiver.LIMIT_CHARGE_FULL.equals(action)) {
            protection.onChargeToFull();
        } else if (ActionReceiver.RAPID_GUIDE_NOMORE.equals(action)) {
            rapid.onGuideNoMore();
        } else if (ActionReceiver.BYPASS_CLOSE.equals(action)) {
            bypass.logic.onNotificationClose();
        } else if (ActionReceiver.THERMAL_NOTIFY_FIRST.equals(action)) {
            thermal.onHotspotCloseNow();
        } else if (ActionReceiver.TORCH_CLOSE_NOW.equals(action)) {
            torchHeat.onCloseNow();
        } else if (ActionReceiver.OTG_AUTO_OFF.equals(action)) {
            otg.onAlarm();
        }
    }

    /** A System-namespace observer for user 0 on the handler thread. */
    void observe(String key, Runnable r) {
        observe(Keys.uri(key), r);
    }

    void observe(Uri uri, Runnable r) {
        context.getContentResolver().registerContentObserver(uri, false, new ContentObserver(handler) {
            @Override
            public void onChange(boolean selfChange) {
                r.run();
            }
        }, Keys.USER);
    }
}

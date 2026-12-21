// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

/**
 * Thin hardware ICharger HAL coordinator (user 0 only): drives hardware charging
 * limit and USB OTG power switch without OxygenOS battery/thermal policy layers.
 */
final class Charging {
    static final String TAG = ChargerHal.TAG;

    private static volatile Charging sInstance;

    final Context context;
    final Handler handler;
    final ChargerHal hal = ChargerHal.get();
    final Otg otg;
    final ChargeLimitController limit;

    int level = -1;
    int plugged = -1;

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
        otg = new Otg(this);
        limit = new ChargeLimitController(this);
    }

    void post(Runnable r) {
        handler.post(r);
    }

    private void init() {
        Intent sticky = context.registerReceiver(
                null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (sticky != null) {
            level = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            plugged = sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        }
        Log.i(TAG, "start: level " + level + ", plugged " + plugged);

        limit.start();
        otg.start();

        IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        context.registerReceiver(mReceiver, f, null, handler, Context.RECEIVER_EXPORTED);
        if (sticky != null) {
            onBattery(sticky, true);
        }
    }

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_BATTERY_CHANGED.equals(i.getAction())) {
                onBattery(i, false);
            }
        }
    };

    private void onBattery(Intent i, boolean first) {
        int oldPlugged = first ? 0 : plugged;
        level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, level);
        plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        limit.onBattery(oldPlugged);
        otg.onBattery();
    }

    void onAction(String action) {
        if (ActionReceiver.OTG_AUTO_OFF.equals(action)) {
            otg.onAlarm();
        }
    }

    void observe(String key, Runnable r) {
        Uri u = Keys.uri(key);
        context.getContentResolver().registerContentObserver(u, false,
                new ContentObserver(handler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        r.run();
                    }
                }, Keys.USER);
    }
}

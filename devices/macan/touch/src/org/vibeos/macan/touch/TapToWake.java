// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;

/**
 * Follows AOSP's "Tap to wake" switch (Settings.Secure.DOUBLE_TAP_TO_WAKE): at every
 * screen-off, writes the panel's gesture-mode node ("1" on, "0" off), as stock's
 * OplusScreenOffGestureManager does; turning the switch off writes "0" at once.
 * touchpanel.kl turns the gesture key into a wake-up. At screen-on after a gesture
 * wake it logs the panel's last gesture (node 2: type, points), for testing.
 */
final class TapToWake {
    private static final String TAG = TouchHal.TAG;

    private final Context mContext;
    private final TouchHal mHal = new TouchHal();
    private final Handler mHandler;
    private boolean mArmed;

    TapToWake(Context context) {
        mContext = context;
        HandlerThread t = new HandlerThread("taptowake");
        t.start();
        mHandler = new Handler(t.getLooper());
    }

    void start() {
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                    onScreenOff();
                } else {
                    onScreenOn();
                }
            }
        }, f, null, mHandler, Context.RECEIVER_NOT_EXPORTED);
        mContext.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.DOUBLE_TAP_TO_WAKE), false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        onSwitchChanged();
                    }
                });
        mHandler.post(() -> {
            // AOSP's default is on (def_double_tap_to_wake), applied by a settings upgrade
            // step; write it if the setting is missing, never over a value that is there.
            if (Settings.Secure.getString(mContext.getContentResolver(),
                    Settings.Secure.DOUBLE_TAP_TO_WAKE) == null) {
                Settings.Secure.putInt(mContext.getContentResolver(),
                        Settings.Secure.DOUBLE_TAP_TO_WAKE, 1);
                Log.i(TAG, "tap to wake setting missing, set to on");
            }
            boolean on = enabled();
            Log.i(TAG, "start: tap to wake " + (on ? "on" : "off"));
            if (!on) {
                write("0");
            } else if (!mContext.getSystemService(PowerManager.class).isInteractive()) {
                onScreenOff();
            }
        });
    }

    private boolean enabled() {
        // PowerManagerService's default when the setting is missing (start() fills it in).
        return Settings.Secure.getInt(mContext.getContentResolver(),
                Settings.Secure.DOUBLE_TAP_TO_WAKE, 0) != 0;
    }

    private void onScreenOff() {
        mArmed = enabled();
        write(mArmed ? "1" : "0");
    }

    private void onScreenOn() {
        if (mArmed) {
            mArmed = false;
            Log.i(TAG, "screen on; panel's last gesture: "
                    + mHal.read(TouchHal.DEVICE_MAIN, TouchHal.NODE_COORDINATE));
        }
    }

    private void onSwitchChanged() {
        boolean on = enabled();
        Log.i(TAG, "tap to wake switched " + (on ? "on" : "off"));
        if (!on) {
            mArmed = false;
            write("0");
        } else if (!mContext.getSystemService(PowerManager.class).isInteractive()) {
            onScreenOff();
        }
    }

    private void write(String value) {
        Integer r = mHal.write(TouchHal.DEVICE_MAIN, TouchHal.NODE_DOUBLE_TAP_ENABLE, value);
        String now = mHal.read(TouchHal.DEVICE_MAIN, TouchHal.NODE_DOUBLE_TAP_ENABLE);
        Log.i(TAG, "double_tap_enable <- " + value + ": result " + r + ", reads " + now);
    }
}

// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.util.Log;

/**
 * Palm over the lock screen turns the screen off (W4.9), reimplemented from stock
 * {@code StrategyIgnoreSleepKey} in {@code oplus-services.jar}
 * (review/gestures-spec-2026-12-14.md, section 3):
 * <ul>
 * <li>Probes {@link TouchHal#NODE_PALM_TO_SLEEP} (node 167, {@code palm_to_sleep_enable},
 *     HBP 0x1009) at startup via {@code isTouchNodeSupport(0, 167)}.
 * <li>Always active when supported (matching stock, which has no Settings toggle).
 * <li>Writes {@code "1"} iff the keyguard is locked AND the device is interactive, else
 *     {@code "0"}.
 * <li>When armed, a palm over the panel makes HBP inject {@code KEY_SLEEP}
 *     ({@code KEYCODE_SLEEP}) on {@code "touchpanel"}; our {@code PhoneWindowManager}
 *     allow-list (configured in {@code VibeOSMacanTouchFrameworkRes}) permits it only while
 *     a stock-allowed lock-screen window is focused.
 * </ul>
 */
final class PalmToSleep {
    private static final String TAG = TouchHal.TAG;

    private final Context mContext;
    private final TouchHal mHal = new TouchHal();
    private final Handler mHandler;
    private final PowerManager mPower;
    private final KeyguardManager mKeyguard;

    PalmToSleep(Context context) {
        mContext = context;
        HandlerThread t = new HandlerThread("palmToSleep");
        t.start();
        mHandler = new Handler(t.getLooper());
        mPower = context.getSystemService(PowerManager.class);
        mKeyguard = context.getSystemService(KeyguardManager.class);
    }

    void start() {
        mHandler.post(() -> {
            boolean supported = mHal.isSupported(
                    TouchHal.DEVICE_MAIN, TouchHal.NODE_PALM_TO_SLEEP);
            Log.i(TAG, "palm to sleep (node 167) supported=" + supported);
            if (!supported) {
                return;
            }

            mKeyguard.addKeyguardLockedStateListener(mHandler::post,
                    locked -> sync("keyguard=" + locked));

            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_USER_PRESENT);
            f.addAction(Intent.ACTION_USER_SWITCHED);
            mContext.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent intent) {
                    final String action = intent.getAction();
                    mHandler.post(() -> sync(action));
                }
            }, f, Context.RECEIVER_NOT_EXPORTED);

            sync("start");
        });
    }

    private void sync(String why) {
        boolean locked = mKeyguard.isKeyguardLocked();
        boolean interactive = mPower.isInteractive();
        String want = GestureLogic.palmToSleepNodeValue(locked, interactive);
        String now = mHal.read(TouchHal.DEVICE_MAIN, TouchHal.NODE_PALM_TO_SLEEP);
        if (now != null && now.trim().equals(want)) {
            return;
        }
        Integer r = mHal.write(TouchHal.DEVICE_MAIN, TouchHal.NODE_PALM_TO_SLEEP, want);
        String after = mHal.read(TouchHal.DEVICE_MAIN, TouchHal.NODE_PALM_TO_SLEEP);
        Log.i(TAG, "node " + TouchHal.NODE_PALM_TO_SLEEP + " <- " + want + " (" + why
                + ", locked=" + locked + ", interactive=" + interactive + "): result " + r
                + ", reads " + (after == null ? null : after.trim()));
    }
}

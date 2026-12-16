// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.pluskey;

import android.app.KeyguardManager;
import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.provider.Settings;
import android.util.Log;

/**
 * Stock's pocket guard (system_server, OplusInputGestureMonitorUtils): the wake-up sensor
 * 33171075 is registered 50 ms after the keyguard locks, only if the device is locked and
 * airplane mode is off, and unregistered when the keyguard unlocks. A reading of 0.0 is near:
 * the press is dropped. So the guard only applies on a locked device.
 */
final class PocketGuard implements SensorEventListener, KeyguardManager.KeyguardLockedStateListener {
    private static final String TAG = ActionKeyController.TAG;
    private static final int SENSOR_TYPE = 33171075;
    private static final long REGISTER_DELAY_MS = 50;

    private final Context mContext;
    private final Handler mHandler;
    private final SensorManager mSensors;
    private final KeyguardManager mKeyguard;
    private Sensor mSensor;
    private boolean mEnabled;
    private boolean mRegistered;
    private volatile boolean mNear;

    PocketGuard(Context context, Handler handler) {
        mContext = context;
        mHandler = handler;
        mSensors = context.getSystemService(SensorManager.class);
        mKeyguard = context.getSystemService(KeyguardManager.class);
    }

    void start(boolean enabled) {
        mEnabled = enabled;
        mSensor = mSensors.getDefaultSensor(SENSOR_TYPE, true);
        Log.i(TAG, "pocket sensor: " + mSensor + " enabled=" + enabled);
        if (mSensor == null) {
            return;
        }
        mKeyguard.addKeyguardLockedStateListener(mContext.getMainExecutor(), this);
        onKeyguardLockedStateChanged(mKeyguard.isKeyguardLocked());
    }

    /**
     * Enables or disables pocket-sensor registration when the active Plus key action changes.
     * Unregisters immediately when the action is `"nothing"` or pocket-exempt (`"ring_mode"`).
     */
    void setEnabled(boolean enabled) {
        if (mEnabled == enabled) {
            return;
        }
        mEnabled = enabled;
        mHandler.removeCallbacks(mRegister);
        if (!mEnabled) {
            unregister();
        } else if (mSensor != null && mKeyguard.isKeyguardLocked()) {
            mHandler.postDelayed(mRegister, REGISTER_DELAY_MS);
        }
    }

    /** Whether the sensor is covered (only known while enabled and the device is locked). */
    boolean isNear() {
        return mEnabled && mNear;
    }

    @Override
    public void onKeyguardLockedStateChanged(boolean locked) {
        mHandler.removeCallbacks(mRegister);
        if (locked && mEnabled) {
            mHandler.postDelayed(mRegister, REGISTER_DELAY_MS);
        } else {
            unregister();
        }
    }

    private final Runnable mRegister = new Runnable() {
        @Override
        public void run() {
            boolean airplane = Settings.Global.getInt(mContext.getContentResolver(),
                    Settings.Global.AIRPLANE_MODE_ON, 0) != 0;
            if (!mEnabled || mRegistered || airplane || !mKeyguard.isDeviceLocked()) {
                return;
            }
            mNear = false;
            mRegistered = mSensors.registerListener(PocketGuard.this, mSensor,
                    SensorManager.SENSOR_DELAY_NORMAL, mHandler);
            Log.i(TAG, "pocket sensor registered: " + mRegistered);
        }
    };

    private void unregister() {
        if (mRegistered) {
            mSensors.unregisterListener(this);
            mRegistered = false;
            Log.i(TAG, "pocket sensor unregistered");
        }
        mNear = false;
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        boolean near = e.values[0] == 0.0f;
        if (near != mNear) {
            Log.i(TAG, "pocket sensor: " + (near ? "near" : "far"));
        }
        mNear = near;
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}

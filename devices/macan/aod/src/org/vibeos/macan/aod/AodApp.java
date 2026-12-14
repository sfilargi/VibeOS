// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.aod;

import android.app.Application;
import android.database.ContentObserver;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;
import android.view.Display;

/**
 * Persistent system app driving macan's panel AOD light mode (IDisplayPanelFeature id 7)
 * from the vendor qti.sensor.lux_aod sensor while in STATE_DOZE / STATE_DOZE_SUSPEND,
 * keeping Longrui AOD in classic mode (id 217 = 0), and mirroring the auto-brightness
 * mode setting to the panel HAL (id 245).
 */
public final class AodApp extends Application {
    private static final String TAG = HalBinder.TAG;

    private HandlerThread mThread;
    private Handler mHandler;
    private DisplayManager mDisplayManager;
    private SensorManager mSensorManager;
    private Sensor mLuxAodSensor;
    private PanelHal mPanelHal;
    private AodPanelLogic mLogic;
    private boolean mSensorRegistered;

    private final SensorEventListener mLuxAodListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event.values != null && event.values.length > 0) {
                mLogic.onLuxAodEvent(event.values[0]);
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    private final DisplayManager.DisplayListener mDisplayListener =
            new DisplayManager.DisplayListener() {
                @Override
                public void onDisplayAdded(int displayId) {}

                @Override
                public void onDisplayRemoved(int displayId) {}

                @Override
                public void onDisplayChanged(int displayId) {
                    if (displayId == Display.DEFAULT_DISPLAY) {
                        updateDisplayState();
                    }
                }
            };

    @Override
    public void onCreate() {
        super.onCreate();
        mThread = new HandlerThread("VibeOSAod");
        mThread.start();
        mHandler = new Handler(mThread.getLooper());

        mDisplayManager = getSystemService(DisplayManager.class);
        mSensorManager = getSystemService(SensorManager.class);
        mPanelHal = new PanelHal();
        mLuxAodSensor = findLuxAodSensor();

        AodPanelLogic.PanelSink sink = new AodPanelLogic.PanelSink() {
            @Override
            public void setPanelFeature(int featureId, int value) {
                Integer ret = mPanelHal.set(featureId, value);
                Log.i(TAG, "panel feature " + featureId + " <- " + value + " (ret=" + ret + ")");
            }

            @Override
            public void setLuxAodSensorEnabled(boolean enabled) {
                updateLuxAodRegistration(enabled);
            }
        };

        AodPanelLogic.Scheduler scheduler = new AodPanelLogic.Scheduler() {
            @Override
            public void schedule(Runnable action, long delayMs) {
                mHandler.postDelayed(action, delayMs);
            }

            @Override
            public void cancel(Runnable action) {
                mHandler.removeCallbacks(action);
            }
        };

        mLogic = new AodPanelLogic(sink, scheduler);

        if (mDisplayManager != null) {
            mDisplayManager.registerDisplayListener(mDisplayListener, mHandler);
        }

        Uri brightnessModeUri = Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE);
        getContentResolver().registerContentObserver(
                brightnessModeUri, false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        mLogic.onAutoBrightnessSettingChanged(isAutoBrightnessEnabled());
                    }
                },
                UserHandle.USER_ALL);

        mHandler.post(() -> {
            mLogic.onBoot(isAutoBrightnessEnabled());
            updateDisplayState();
        });
    }

    private Sensor findLuxAodSensor() {
        if (mSensorManager == null) {
            return null;
        }
        Sensor s = mSensorManager.getDefaultSensor(AodPanelLogic.SENSOR_TYPE_LUX_AOD, true);
        if (s == null) {
            s = mSensorManager.getDefaultSensor(AodPanelLogic.SENSOR_TYPE_LUX_AOD, false);
        }
        if (s == null) {
            for (Sensor candidate : mSensorManager.getSensorList(Sensor.TYPE_ALL)) {
                if (AodPanelLogic.SENSOR_STRING_TYPE_LUX_AOD.equals(candidate.getStringType())) {
                    s = candidate;
                    break;
                }
            }
        }
        if (s == null) {
            Log.w(TAG, "lux_aod sensor (" + AodPanelLogic.SENSOR_STRING_TYPE_LUX_AOD + ") not found");
        } else {
            Log.i(TAG, "lux_aod sensor: " + s.getName() + " type=" + s.getType());
        }
        return s;
    }

    private void updateLuxAodRegistration(boolean enabled) {
        if (mSensorManager == null || mLuxAodSensor == null) {
            return;
        }
        if (enabled && !mSensorRegistered) {
            mSensorRegistered = mSensorManager.registerListener(
                    mLuxAodListener, mLuxAodSensor, SensorManager.SENSOR_DELAY_NORMAL, mHandler);
        } else if (!enabled && mSensorRegistered) {
            mSensorManager.unregisterListener(mLuxAodListener);
            mSensorRegistered = false;
        }
    }

    private void updateDisplayState() {
        if (mDisplayManager == null) {
            return;
        }
        Display display = mDisplayManager.getDisplay(Display.DEFAULT_DISPLAY);
        if (display != null) {
            mLogic.onDisplayStateChanged(display.getState());
        }
    }

    private boolean isAutoBrightnessEnabled() {
        int mode = Settings.System.getIntForUser(
                getContentResolver(),
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                UserHandle.USER_CURRENT);
        return mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC;
    }
}

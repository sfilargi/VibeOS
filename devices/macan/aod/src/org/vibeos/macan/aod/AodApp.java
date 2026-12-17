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
import android.os.PowerManager;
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
    private static final long DEBOUNCE_WAKELOCK_EXTRA_MS = 500L;

    private HandlerThread mThread;
    private Handler mHandler;
    private DisplayManager mDisplayManager;
    private SensorManager mSensorManager;
    private PowerManager.WakeLock mDebounceWakeLock;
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
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) {
            Log.i(TAG, "user " + UserHandle.myUserId() + ": AOD daemon runs for user 0 only");
            return;
        }
        mThread = new HandlerThread("VibeOSAod");
        mThread.start();
        mHandler = new Handler(mThread.getLooper());

        mDisplayManager = getSystemService(DisplayManager.class);
        mSensorManager = getSystemService(SensorManager.class);
        PowerManager pm = getSystemService(PowerManager.class);
        if (pm != null) {
            mDebounceWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                    "VibeOSAod:debounce");
            mDebounceWakeLock.setReferenceCounted(false);
        }
        mPanelHal = new PanelHal();
        mLuxAodSensor = findLuxAodSensor();

        AodPanelLogic.PanelSink sink = new AodPanelLogic.PanelSink() {
            @Override
            public boolean setPanelFeature(int featureId, int value) {
                Integer ret = mPanelHal.set(featureId, value);
                boolean ok = ret != null && ret == 0;
                if (ok) {
                    Log.i(TAG, "panel feature " + featureId + " <- " + value + " (ret=0)");
                } else {
                    Log.w(TAG, "panel feature " + featureId + " <- " + value
                            + " failed (ret=" + ret + ")");
                }
                return ok;
            }

            @Override
            public void setLuxAodSensorEnabled(boolean enabled) {
                updateLuxAodRegistration(enabled);
            }
        };

        AodPanelLogic.Scheduler scheduler = new AodPanelLogic.Scheduler() {
            private Runnable mScheduledAction;
            private Runnable mScheduledWrapper;

            @Override
            public void schedule(Runnable action, long delayMs) {
                cancel(action);
                Runnable wrapper = () -> {
                    if (mScheduledAction == action) {
                        mScheduledAction = null;
                        mScheduledWrapper = null;
                    }
                    try {
                        action.run();
                    } finally {
                        if (mScheduledWrapper == null) {
                            releaseDebounceWakeLock();
                        }
                    }
                };
                mScheduledAction = action;
                mScheduledWrapper = wrapper;
                acquireDebounceWakeLock(delayMs + DEBOUNCE_WAKELOCK_EXTRA_MS);
                mHandler.postDelayed(wrapper, delayMs);
            }

            @Override
            public void cancel(Runnable action) {
                if (mScheduledWrapper != null && (action == null || action == mScheduledAction)) {
                    mHandler.removeCallbacks(mScheduledWrapper);
                    mScheduledAction = null;
                    mScheduledWrapper = null;
                    releaseDebounceWakeLock();
                }
            }
        };

        mLogic = new AodPanelLogic(sink, scheduler);
        mPanelHal.registerLifecycleCallbacks(
                () -> mHandler.post(mLogic::onHalDied),
                () -> mHandler.post(mLogic::onHalReconnected));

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

    private void acquireDebounceWakeLock(long timeoutMs) {
        if (mDebounceWakeLock != null) {
            try {
                mDebounceWakeLock.acquire(timeoutMs);
            } catch (RuntimeException e) {
                Log.w(TAG, "debounce wakelock acquire failed: " + e);
            }
        }
    }

    private void releaseDebounceWakeLock() {
        if (mDebounceWakeLock != null && mDebounceWakeLock.isHeld()) {
            try {
                mDebounceWakeLock.release();
            } catch (RuntimeException e) {
                Log.w(TAG, "debounce wakelock release failed: " + e);
            }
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

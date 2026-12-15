// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraManager;
import android.os.PowerManager;
import android.util.Log;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Android wiring for flashlight high-temperature protection (TorchHeatLogic): observes
 * CameraManager.TorchCallback on the charging handler thread, reports torch state to horae
 * (tx 19, as ThermalControlMonitor), turns the torch off via CameraManager.setTorchMode,
 * and posts stock's TorchManagerService notifications.
 */
final class TorchHeat {
    private static final String TAG = Charging.TAG;
    private static final String DEFAULT_CAMERA_ID = "0";
    /** Stock ignores cameraId "-1" (case-flash accessory hook). */
    private static final String IGNORED_CAMERA_ID = "-1";
    /** As stock TorchManagerService: the warning wakes the screen and holds it bright for the
     *  30 s countdown (plus a margin so the cutoff runs before the lock times out). */
    private static final long WAKELOCK_EXTRA_MS = 5_000L;

    private final Charging mC;
    private final Context mCtx;
    private final CameraManager mCamera;
    private final PowerManager.WakeLock mWakeLock;
    private final boolean mHasFlash;
    private final Set<String> mActiveTorchIds = new LinkedHashSet<>();
    private final TorchHeatLogic mLogic;
    private boolean mAnyTorchOn;

    TorchHeat(Charging c) {
        mC = c;
        mCtx = c.context;
        mCamera = mCtx.getSystemService(CameraManager.class);
        mHasFlash = mCtx.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH);
        PowerManager pm = mCtx.getSystemService(PowerManager.class);
        PowerManager.WakeLock wl = pm == null ? null
                : pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                        | PowerManager.ACQUIRE_CAUSES_WAKEUP, "VibeOSCharging:torch-heat");
        if (wl != null) {
            wl.setReferenceCounted(false);
        }
        mWakeLock = wl;
        mLogic = new TorchHeatLogic(mHost);
    }

    void start() {
        mLogic.onStart();
        if (mCamera == null || !mHasFlash) {
            Log.i(TAG, "torch-heat: flash not available");
            return;
        }
        try {
            mCamera.registerTorchCallback(mTorchCallback, mC.handler);
            Log.i(TAG, "torch-heat: callback registered");
        } catch (RuntimeException e) {
            Log.w(TAG, "torch-heat: registerTorchCallback: " + e);
        }
    }

    /** Called from Thermal.steps() on every policy evaluation. */
    void onPolicy(int disTorch, boolean highTempProtect) {
        mLogic.onPolicy(disTorch, highTempProtect);
    }

    /** "Turn off now" action from notification 10. */
    void onCloseNow() {
        mLogic.onUserCloseNow();
    }

    private final Runnable mOffTimeout = new Runnable() {
        @Override
        public void run() {
            mLogic.onCountdownExpired();
        }
    };

    private final CameraManager.TorchCallback mTorchCallback = new CameraManager.TorchCallback() {
        @Override
        public void onTorchModeChanged(String cameraId, boolean enabled) {
            if (cameraId == null || IGNORED_CAMERA_ID.equals(cameraId)) {
                return;
            }
            if (enabled) {
                mActiveTorchIds.add(cameraId);
            } else {
                mActiveTorchIds.remove(cameraId);
            }
            updateTorchState("changed(" + cameraId + "=" + enabled + ")");
        }

        @Override
        public void onTorchModeUnavailable(String cameraId) {
            if (cameraId == null || IGNORED_CAMERA_ID.equals(cameraId)) {
                return;
            }
            if (mActiveTorchIds.remove(cameraId)) {
                updateTorchState("unavailable(" + cameraId + ")");
            }
        }
    };

    private void updateTorchState(String why) {
        boolean now = !mActiveTorchIds.isEmpty();
        if (now == mAnyTorchOn) {
            return;
        }
        mAnyTorchOn = now;
        Log.i(TAG, "torch-heat: " + why + " -> on=" + now);
        mLogic.onTorchChanged(now);
    }

    private void acquireWakeLock(long ms) {
        if (mWakeLock != null) {
            try {
                mWakeLock.acquire(ms);
            } catch (RuntimeException e) {
                Log.w(TAG, "torch-heat: wakelock acquire: " + e);
            }
        }
    }

    private void releaseWakeLock() {
        if (mWakeLock != null && mWakeLock.isHeld()) {
            try {
                mWakeLock.release();
            } catch (RuntimeException e) {
                Log.w(TAG, "torch-heat: wakelock release: " + e);
            }
        }
    }

    private final TorchHeatLogic.Host mHost = new TorchHeatLogic.Host() {
        @Override
        public boolean setTorchOff() {
            if (mCamera == null || !mHasFlash) {
                return false;
            }
            List<String> targets = mActiveTorchIds.isEmpty()
                    ? List.of(DEFAULT_CAMERA_ID)
                    : new ArrayList<>(mActiveTorchIds);
            boolean anySucceeded = false;
            for (String id : targets) {
                try {
                    Log.i(TAG, "torch-heat: setTorchMode(" + id + ", false)");
                    mCamera.setTorchMode(id, false);
                    anySucceeded = true;
                } catch (CameraAccessException | IllegalArgumentException | SecurityException e) {
                    Log.w(TAG, "torch-heat: setTorchMode(" + id + ", false) failed: " + e);
                    mActiveTorchIds.remove(id);
                } catch (RuntimeException e) {
                    Log.w(TAG, "torch-heat: setTorchMode(" + id + ", false) error: " + e);
                    mActiveTorchIds.remove(id);
                }
            }
            if (!anySucceeded) {
                mAnyTorchOn = !mActiveTorchIds.isEmpty();
                mLogic.onTorchOffFailed();
            }
            return anySucceeded;
        }

        @Override
        public void reportHoraeTorch(boolean on) {
            mC.horae.torch(on);
        }

        @Override
        public void putCameraTorch(int value) {
            Log.i(TAG, "torch-heat: " + Keys.CAMERA_TORCH + "=" + value);
            Keys.put(mCtx, Keys.CAMERA_TORCH, value);
        }

        @Override
        public void putFlashlightHideIcon(int value) {
            Log.i(TAG, "torch-heat: " + Keys.FLASHLIGHT_HIDE_ICON + "=" + value);
            Keys.put(mCtx, Keys.FLASHLIGHT_HIDE_ICON, value);
        }

        @Override
        public void notifyCountdown(int seconds) {
            if (!mHasFlash) {
                return;
            }
            mC.notifier.torchCountdown(seconds);
        }

        @Override
        public void notifyUnavailable() {
            if (!mHasFlash) {
                return;
            }
            mC.notifier.torchUnavailable();
        }

        @Override
        public void notifyTurnedOff() {
            if (!mHasFlash) {
                return;
            }
            mC.notifier.torchTurnedOff();
        }

        @Override
        public void cancelNotifyIn() {
            mC.notifier.cancel(Notifier.ID_TORCH_IN);
            releaseWakeLock();
        }

        @Override
        public void cancelNotifyOut() {
            mC.notifier.cancel(Notifier.ID_TORCH_OUT);
        }

        @Override
        public void scheduleOff(long delayMs) {
            mC.handler.removeCallbacks(mOffTimeout);
            mC.handler.postDelayed(mOffTimeout, delayMs);
            acquireWakeLock(delayMs + WAKELOCK_EXTRA_MS);
        }

        @Override
        public void cancelScheduledOff() {
            mC.handler.removeCallbacks(mOffTimeout);
            releaseWakeLock();
        }
    };
}

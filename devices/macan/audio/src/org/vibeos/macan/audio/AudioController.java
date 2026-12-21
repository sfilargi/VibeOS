// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.UserHandle;
import android.util.Log;
import android.view.OrientationEventListener;

import org.vibeos.macan.audio.core.AudioParamsPolicy;
import org.vibeos.macan.audio.core.CamcorderMicPolicy;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * Thin hardware audio HAL parameter shim for OnePlus 15R (macan).
 *
 * Bridges standard AOSP events to the immutable vendor audio HAL
 * ({@code /vendor/lib64/libopluspal.so} and {@code libaudiocorehal.qti.so})
 * strictly through {@link AudioManager#setParameters(String)}:
 *  - Boot-time and audioserver-restart HAL init ({@code speaker_mute=Off},
 *    {@code ringer_mode}, {@code audio_det_enable=1}, {@code init_atlas=1});
 *  - AOSP {@link AudioManager#INTERNAL_RINGER_MODE_CHANGED_ACTION} -> {@code ringer_mode=<0|1|2>};
 *  - Camera open + device orientation -> {@code vendor_audiorecord_orientation=<0|90|180|270>}.
 */
final class AudioController {
    static final String TAG = "VibeOSMacanAudio";

    private final Context mContext;
    private final AudioManager mAudioManager;
    private final PowerManager mPowerManager;
    private final HandlerThread mWorkerThread;
    private final Handler mHandler;
    private final Handler mMainHandler;
    private final Executor mWorkerExecutor;

    private final CamcorderMicPolicy mCamcorderMic = new CamcorderMicPolicy();
    private final Set<String> mOpenCameraIds = new HashSet<>();
    private OrientationEventListener mOrientationListener;
    private boolean mStarted;

    private final Runnable mDelayedAudioDetectSync =
            () -> sendParam(AudioParamsPolicy.audioDetectEnableParam(true));

    AudioController(Context context) {
        mContext = context.getApplicationContext();
        mAudioManager = mContext.getSystemService(AudioManager.class);
        mPowerManager = mContext.getSystemService(PowerManager.class);
        mWorkerThread = new HandlerThread("VibeOSMacanAudio");
        mWorkerThread.start();
        mHandler = new Handler(mWorkerThread.getLooper());
        mMainHandler = new Handler(Looper.getMainLooper());
        mWorkerExecutor = mHandler::post;
    }

    synchronized void start() {
        if (mStarted) {
            return;
        }
        mStarted = true;
        mHandler.post(this::initOnWorker);
    }

    private void initOnWorker() {
        if (mAudioManager == null) {
            Log.e(TAG, "AudioManager unavailable; skipping audio HAL init");
            return;
        }
        sendBootParameters();
        registerAudioServerStateCallback();
        registerRingerAndScreenReceivers();
        registerCamcorderOrientationTracker();
    }

    private AudioParamsPolicy.Snapshot currentSnapshot() {
        return new AudioParamsPolicy.Snapshot(
                /* underWaterCameraActive= */ false,
                mAudioManager.getRingerModeInternal(),
                /* ringNotDuplicateOutput= */ false,
                /* voiceIsolationEnabled= */ false,
                /* voiceIsolationActive= */ false,
                /* audioDetectEnabled= */ true);
    }

    private void sendBootParameters() {
        for (String kv : AudioParamsPolicy.bootParameters(currentSnapshot())) {
            sendParam(kv);
        }
    }

    private void registerAudioServerStateCallback() {
        mAudioManager.setAudioServerStateCallback(
                mWorkerExecutor,
                new AudioManager.AudioServerStateCallback() {
                    @Override
                    public void onAudioServerDown() {
                        mHandler.removeCallbacks(mDelayedAudioDetectSync);
                    }

                    @Override
                    public void onAudioServerUp() {
                        for (String kv : AudioParamsPolicy.audioServerRestartImmediateParameters(
                                currentSnapshot())) {
                            sendParam(kv);
                        }
                        mHandler.removeCallbacks(mDelayedAudioDetectSync);
                        mHandler.postDelayed(
                                mDelayedAudioDetectSync,
                                AudioParamsPolicy.AUDIO_SERVER_RESTART_DETECT_DELAY_MS);
                    }
                });
    }

    private void registerRingerAndScreenReceivers() {
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        // Forward AOSP ringer-mode changes to libopluspal.so via AudioManager.setParameters
        // (AudioService.java:7703 broadcasts INTERNAL_RINGER_MODE_CHANGED_ACTION on every change).
        f.addAction(AudioManager.INTERNAL_RINGER_MODE_CHANGED_ACTION);
        mContext.registerReceiverAsUser(
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        String action = intent.getAction();
                        if (AudioManager.INTERNAL_RINGER_MODE_CHANGED_ACTION.equals(action)) {
                            mHandler.post(AudioController.this::syncRingerModeParameter);
                        } else if (Intent.ACTION_SCREEN_OFF.equals(action)
                                || Intent.ACTION_SCREEN_ON.equals(action)) {
                            mHandler.post(AudioController.this::updateCamcorderOrientationState);
                        }
                    }
                },
                UserHandle.ALL,
                f,
                null,
                mHandler);
    }

    private void syncRingerModeParameter() {
        sendParam(AudioParamsPolicy.ringerModeParam(mAudioManager.getRingerModeInternal()));
    }

    private void registerCamcorderOrientationTracker() {
        CameraManager cm = mContext.getSystemService(CameraManager.class);
        if (cm == null) {
            return;
        }
        mMainHandler.post(() -> {
            mOrientationListener = new OrientationEventListener(mContext) {
                @Override
                public void onOrientationChanged(int orientation) {
                    mHandler.post(() -> {
                        String param = mCamcorderMic.onOrientationChanged(orientation);
                        if (param != null) {
                            sendParam(param);
                        }
                    });
                }
            };
        });
        cm.registerAvailabilityCallback(
                new CameraManager.AvailabilityCallback() {
                    @Override
                    public void onCameraUnavailable(String cameraId) {
                        mOpenCameraIds.add(cameraId);
                        updateCamcorderOrientationState();
                    }

                    @Override
                    public void onCameraAvailable(String cameraId) {
                        mOpenCameraIds.remove(cameraId);
                        updateCamcorderOrientationState();
                    }
                },
                mHandler);
    }

    private void updateCamcorderOrientationState() {
        boolean shouldTrack = !mOpenCameraIds.isEmpty()
                && mPowerManager != null
                && mPowerManager.isInteractive();
        mMainHandler.post(() -> {
            if (mOrientationListener == null) {
                return;
            }
            if (shouldTrack) {
                if (mOrientationListener.canDetectOrientation()) {
                    mOrientationListener.enable();
                }
            } else {
                mOrientationListener.disable();
                mHandler.post(mCamcorderMic::reset);
            }
        });
    }

    private void sendParam(String kv) {
        try {
            mAudioManager.setParameters(kv);
            Log.d(TAG, "setParameters(" + kv + ")");
        } catch (RuntimeException e) {
            Log.w(TAG, "setParameters(" + kv + ") failed: " + e);
        }
    }
}

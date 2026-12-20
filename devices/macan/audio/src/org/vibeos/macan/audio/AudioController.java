// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio;

import android.app.ActivityTaskManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.hardware.camera2.CameraManager;
import android.media.AudioAttributes;
import android.media.AudioDeviceAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.provider.Settings;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;
import android.util.Log;
import android.view.OrientationEventListener;

import org.vibeos.macan.audio.core.AudioParamsPolicy;
import org.vibeos.macan.audio.core.CamcorderMicPolicy;
import org.vibeos.macan.audio.core.MuteOnCallPolicy;
import org.vibeos.macan.audio.core.ThermalVolumePolicy;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * Runtime controller for macan audio parameters and policies (W7.31, W7.32, W7.33).
 *
 * Manages:
 *  - Boot-time & audioserver-restart HAL parameters (init_atlas, audio_det_enable,
 *    speaker_mute, ringer_mode, ring_not_duplicate_output, Voice Isolation v2);
 *  - Mute on call (stock OplusMuteOnCall);
 *  - Thermal speaker volume limiting via horae (stock OplusAtlasDecreaseVolumeforTemp);
 *  - Camcorder mic orientation parameter updates while a camera is open.
 */
final class AudioController {
    static final String TAG = "VibeOSMacanAudio";

    private static final String THERMAL_CHANNEL_ID = "VOLID";
    private static final int THERMAL_NOTIFICATION_ID = 6;
    private static final AudioAttributes MUSIC_ATTRIBUTES =
            new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build();

    private final Context mContext;
    private final ContentResolver mResolver;
    private final AudioManager mAudioManager;
    private final PowerManager mPowerManager;
    private final HandlerThread mWorkerThread;
    private final Handler mHandler;
    private final Handler mMainHandler;
    private final Executor mWorkerExecutor;

    private final MuteOnCallPolicy mMuteOnCall = new MuteOnCallPolicy();
    private final ThermalVolumePolicy mThermalPolicy = new ThermalVolumePolicy();
    private final CamcorderMicPolicy mCamcorderMic = new CamcorderMicPolicy();

    private final Set<String> mOpenCameraIds = new HashSet<>();
    private OrientationEventListener mOrientationListener;
    private HoraeClient mHorae;

    private static final String PROP_EXTERNAL_CALL_VOICE_CONTROLLER =
            "ro.vibeos.audio.call_voice_controller";

    private final boolean mDelegateVoiceIsolation =
            SystemProperties.getBoolean(PROP_EXTERNAL_CALL_VOICE_CONTROLLER, false);
    private boolean mStarted;
    private boolean mLastVoiceIsolationActive;
    private int mPendingThermalSteps;

    private final Runnable mDelayedAudioDetectSync = this::runDelayedAudioDetectSync;
    private final Runnable mDelayedMuteTask = this::runDelayedMute;
    private final Runnable mDelayedUnmuteTask = this::runDelayedUnmute;
    private final Runnable mThermalStepRunnable = this::runThermalStep;

    private void runDelayedAudioDetectSync() {
        sendParam(AudioParamsPolicy.audioDetectEnableParam(true));
    }

    private void runDelayedMute() {
        boolean active = mAudioManager.isMusicActive();
        boolean alreadyMuted = mAudioManager.isStreamMute(AudioManager.STREAM_MUSIC);
        if (mMuteOnCall.commitMute(active, alreadyMuted)) {
            Log.i(TAG, "muteOnCall: muting STREAM_MUSIC (delayed)");
            mAudioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0);
        }
    }

    private void runDelayedUnmute() {
        if (mMuteOnCall.commitUnmute()) {
            Log.i(TAG, "muteOnCall: unmuting STREAM_MUSIC (delayed)");
            mAudioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0);
        }
    }

    private void runThermalStep() {
        if (mPendingThermalSteps <= 0) {
            return;
        }
        mPendingThermalSteps--;
        Log.i(TAG, "thermalVolume: stepping down STREAM_MUSIC (remaining="
                + mPendingThermalSteps + ")");
        mAudioManager.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_LOWER,
                AudioManager.FLAG_PLAY_SOUND);
        if (mPendingThermalSteps > 0) {
            mHandler.postDelayed(mThermalStepRunnable, ThermalVolumePolicy.STEP_INTERVAL_MS);
        }
    }

    AudioController(Context context) {
        mContext = context.getApplicationContext();
        mResolver = mContext.getContentResolver();
        mAudioManager = mContext.getSystemService(AudioManager.class);
        mPowerManager = mContext.getSystemService(PowerManager.class);
        mWorkerThread = new HandlerThread("VibeOSAudioWorker");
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
        Log.i(TAG, "starting macan audio controller");
        mHandler.post(this::initOnWorker);
    }

    private void initOnWorker() {
        applyBootParameters();
        registerSettingsObservers();
        registerAudioServerCallback();
        if (!mDelegateVoiceIsolation) {
            registerVoiceIsolationListeners();
        }
        registerCallStateListener();
        registerScreenAndUserReceivers();
        registerCamcorderOrientationTracker();
        mHorae = new HoraeClient(mHandler, this::onThermalLevel);
        mHorae.start();
    }

    private AudioParamsPolicy.Snapshot currentSnapshot() {
        boolean underwater = readSystemInt(Keys.SYS_UNDER_WATER_CAMERA_STATUS, 0) == 1;
        int ringerMode = mAudioManager.getRingerModeInternal();
        boolean btOnlyRing = Settings.Global.getInt(
                mResolver, Keys.GLOBAL_RING_NOT_DUPLICATE_OUTPUT, 0) == 1;
        boolean ncEnabled = readSystemInt(Keys.SYS_VOICE_CALL_NC_ENABLED, 0) == 1;
        boolean superSave = readSystemInt(Keys.SYS_SUPER_POWERSAVE_MODE, 0) == 1;
        boolean ncActive = AudioParamsPolicy.computeVoiceIsolationActive(
                ncEnabled, superSave, mAudioManager.getMode(), activeCallOutputDeviceType());
        mLastVoiceIsolationActive = ncActive;
        return new AudioParamsPolicy.Snapshot(
                underwater, ringerMode, btOnlyRing, ncEnabled, ncActive, /*audioDetectEnabled=*/true);
    }

    private void applyBootParameters() {
        AudioParamsPolicy.Snapshot snap = currentSnapshot();
        for (String kv : AudioParamsPolicy.bootParameters(snap)) {
            if (mDelegateVoiceIsolation && isVoiceIsolationParam(kv)) {
                continue;
            }
            sendParam(kv);
        }
        if (!mDelegateVoiceIsolation) {
            publishVoiceIsolationState(snap.voiceIsolationActive, /*broadcast=*/false);
        }
    }

    private void onAudioServerRestarted() {
        Log.i(TAG, "audioserver restarted; re-applying HAL parameters");
        AudioParamsPolicy.Snapshot snap = currentSnapshot();
        for (String kv : AudioParamsPolicy.audioServerRestartImmediateParameters(snap)) {
            if (mDelegateVoiceIsolation && isVoiceIsolationParam(kv)) {
                continue;
            }
            sendParam(kv);
        }
        mHandler.removeCallbacks(mDelayedAudioDetectSync);
        mHandler.postDelayed(
                mDelayedAudioDetectSync, AudioParamsPolicy.AUDIO_SERVER_RESTART_DETECT_DELAY_MS);
    }

    private static boolean isVoiceIsolationParam(String kv) {
        return kv.startsWith(AudioParamsPolicy.KEY_VOICE_CALL_NC_ENABLED + "=")
                || kv.startsWith(AudioParamsPolicy.KEY_VOICE_CALL_NC_STATE + "=");
    }

    private void registerAudioServerCallback() {
        mAudioManager.setAudioServerStateCallback(
                mWorkerExecutor,
                new AudioManager.AudioServerStateCallback() {
                    @Override
                    public void onAudioServerDown() {
                        Log.w(TAG, "audioserver down");
                    }

                    @Override
                    public void onAudioServerUp() {
                        onAudioServerRestarted();
                    }
                });
    }

    private void registerSettingsObservers() {
        ContentObserver observer = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                syncSettingsParameters();
            }
        };
        mResolver.registerContentObserver(
                Settings.System.getUriFor(Keys.SYS_UNDER_WATER_CAMERA_STATUS),
                false, observer, UserHandle.USER_ALL);
        if (!mDelegateVoiceIsolation) {
            mResolver.registerContentObserver(
                    Settings.System.getUriFor(Keys.SYS_VOICE_CALL_NC_ENABLED),
                    false, observer, UserHandle.USER_ALL);
            mResolver.registerContentObserver(
                    Settings.System.getUriFor(Keys.SYS_SUPER_POWERSAVE_MODE),
                    false, observer, UserHandle.USER_ALL);
        }
        mResolver.registerContentObserver(
                Settings.Global.getUriFor(Keys.GLOBAL_RING_NOT_DUPLICATE_OUTPUT),
                false, observer);
    }

    private void syncSettingsParameters() {
        boolean underwater = readSystemInt(Keys.SYS_UNDER_WATER_CAMERA_STATUS, 0) == 1;
        sendParam(AudioParamsPolicy.speakerMuteParam(underwater));

        boolean btOnlyRing = Settings.Global.getInt(
                mResolver, Keys.GLOBAL_RING_NOT_DUPLICATE_OUTPUT, 0) == 1;
        sendParam(AudioParamsPolicy.ringNotDuplicateOutputParam(btOnlyRing));

        if (!mDelegateVoiceIsolation) {
            evaluateVoiceIsolation();
        }
    }

    private void registerVoiceIsolationListeners() {
        mAudioManager.addOnModeChangedListener(mWorkerExecutor, mode -> evaluateVoiceIsolation());
        mAudioManager.addOnCommunicationDeviceChangedListener(
                mWorkerExecutor, device -> evaluateVoiceIsolation());
    }

    private void evaluateVoiceIsolation() {
        boolean ncEnabled = readSystemInt(Keys.SYS_VOICE_CALL_NC_ENABLED, 0) == 1;
        boolean superSave = readSystemInt(Keys.SYS_SUPER_POWERSAVE_MODE, 0) == 1;
        int mode = mAudioManager.getMode();
        int outDev = activeCallOutputDeviceType();
        boolean active = AudioParamsPolicy.computeVoiceIsolationActive(
                ncEnabled, superSave, mode, outDev);

        sendParam(AudioParamsPolicy.voiceIsolationEnabledParam(ncEnabled));
        sendParam(AudioParamsPolicy.voiceIsolationStateParam(active));
        if (active != mLastVoiceIsolationActive) {
            mLastVoiceIsolationActive = active;
            publishVoiceIsolationState(active, /*broadcast=*/true);
        }
    }

    private void publishVoiceIsolationState(boolean active, boolean broadcast) {
        try {
            Settings.Global.putInt(mResolver, Keys.GLOBAL_VOICE_CALL_NC_STATE, active ? 1 : 0);
        } catch (RuntimeException e) {
            Log.w(TAG, "put op_voice_call_nc_state failed: " + e);
        }
        if (broadcast) {
            Intent intent = new Intent(Keys.ACTION_AUDIO_NCSTATE_UPDATE);
            intent.putExtra("nc_state", active ? 1 : 0);
            mContext.sendBroadcastAsUser(intent, UserHandle.ALL);
        }
    }

    private int activeCallOutputDeviceType() {
        AudioDeviceInfo comm = mAudioManager.getCommunicationDevice();
        if (comm != null) {
            return comm.getType();
        }
        return AudioParamsPolicy.DEVICE_BUILTIN_EARPIECE;
    }

    private void registerCallStateListener() {
        TelephonyManager tm = mContext.getSystemService(TelephonyManager.class);
        if (tm == null) {
            Log.w(TAG, "TelephonyManager unavailable; mute-on-call disabled");
            return;
        }
        try {
            tm.registerTelephonyCallback(mWorkerExecutor, new CallStateHandler());
        } catch (RuntimeException e) {
            Log.w(TAG, "registerTelephonyCallback failed: " + e);
        }
    }

    private final class CallStateHandler extends TelephonyCallback
            implements TelephonyCallback.CallStateListener {
        @Override
        public void onCallStateChanged(int state) {
            handleCallStateChanged(state);
        }
    }

    private void handleCallStateChanged(int callState) {
        mHandler.removeCallbacks(mDelayedMuteTask);
        mHandler.removeCallbacks(mDelayedUnmuteTask);

        boolean featureEnabled = readSystemInt(Keys.SYS_MUTE_ON_CALL, 1) != 0;
        boolean musicActive = mAudioManager.isMusicActive();
        boolean musicMuted = mAudioManager.isStreamMute(AudioManager.STREAM_MUSIC);
        boolean wiredHeadset = isWiredHeadsetConnected();
        boolean btAudio = isBluetoothAudioConnected();
        int mode = mAudioManager.getMode();

        MuteOnCallPolicy.Decision decision = mMuteOnCall.onCallStateChanged(
                featureEnabled, callState, musicActive, musicMuted, wiredHeadset, btAudio, mode);

        switch (decision.action) {
            case MUTE_NOW:
                if (mMuteOnCall.commitMute(musicActive, musicMuted)) {
                    Log.i(TAG, "muteOnCall: muting STREAM_MUSIC immediately");
                    mAudioManager.adjustStreamVolume(
                            AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0);
                }
                break;
            case MUTE_DELAYED:
                mHandler.postDelayed(mDelayedMuteTask, decision.delayMs);
                break;
            case UNMUTE_NOW:
                if (mMuteOnCall.commitUnmute()) {
                    Log.i(TAG, "muteOnCall: unmuting STREAM_MUSIC immediately");
                    mAudioManager.adjustStreamVolume(
                            AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0);
                }
                break;
            case UNMUTE_DELAYED:
                mHandler.postDelayed(mDelayedUnmuteTask, decision.delayMs);
                break;
            case NONE:
            default:
                break;
        }
    }

    private boolean isWiredHeadsetConnected() {
        for (AudioDeviceInfo dev : mAudioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = dev.getType();
            if (t == AudioDeviceInfo.TYPE_WIRED_HEADSET
                    || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                    || t == AudioDeviceInfo.TYPE_USB_HEADSET) {
                return true;
            }
        }
        return false;
    }

    private boolean isBluetoothAudioConnected() {
        for (AudioDeviceInfo dev : mAudioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = dev.getType();
            if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                    || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                    || t == AudioDeviceInfo.TYPE_BLE_HEADSET
                    || t == AudioDeviceInfo.TYPE_BLE_SPEAKER) {
                return true;
            }
        }
        return false;
    }

    private void onThermalLevel(int level) {
        boolean thermalSafetyMode = readSecureInt(Keys.SECURE_THERMAL_SAFETY_MODE, 0) == 1;
        String fgPkg = getForegroundPackageName();
        int curVol = mAudioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        int maxVol = mAudioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        boolean isMax = (maxVol > 0 && curVol >= maxVol);
        boolean isSpeaker = isMusicRoutedToSpeaker();

        ThermalVolumePolicy.TriggerPlan plan = mThermalPolicy.evaluate(
                level, fgPkg, thermalSafetyMode, isSpeaker, isMax, SystemClock.elapsedRealtime());
        if (plan == null) {
            return;
        }
        Log.i(TAG, "thermalVolume triggered: level=" + level + " pkg=" + fgPkg
                + " steps=" + plan.steps);
        mHandler.removeCallbacks(mThermalStepRunnable);
        mPendingThermalSteps = plan.steps;
        mHandler.post(mThermalStepRunnable);
        if (plan.showNotification) {
            postThermalVolumeNotification();
        }
    }

    private boolean isMusicRoutedToSpeaker() {
        List<AudioDeviceAttributes> devices =
                mAudioManager.getDevicesForAttributes(MUSIC_ATTRIBUTES);
        for (AudioDeviceAttributes device : devices) {
            if (device.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                return true;
            }
        }
        return false;
    }

    private String getForegroundPackageName() {
        try {
            ActivityTaskManager.RootTaskInfo top =
                    ActivityTaskManager.getService().getFocusedRootTaskInfo();
            if (top != null && top.topActivity != null) {
                return top.topActivity.getPackageName();
            }
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "getFocusedRootTaskInfo failed", e);
        }
        return null;
    }

    private void postThermalVolumeNotification() {
        NotificationManager nm = mContext.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        NotificationChannel ch = new NotificationChannel(
                THERMAL_CHANNEL_ID,
                mContext.getString(R.string.thermal_volume_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT);
        nm.createNotificationChannel(ch);

        Notification n = new Notification.Builder(mContext, THERMAL_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_audio_features)
                .setContentTitle(mContext.getString(R.string.thermal_volume_notification_title))
                .setContentText(mContext.getString(R.string.thermal_volume_notification_text))
                .setAutoCancel(true)
                .build();
        nm.notify(THERMAL_NOTIFICATION_ID, n);
    }

    private void registerScreenAndUserReceivers() {
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_SWITCHED);
        // Forward AOSP ringer-mode changes to libopluspal.so via AudioManager.setParameters
        // (AudioService.java:7703 broadcasts INTERNAL_RINGER_MODE_CHANGED_ACTION on every change).
        f.addAction(AudioManager.INTERNAL_RINGER_MODE_CHANGED_ACTION);
        mContext.registerReceiverAsUser(
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        String action = intent.getAction();
                        if (Intent.ACTION_USER_SWITCHED.equals(action)) {
                            mHandler.post(AudioController.this::syncSettingsParameters);
                        } else if (AudioManager.INTERNAL_RINGER_MODE_CHANGED_ACTION.equals(action)) {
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

    private int readSystemInt(String key, int def) {
        return Settings.System.getIntForUser(mResolver, key, def, UserHandle.USER_CURRENT);
    }

    private int readSecureInt(String key, int def) {
        return Settings.Secure.getIntForUser(mResolver, key, def, UserHandle.USER_CURRENT);
    }
}

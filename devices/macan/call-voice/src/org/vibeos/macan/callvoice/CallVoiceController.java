// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.callvoice;

import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.AudioRecordingConfiguration;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.UserHandle;
import android.os.UserManager;
import android.provider.Settings;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;
import android.util.Log;

import org.vibeos.macan.callvoice.core.VoiceIsolationPolicy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Runtime controller for stock OxygenOS Voice Isolation v2 ("Clear Voice", W1.5)
 * on OnePlus 15R (macan).
 *
 * Drives vendor libaudiocorehal.qti.so (OplusModulePrimary) parameters:
 *   - op_voice_call_nc_enabled=<0|1>
 *   - update_voice_call_nc_state=<0|1>
 *
 * Matches stock AudioService / AudioServiceExtImpl timings and state gating:
 *   - Clears stale Settings.Global.op_voice_call_nc_state at boot;
 *   - Immediately deactivates (0 ms) on MODE_NORMAL / MODE_RINGTONE;
 *   - Debounces (500 ms) evaluation on call/VoIP mode, route, recording, and setting changes;
 *   - Syncs op_voice_call_nc_enabled to HAL after 2000 ms on user switch toggle (and
 *     immediately on boot, audioserver restart, and user switch);
 *   - Deduplicates HAL writes and re-applies state on audioserver restart;
 *   - Broadcasts android.media.ACTION_AUDIO_NCSTATE_UPDATE (with 3000 ms follow-up on off);
 *   - Posts silent ongoing "Clear Voice working" indicator while active and one-time
 *     unsupported-headphones notice when Clear Voice is enabled during a headset call.
 */
final class CallVoiceController {
    static final String TAG = "VibeOSMacanCallVoice";

    private static final String CHANNEL_ACTIVE_ID = "clear_voice_active";
    private static final String CHANNEL_NOTICE_ID = "clear_voice_notice";
    private static final int NOTIFICATION_ACTIVE_ID = 101;
    private static final int NOTIFICATION_HEADSET_ID = 102;

    private final Context mContext;
    private final ContentResolver mResolver;
    private final AudioManager mAudioManager;
    private final HandlerThread mWorkerThread;
    private final Handler mHandler;
    private final Executor mWorkerExecutor;
    private final VoiceIsolationPolicy.HalSyncTracker mTracker =
            new VoiceIsolationPolicy.HalSyncTracker();
    private final VoiceIsolationPolicy.UserNotificationTracker mActiveNoticeTracker =
            new VoiceIsolationPolicy.UserNotificationTracker();
    private final VoiceIsolationPolicy.UserNotificationTracker mHeadsetNoticeTracker =
            new VoiceIsolationPolicy.UserNotificationTracker();

    private boolean mStarted;
    private int mCallState = VoiceIsolationPolicy.CALL_STATE_IDLE;

    private final Runnable mEvalTask = this::evaluateNow;
    private final Runnable mSwitchSyncTask = this::syncSwitchToHalNow;
    private final Runnable mOffRebroadcastTask = () -> sendNcStateBroadcast(/*active=*/false);

    CallVoiceController(Context context) {
        mContext = context.getApplicationContext();
        mResolver = mContext.getContentResolver();
        mAudioManager = mContext.getSystemService(AudioManager.class);
        mWorkerThread = new HandlerThread("VibeOSCallVoiceWorker");
        mWorkerThread.start();
        mHandler = new Handler(mWorkerThread.getLooper());
        mWorkerExecutor = mHandler::post;
    }

    synchronized void start() {
        if (mStarted) {
            return;
        }
        mStarted = true;
        Log.i(TAG, "starting macan Clear Voice (Voice Isolation v2) controller");
        mHandler.post(this::initOnWorker);
    }

    private void initOnWorker() {
        // Stock AudioServiceExtImpl.init() L546-548: clear stale state from previous session.
        if (Settings.Global.getInt(mResolver, Keys.GLOBAL_VOICE_CALL_NC_STATE, 0) == 1) {
            writeGlobalNcState(0);
        }

        // Initial HAL sync: send op_voice_call_nc_enabled=<0|1> and update_voice_call_nc_state=<0|1>.
        syncSwitchToHalNow();
        evaluateNow();

        registerSettingsObservers();
        registerAudioListeners();
        registerCallStateListener();
        registerBroadcastReceivers();
    }

    private void registerSettingsObservers() {
        ContentObserver ncSwitchObserver = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                // Stock VocalProminenceContentObserver: 500 ms state eval + 2000 ms HAL switch sync.
                scheduleEvaluate();
                scheduleSwitchSync();
            }
        };
        mResolver.registerContentObserver(
                Settings.System.getUriFor(Keys.SYS_VOICE_CALL_NC_ENABLED),
                false,
                ncSwitchObserver,
                UserHandle.USER_ALL);

        ContentObserver powerSaveObserver = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                scheduleEvaluate();
            }
        };
        mResolver.registerContentObserver(
                Settings.System.getUriFor(Keys.SYS_SUPER_POWERSAVE_MODE),
                false,
                powerSaveObserver,
                UserHandle.USER_ALL);
    }

    private void registerAudioListeners() {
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

        mAudioManager.addOnModeChangedListener(
                mWorkerExecutor,
                mode -> {
                    if (VoiceIsolationPolicy.shouldDeactivateImmediately(mode)) {
                        // Stock AudioService.onUpdateAudioMode: immediate turn-off (0 ms).
                        mHandler.removeCallbacks(mEvalTask);
                        evaluateNow();
                    } else {
                        scheduleEvaluate();
                    }
                });

        mAudioManager.addOnCommunicationDeviceChangedListener(
                mWorkerExecutor, device -> scheduleEvaluate());

        mAudioManager.registerAudioRecordingCallback(
                new AudioManager.AudioRecordingCallback() {
                    @Override
                    public void onRecordingConfigChanged(
                            List<AudioRecordingConfiguration> configs) {
                        scheduleEvaluate();
                    }
                },
                mHandler);
    }

    private void registerCallStateListener() {
        TelephonyManager tm = mContext.getSystemService(TelephonyManager.class);
        if (tm == null) {
            Log.w(TAG, "TelephonyManager unavailable; cellular call-state tracking disabled");
            return;
        }
        try {
            mCallState = tm.getCallState();
            tm.registerTelephonyCallback(mWorkerExecutor, new CallStateHandler());
        } catch (RuntimeException e) {
            Log.w(TAG, "registerTelephonyCallback failed: " + e);
        }
    }

    private final class CallStateHandler extends TelephonyCallback
            implements TelephonyCallback.CallStateListener {
        @Override
        public void onCallStateChanged(int state) {
            mCallState = state;
            scheduleEvaluate();
        }
    }

    private void registerBroadcastReceivers() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_USER_SWITCHED);
        filter.addAction(AudioManager.STREAM_DEVICES_CHANGED_ACTION);
        mContext.registerReceiverAsUser(
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        String action = intent.getAction();
                        if (Intent.ACTION_USER_SWITCHED.equals(action)) {
                            cancelActiveNotification();
                            cancelHeadsetNotice();
                            syncSwitchToHalNow();
                            scheduleEvaluate();
                        } else if (AudioManager.STREAM_DEVICES_CHANGED_ACTION.equals(action)) {
                            int stream = intent.getIntExtra(
                                    AudioManager.EXTRA_VOLUME_STREAM_TYPE, -1);
                            if (stream == AudioManager.STREAM_VOICE_CALL) {
                                scheduleEvaluate();
                            }
                        }
                    }
                },
                UserHandle.ALL,
                filter,
                null,
                mHandler);
    }

    private void onAudioServerRestarted() {
        Log.i(TAG, "audioserver restarted; re-applying Clear Voice HAL parameters");
        mTracker.resetHalCacheForRestart();
        syncSwitchToHalNow();
        evaluateNow();
    }

    private void scheduleEvaluate() {
        mHandler.removeCallbacks(mEvalTask);
        mHandler.postDelayed(mEvalTask, VoiceIsolationPolicy.EVAL_DEBOUNCE_MS);
    }

    private void scheduleSwitchSync() {
        mHandler.removeCallbacks(mSwitchSyncTask);
        mHandler.postDelayed(mSwitchSyncTask, VoiceIsolationPolicy.SWITCH_HAL_SYNC_DELAY_MS);
    }

    private void syncSwitchToHalNow() {
        mHandler.removeCallbacks(mSwitchSyncTask);
        boolean enabled = isUserSwitchEnabled();
        String kv = mTracker.nextSwitchParam(enabled);
        if (kv != null) {
            sendParam(kv);
        }
    }

    private void evaluateNow() {
        boolean userEnabled = isUserSwitchEnabled();
        boolean superPowerSave = isSuperPowerSaveEnabled();
        int mode = mAudioManager.getMode();
        int voiceMask = mAudioManager.getDevicesForStream(AudioManager.STREAM_VOICE_CALL);
        int commType = activeCommunicationDeviceType();
        List<String> recordingPkgs = activeRecordingPackages();

        VoiceIsolationPolicy.Evaluation eval = VoiceIsolationPolicy.evaluate(
                userEnabled,
                superPowerSave,
                mode,
                mCallState,
                voiceMask,
                commType,
                recordingPkgs,
                /*enforceWhitelist=*/ true);

        String stateKv = mTracker.nextStateParam(eval.halActive);
        if (stateKv != null) {
            sendParam(stateKv);
        }

        int currentUserId = ActivityManager.getCurrentUser();

        if (mTracker.consumeDbStateChange(eval.uiActive)) {
            writeGlobalNcState(eval.uiActive ? 1 : 0);
            sendNcStateBroadcast(eval.uiActive);
            mHandler.removeCallbacks(mOffRebroadcastTask);
            if (!eval.uiActive) {
                // Stock AudioServiceExtImpl.java:3936-3938 (MSG 171): 3000 ms follow-up broadcast.
                mHandler.postDelayed(
                        mOffRebroadcastTask,
                        VoiceIsolationPolicy.DEACTIVATE_REBROADCAST_DELAY_MS);
            }
        }

        VoiceIsolationPolicy.NotificationAction activeAction =
                mActiveNoticeTracker.update(eval.uiActive, currentUserId);
        if (activeAction.cancelUserId != VoiceIsolationPolicy.USER_NONE) {
            cancelActiveNotificationForUser(activeAction.cancelUserId);
        }
        if (activeAction.showUserId != VoiceIsolationPolicy.USER_NONE) {
            showActiveNotificationForUser(activeAction.showUserId);
        }

        if (eval.unsupportedHeadsetInCall) {
            int postedHeadsetUser = mHeadsetNoticeTracker.postedUserId();
            if (postedHeadsetUser != VoiceIsolationPolicy.USER_NONE
                    && postedHeadsetUser != currentUserId) {
                cancelHeadsetNotice();
            }
            if (mHeadsetNoticeTracker.postedUserId() != currentUserId) {
                maybeShowFirstHeadsetNoticeForUser(currentUserId);
            }
        } else if (mHeadsetNoticeTracker.postedUserId() != VoiceIsolationPolicy.USER_NONE) {
            cancelHeadsetNotice();
        }
    }

    private boolean isUserSwitchEnabled() {
        return Settings.System.getIntForUser(
                mResolver, Keys.SYS_VOICE_CALL_NC_ENABLED, 0, UserHandle.USER_CURRENT) == 1;
    }

    private boolean isSuperPowerSaveEnabled() {
        // Stock AudioServiceExtImpl.java:4002 reads super_powersave_mode_state from user 0.
        return Settings.System.getIntForUser(
                mResolver, Keys.SYS_SUPER_POWERSAVE_MODE, 0, UserHandle.USER_SYSTEM) == 1;
    }

    private int activeCommunicationDeviceType() {
        AudioDeviceInfo dev = mAudioManager.getCommunicationDevice();
        return dev != null ? dev.getType() : VoiceIsolationPolicy.DEVICE_TYPE_UNKNOWN;
    }

    private List<String> activeRecordingPackages() {
        List<AudioRecordingConfiguration> configs = mAudioManager.getActiveRecordingConfigurations();
        List<String> pkgs = new ArrayList<>();
        if (configs == null) {
            return pkgs;
        }
        for (AudioRecordingConfiguration cfg : configs) {
            if (cfg == null || cfg.isClientSilenced()) {
                continue;
            }
            String pkg = cfg.getClientPackageName();
            if (pkg != null && !pkg.isEmpty()) {
                pkgs.add(pkg);
            }
        }
        return pkgs;
    }

    private void sendParam(String kv) {
        try {
            mAudioManager.setParameters(kv);
            Log.i(TAG, "setParameters(" + kv + ")");
        } catch (RuntimeException e) {
            Log.w(TAG, "setParameters(" + kv + ") failed: " + e);
        }
    }

    private void writeGlobalNcState(int state) {
        try {
            Settings.Global.putInt(mResolver, Keys.GLOBAL_VOICE_CALL_NC_STATE, state);
            Log.i(TAG, "op_voice_call_nc_state=" + state);
        } catch (RuntimeException e) {
            Log.w(TAG, "put op_voice_call_nc_state failed: " + e);
        }
    }

    private void sendNcStateBroadcast(boolean active) {
        try {
            Intent intent = new Intent(Keys.ACTION_AUDIO_NCSTATE_UPDATE);
            intent.addFlags(Intent.FLAG_RECEIVER_INCLUDE_BACKGROUND);
            intent.putExtra("nc_state", active ? 1 : 0);
            mContext.sendBroadcastAsUser(intent, UserHandle.CURRENT);
        } catch (RuntimeException e) {
            Log.w(TAG, "sendBroadcast ACTION_AUDIO_NCSTATE_UPDATE failed: " + e);
        }
    }

    private Context contextForUser(int userId) {
        if (userId == UserHandle.USER_SYSTEM) {
            return mContext;
        }
        return mContext.createContextAsUser(UserHandle.of(userId), 0);
    }

    private void showActiveNotificationForUser(int userId) {
        try {
            Context userContext = contextForUser(userId);
            NotificationManager nm = userContext.getSystemService(NotificationManager.class);
            if (nm == null) {
                mActiveNoticeTracker.clear();
                return;
            }
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ACTIVE_ID,
                    userContext.getString(R.string.clear_voice_title),
                    NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);

            Intent openIntent = new Intent(userContext, ClearVoiceSettingsActivity.class);
            openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivityAsUser(
                    userContext, 0, openIntent,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT,
                    null, UserHandle.of(userId));

            Notification n = new Notification.Builder(userContext, CHANNEL_ACTIVE_ID)
                    .setSmallIcon(R.drawable.ic_clear_voice_on)
                    .setContentTitle(userContext.getString(R.string.clear_voice_working))
                    .setContentIntent(pi)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .build();
            nm.notify(NOTIFICATION_ACTIVE_ID, n);
        } catch (RuntimeException e) {
            mActiveNoticeTracker.clear();
            Log.w(TAG, "showActiveNotificationForUser(" + userId + ") failed: " + e);
        }
    }

    private void cancelActiveNotification() {
        int prevUser = mActiveNoticeTracker.clear();
        if (prevUser != VoiceIsolationPolicy.USER_NONE) {
            cancelActiveNotificationForUser(prevUser);
        }
    }

    private void cancelActiveNotificationForUser(int userId) {
        try {
            NotificationManager nm =
                    contextForUser(userId).getSystemService(NotificationManager.class);
            if (nm != null) {
                nm.cancel(NOTIFICATION_ACTIVE_ID);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "cancelActiveNotificationForUser(" + userId + ") failed: " + e);
        }
    }

    private void maybeShowFirstHeadsetNoticeForUser(int userId) {
        UserManager um = mContext.getSystemService(UserManager.class);
        if (um != null && (!um.isUserUnlocked(UserHandle.USER_SYSTEM)
                || !um.isUserUnlocked(userId))) {
            return;
        }
        KeyguardManager km = mContext.getSystemService(KeyguardManager.class);
        if (km != null && km.isKeyguardLocked()) {
            return;
        }
        try {
            // Persist per-user state in user 0's own CE SharedPreferences (UID 1000) so
            // Linux DAC never denies writes to secondary users' 0700 data directories.
            SharedPreferences prefs =
                    mContext.getSharedPreferences(Keys.PREFS_NAME, Context.MODE_PRIVATE);
            String prefKey = VoiceIsolationPolicy.firstHeadsetPrefKey(
                    Keys.PREF_FIRST_HEADSET_SHOW, userId);
            if (!prefs.getBoolean(prefKey, true)) {
                return;
            }

            Context userContext = contextForUser(userId);
            NotificationManager nm = userContext.getSystemService(NotificationManager.class);
            if (nm == null) {
                return;
            }
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_NOTICE_ID,
                    userContext.getString(R.string.clear_voice_title),
                    NotificationManager.IMPORTANCE_DEFAULT);
            nm.createNotificationChannel(ch);

            Notification n = new Notification.Builder(userContext, CHANNEL_NOTICE_ID)
                    .setSmallIcon(R.drawable.ic_clear_voice_off)
                    .setContentTitle(userContext.getString(R.string.clear_voice_title))
                    .setContentText(
                            userContext.getString(R.string.clear_voice_headset_not_supported))
                    .setStyle(new Notification.BigTextStyle()
                            .bigText(userContext.getString(
                                    R.string.clear_voice_headset_not_supported)))
                    .setAutoCancel(true)
                    .build();
            nm.notify(NOTIFICATION_HEADSET_ID, n);
            prefs.edit().putBoolean(prefKey, false).apply();
            mHeadsetNoticeTracker.markPosted(userId);
        } catch (RuntimeException e) {
            Log.w(TAG, "maybeShowFirstHeadsetNoticeForUser(" + userId + ") failed: " + e);
        }
    }

    private void cancelHeadsetNotice() {
        int prevUser = mHeadsetNoticeTracker.clear();
        if (prevUser != VoiceIsolationPolicy.USER_NONE) {
            try {
                NotificationManager nm =
                        contextForUser(prevUser).getSystemService(NotificationManager.class);
                if (nm != null) {
                    nm.cancel(NOTIFICATION_HEADSET_ID);
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "cancelHeadsetNotice(" + prevUser + ") failed: " + e);
            }
        }
    }
}

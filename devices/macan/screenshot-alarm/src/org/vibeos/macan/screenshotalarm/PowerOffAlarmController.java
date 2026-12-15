// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.screenshotalarm;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import org.vibeos.macan.screenshotalarm.core.PowerOffAlarmPolicy;
import org.vibeos.macan.screenshotalarm.core.PowerOffAlarmPolicy.ScheduleDecision;

/**
 * User-0 controller synchronizing Android's next AlarmClock (e.g. AOSP DeskClock or any
 * alarm app using AlarmManager.setAlarmClock) into the Qualcomm PMIC /dev/rtc0 wake alarm
 * through vendor.qti.hardware.alarm.IAlarm/default.
 *
 * Mirrors stock CPH2771 debug properties (sys.power_off_alarm, persist.sys.poweralarm.time)
 * and posts a Direct-Boot-aware notification with a quick "Power off" action when the
 * device boots from an RTC alarm wakeup.
 */
final class PowerOffAlarmController {
    private static final String TAG = "VibeOSPowerOffAlarm";

    private static final String PROP_SYS_POWER_OFF_ALARM = "sys.power_off_alarm";
    private static final String PROP_PERSIST_POWERALARM_TIME = "persist.sys.poweralarm.time";
    private static final String PROP_VIBEOS_ALARM_BOOT = "sys.vibeos.alarm_boot";
    private static final String PROP_SYS_BOOT_REASON = "sys.boot.reason";

    private static final String CHANNEL_ID = "vibeos_power_off_alarm";
    private static final int NOTIFICATION_ID = 7130;

    private static volatile PowerOffAlarmController sInstance;

    private final Context mContext;
    private final AlarmManager mAlarmManager;
    private final PowerOffAlarmHal mHal = new PowerOffAlarmHal();
    private final Handler mWorker;
    private volatile long mLastWakeWallMs;
    private volatile long mLastRtcTargetSec;
    private boolean mAlarmBootNotified;

    static synchronized PowerOffAlarmController get(Context context) {
        if (sInstance == null) {
            sInstance = new PowerOffAlarmController(context.getApplicationContext());
        }
        return sInstance;
    }

    private PowerOffAlarmController(Context context) {
        mContext = context.createDeviceProtectedStorageContext();
        mAlarmManager = mContext.getSystemService(AlarmManager.class);
        HandlerThread thread = new HandlerThread("VibeOSPowerOffAlarm");
        thread.start();
        mWorker = new Handler(thread.getLooper());

        ContentResolver cr = mContext.getContentResolver();
        cr.registerContentObserver(
                Settings.System.getUriFor(PowerOffAlarmPolicy.SETTING_POWER_OFF_ALARM_ENABLED),
                false,
                new ContentObserver(mWorker) {
                    @Override
                    public void onChange(boolean selfChange) {
                        syncAsync("setting_changed", false);
                    }
                },
                UserHandle.USER_ALL);
    }

    void onBoot(String reason) {
        syncAsync(reason, false);
        mWorker.post(this::maybePostAlarmBootNotification);
    }

    void syncAsync(String reason, boolean isShutdown) {
        if (isShutdown) {
            // Execute synchronously on shutdown so /dev/rtc0 is updated before power-off.
            syncLocked(reason, true);
        } else {
            mWorker.post(() -> syncLocked(reason, false));
        }
    }

    long getLastWakeWallMs() {
        return mLastWakeWallMs;
    }

    long getLastRtcTargetSec() {
        return mLastRtcTargetSec;
    }

    boolean isEnabled() {
        return Settings.System.getIntForUser(
                mContext.getContentResolver(),
                PowerOffAlarmPolicy.SETTING_POWER_OFF_ALARM_ENABLED,
                PowerOffAlarmPolicy.DEFAULT_POWER_OFF_ALARM_ENABLED,
                UserHandle.USER_SYSTEM) != 0;
    }

    long readHardwareRtcAlarmSec() {
        return mHal.getAlarm();
    }

    long readHardwareRtcNowSec() {
        return mHal.getRtcTime();
    }

    private synchronized void syncLocked(String reason, boolean isShutdown) {
        boolean enabled = isEnabled();
        AlarmManager.AlarmClockInfo next =
                (mAlarmManager != null) ? mAlarmManager.getNextAlarmClock() : null;
        long triggerWallMs = (next != null) ? next.getTriggerTime() : 0L;
        long nowWallMs = System.currentTimeMillis();

        // Only query hardware RTC when we actually have a candidate alarm to program.
        long rtcNowSec = 0L;
        if (enabled && triggerWallMs > 0L) {
            rtcNowSec = mHal.getRtcTime();
        }

        ScheduleDecision decision = PowerOffAlarmPolicy.computeSchedule(
                enabled, triggerWallMs, nowWallMs, rtcNowSec, isShutdown);

        switch (decision.action) {
            case SET_RTC: {
                int rc = mHal.setAlarm(decision.rtcTargetSec);
                if (rc == 0) {
                    long readback = mHal.getAlarm();
                    mLastWakeWallMs = decision.wakeWallMs;
                    mLastRtcTargetSec = decision.rtcTargetSec;
                    setProps(decision.wakeWallMs / 1000L, decision.wakeWallMs);
                    Log.i(TAG, "Armed RTC wake [" + reason + "]: alarmWallMs=" + triggerWallMs
                            + " wakeWallMs=" + decision.wakeWallMs
                            + " rtcNowSec=" + rtcNowSec
                            + " rtcTargetSec=" + decision.rtcTargetSec
                            + " readback=" + readback);
                } else {
                    Log.w(TAG, "IAlarm.setAlarm(" + decision.rtcTargetSec
                            + ") failed rc=" + rc + " [" + reason + "]");
                }
                break;
            }
            case CANCEL_RTC: {
                int rc = mHal.cancelAlarm();
                mLastWakeWallMs = 0L;
                mLastRtcTargetSec = 0L;
                setProps(0L, 0L);
                Log.i(TAG, "Cleared RTC wake [" + reason + "]: enabled=" + enabled
                        + " triggerWallMs=" + triggerWallMs + " rc=" + rc);
                break;
            }
            case ERROR_INVALID_RTC: {
                Log.w(TAG, "Skipping RTC update [" + reason + "]: invalid rtcNowSec=" + rtcNowSec);
                break;
            }
        }
    }

    private void setProps(long wakeSec, long wakeMs) {
        try {
            SystemProperties.set(PROP_SYS_POWER_OFF_ALARM, Long.toString(wakeSec));
            SystemProperties.set(PROP_PERSIST_POWERALARM_TIME, Long.toString(wakeMs));
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to update power-off alarm properties: " + e);
        }
    }

    private synchronized void maybePostAlarmBootNotification() {
        if (mAlarmBootNotified) {
            return;
        }
        String alarmBoot = SystemProperties.get(PROP_VIBEOS_ALARM_BOOT, "");
        String sysBootReason = SystemProperties.get(PROP_SYS_BOOT_REASON, "");
        if (!PowerOffAlarmPolicy.isAlarmBoot(alarmBoot, "", sysBootReason)) {
            return;
        }
        mAlarmBootNotified = true;
        Log.i(TAG, "Detected RTC alarm boot (alarmBoot=" + alarmBoot
                + ", sysBootReason=" + sysBootReason + ")");

        NotificationManager nm = mContext.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID,
                mContext.getString(R.string.power_off_alarm_title),
                NotificationManager.IMPORTANCE_HIGH);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);

        Intent powerOffIntent = new Intent(mContext, AlarmBootConfirmActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent powerOffPi = PendingIntent.getActivity(
                mContext, 1, powerOffIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification notif = new Notification.Builder(mContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_power_off_alarm)
                .setContentTitle(mContext.getString(R.string.alarm_boot_notif_title))
                .setContentText(mContext.getString(R.string.alarm_boot_notif_text))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(powerOffPi)
                .addAction(new Notification.Action.Builder(
                        null,
                        mContext.getString(R.string.alarm_boot_action_power_off),
                        powerOffPi).build())
                .build();
        nm.notify(NOTIFICATION_ID, notif);
    }
}

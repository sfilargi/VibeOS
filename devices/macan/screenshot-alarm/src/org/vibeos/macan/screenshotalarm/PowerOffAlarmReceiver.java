// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.screenshotalarm;

import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Process;
import android.util.Log;

/**
 * Receives boot, AlarmClock change, wall-clock change, and shutdown broadcasts on user 0
 * (including Direct Boot before first unlock) and keeps /dev/rtc0 synchronized.
 */
public final class PowerOffAlarmReceiver extends BroadcastReceiver {
    private static final String TAG = "VibeOSPowerOffAlarm";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Process.myUserHandle().isSystem()) {
            return;
        }
        String action = intent.getAction();
        if (action == null) {
            return;
        }
        PowerOffAlarmController controller = PowerOffAlarmController.get(context);
        if (Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_BOOT_COMPLETED.equals(action)) {
            controller.onBoot(action);
        } else if (Intent.ACTION_SHUTDOWN.equals(action)) {
            Log.i(TAG, "ACTION_SHUTDOWN: syncing hardware RTC alarm");
            PendingResult pending = goAsync();
            controller.syncForShutdown(action, pending);
        } else if (AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            controller.syncAsync(action, false);
        }
    }
}

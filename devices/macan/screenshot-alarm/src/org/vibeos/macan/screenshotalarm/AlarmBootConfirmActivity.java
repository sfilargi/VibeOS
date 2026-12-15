// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.screenshotalarm;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.PowerManager;
import android.util.Log;

/**
 * Direct-Boot-aware confirmation dialog shown when the user taps "Power off" on the
 * "Powered on for alarm" notification after an RTC alarm wake.
 */
public final class AlarmBootConfirmActivity extends Activity {
    private static final String TAG = "VibeOSPowerOffAlarm";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setShowWhenLocked(true);
        setTurnScreenOn(true);

        new AlertDialog.Builder(this)
                .setTitle(R.string.alarm_boot_power_off_dialog_title)
                .setMessage(R.string.alarm_boot_power_off_dialog_message)
                .setPositiveButton(R.string.alarm_boot_action_power_off, (d, which) -> {
                    PowerManager pm = getSystemService(PowerManager.class);
                    if (pm != null) {
                        Log.i(TAG, "User confirmed power-off after alarm boot");
                        pm.shutdown(false, PowerManager.SHUTDOWN_USER_REQUESTED, false);
                    }
                    finish();
                })
                .setNegativeButton(R.string.alarm_boot_action_keep_on, (d, which) -> finish())
                .setOnCancelListener(d -> finish())
                .show();
    }
}

// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.screenshotalarm;

import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Process;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.format.DateFormat;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

import org.vibeos.macan.screenshotalarm.core.PowerOffAlarmPolicy;

import java.util.Date;

/**
 * Settings > System > "Power-off alarm".
 * Controls whether scheduled alarms arm the hardware PMIC RTC wake alarm (2 minutes early)
 * via vendor.qti.hardware.alarm.IAlarm/default and displays the next armed wake time.
 */
public final class PowerOffAlarmSettingsActivity extends CollapsingToolbarBaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!Process.myUserHandle().isSystem()) {
            finish();
            return;
        }
        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(
                            com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new PowerOffAlarmSettingsFragment())
                    .commit();
        }
    }

    public static final class PowerOffAlarmSettingsFragment extends PreferenceFragmentCompat {
        private SwitchPreferenceCompat mEnabledPref;
        private Preference mStatusPref;
        private BroadcastReceiver mAlarmReceiver;

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            setPreferencesFromResource(R.xml.power_off_alarm_settings, rootKey);
            final ContentResolver cr = requireContext().getContentResolver();

            mEnabledPref = findPreference("pref_power_off_alarm_enabled");
            mStatusPref = findPreference("pref_power_off_alarm_status");

            if (mEnabledPref != null) {
                mEnabledPref.setOnPreferenceChangeListener((pref, newVal) -> {
                    boolean enabled = Boolean.TRUE.equals(newVal);
                    Settings.System.putIntForUser(
                            cr,
                            PowerOffAlarmPolicy.SETTING_POWER_OFF_ALARM_ENABLED,
                            enabled ? 1 : 0,
                            UserHandle.USER_SYSTEM);
                    PowerOffAlarmController.get(requireContext())
                            .syncAsync("settings_toggle", false);
                    refresh();
                    return true;
                });
            }
            refresh();
        }

        @Override
        public void onStart() {
            super.onStart();
            mAlarmReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    refresh();
                }
            };
            requireContext().registerReceiver(
                    mAlarmReceiver,
                    new IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED),
                    Context.RECEIVER_EXPORTED);
            refresh();
        }

        @Override
        public void onStop() {
            super.onStop();
            if (mAlarmReceiver != null) {
                requireContext().unregisterReceiver(mAlarmReceiver);
                mAlarmReceiver = null;
            }
        }

        private void refresh() {
            if (!isAdded()) {
                return;
            }
            Context ctx = requireContext();
            boolean enabled = Settings.System.getIntForUser(
                    ctx.getContentResolver(),
                    PowerOffAlarmPolicy.SETTING_POWER_OFF_ALARM_ENABLED,
                    PowerOffAlarmPolicy.DEFAULT_POWER_OFF_ALARM_ENABLED,
                    UserHandle.USER_SYSTEM) != 0;
            if (mEnabledPref != null) {
                mEnabledPref.setChecked(enabled);
            }
            if (mStatusPref != null) {
                if (!enabled) {
                    mStatusPref.setSummary(R.string.power_off_alarm_status_disabled);
                    return;
                }
                AlarmManager am = ctx.getSystemService(AlarmManager.class);
                AlarmManager.AlarmClockInfo next = (am != null) ? am.getNextAlarmClock() : null;
                if (next == null || next.getTriggerTime() <= 0L) {
                    mStatusPref.setSummary(R.string.power_off_alarm_status_none);
                } else {
                    long wakeWallMs = PowerOffAlarmPolicy.computeAdjustedWakeWallMs(
                            next.getTriggerTime(),
                            System.currentTimeMillis(),
                            PowerOffAlarmPolicy.ALARM_CLOCK_LEAD_TIME_MS);
                    Date wakeDate = new Date(wakeWallMs);
                    String formatted = DateFormat.getMediumDateFormat(ctx).format(wakeDate)
                            + " " + DateFormat.getTimeFormat(ctx).format(wakeDate);
                    mStatusPref.setSummary(
                            ctx.getString(R.string.power_off_alarm_status_armed, formatted));
                }
            }
        }
    }
}

// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;

import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.widget.FooterPreference;
import com.android.settingslib.widget.SliderPreference;

/**
 * "Charging settings" (stock BatteryChargeActivity; spec A.1b, A.4, C.2.4), injected into
 * Settings > Battery: Smart rapid charging (only if the charger power is at least 80 W) and
 * Bypass charging with its threshold (20/40/60/80 %), usable only on an AC or USB charger.
 */
public final class ChargeSettingsActivity extends SettingsPage {
    /** The smart rapid guide's "Turn on": opens this page (stock TransparentActivity e()). */
    static final String ACTION_GUIDE_OPEN = "org.vibeos.macan.charging.action.RAPID_GUIDE_OPEN";

    @Override
    protected Fragment fragment() {
        if (ACTION_GUIDE_OPEN.equals(getIntent().getAction())) {
            getSystemService(android.app.NotificationManager.class).cancel(Notifier.ID_RAPID_GUIDE);
        }
        return new ChargeFragment();
    }

    public static final class ChargeFragment extends Page {
        private SwitchPreferenceCompat mRapid;
        private SwitchPreferenceCompat mBypass;
        private SliderPreference mValue;
        private boolean mPlugged;

        private final BroadcastReceiver mBattery = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                int p = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                boolean plugged = p == BatteryManager.BATTERY_PLUGGED_AC || p == BatteryManager.BATTERY_PLUGGED_USB;
                if (plugged != mPlugged) {
                    mPlugged = plugged;
                    refresh();
                }
            }
        };

        @Override
        public void onCreatePreferences(android.os.Bundle saved, String rootKey) {
            PreferenceScreen s = screen();
            mRapid = toggle(R.string.smart_charge_mode_title, R.string.smart_charge_mode_describe);
            mRapid.setVisible(false);
            mRapid.setOnPreferenceChangeListener((p, v) -> {
                boolean on = (Boolean) v;
                charging().post(() -> charging().rapid.setSwitch(on));
                return true;
            });
            s.addPreference(mRapid);

            PreferenceCategory bypass = new PreferenceCategory(ctx());
            s.addPreference(bypass);
            mBypass = toggle(R.string.bypass_charge_mode_title, R.string.bypass_charge_mode_summary);
            mBypass.setOnPreferenceChangeListener((p, v) -> {
                boolean on = (Boolean) v;
                Keys.put(ctx(), Keys.BYPASS_STATE, on ? 1 : 0);
                return true;
            });
            bypass.addPreference(mBypass);
            mValue = new SliderPreference(ctx());
            mValue.setTitle(R.string.bypass_charge_seekbar_info);
            mValue.setPersistent(false);
            mValue.setMax(80);
            mValue.setMin(20);
            mValue.setSliderIncrement(20);
            mValue.setTickVisible(true);
            mValue.setOnPreferenceChangeListener((p, v) -> {
                int value = (Integer) v;
                mValue.setSummary(getString(R.string.percent, value));
                Keys.put(ctx(), Keys.BYPASS_VALUE, value);
                return true;
            });
            bypass.addPreference(mValue);
            FooterPreference footer = new FooterPreference(ctx());
            footer.setSummary(R.string.bypass_charge_mode_footer);
            s.addPreference(footer);
        }

        @Override
        public void onResume() {
            Intent sticky = ctx().registerReceiver(mBattery, new IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                    Context.RECEIVER_EXPORTED);
            if (sticky != null) {
                int p = sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                mPlugged = p == BatteryManager.BATTERY_PLUGGED_AC || p == BatteryManager.BATTERY_PLUGGED_USB;
            }
            super.onResume();
        }

        @Override
        public void onPause() {
            ctx().unregisterReceiver(mBattery);
            super.onPause();
        }

        @Override
        String[] watched() {
            return new String[] {Keys.RAPID_SWITCH, Keys.BYPASS_STATE, Keys.BYPASS_VALUE};
        }

        @Override
        void refresh() {
            mRapid.setChecked(SmartRapid.switchOn(ctx()));
            load(() -> charging().rapid.visible(), v -> mRapid.setVisible(v));
            mBypass.setChecked(Bypass.on(ctx()));
            mBypass.setEnabled(mPlugged);
            int v = Bypass.value(ctx());
            v = Math.max(20, Math.min(80, Math.round(v / 20f) * 20));
            mValue.setValue(v);
            mValue.setSummary(getString(R.string.percent, v));
        }
    }
}

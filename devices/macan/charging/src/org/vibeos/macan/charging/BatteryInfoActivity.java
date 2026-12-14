// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import androidx.fragment.app.Fragment;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import java.text.NumberFormat;

/**
 * "Battery information" (stock BatteryHealthSecretCodeActivity; spec A.7): the eco-design
 * page opened by *#*#588#*#*, only when getChgConfig(8) is "1". Not exported.
 */
public final class BatteryInfoActivity extends SettingsPage {
    @Override
    protected Fragment fragment() {
        setTitle(R.string.battery_health_secret_code_title);
        return new InfoFragment();
    }

    public static final class InfoFragment extends Page {
        private Preference mCapacity;
        private Preference mManufactured;
        private Preference mFirstUse;
        private Preference mCycles;

        @Override
        public void onCreatePreferences(android.os.Bundle saved, String rootKey) {
            PreferenceScreen s = screen();
            mCapacity = text(R.string.battery_health_secret_code_info_maximum_battery_capacity);
            mManufactured = text(R.string.battery_health_secret_code_info_battery_manufacture_date);
            mFirstUse = text(R.string.battery_health_secret_code_info_battery_first_use_date);
            mCycles = text(R.string.battery_health_secret_code_info_battery_cycle_times);
            s.addPreference(mCapacity);
            s.addPreference(mManufactured);
            s.addPreference(mFirstUse);
            s.addPreference(mCycles);
        }

        @Override
        String[] watched() {
            return new String[0];
        }

        private static final class Info {
            int soh;
            String manu;
            String first;
            String cycles;
        }

        @Override
        void refresh() {
            load(() -> {
                ChargerHal hal = charging().hal;
                Info i = new Info();
                i.soh = hal.getUIsohValue();
                i.manu = hal.getChgConfig(ChgConfig.GET_BATT_MANU_DATE);
                i.first = hal.getChgConfig(ChgConfig.GET_BATT_FIRST_USAGE_DATE);
                i.cycles = hal.getChgConfig(ChgConfig.GET_BATT_UI_CC);
                return i;
            }, this::show);
        }

        private void show(Info i) {
            String fail = getString(R.string.battery_health_secret_code_info_obtain_fail);
            mCapacity.setSummary(i.soh > 0 ? NumberFormat.getPercentInstance().format(i.soh / 100.0) : fail);
            String manu = HealthDisplay.info(i.soh, i.manu);
            mManufactured.setSummary(manu == null ? fail : manu);
            String first = HealthDisplay.firstUse(i.soh, i.first);
            mFirstUse.setSummary(first == null ? fail : first.isEmpty()
                    ? getString(R.string.battery_health_secret_code_info_battery_first_use_date_no_data) : first);
            String cycles = HealthDisplay.info(i.soh, i.cycles);
            mCycles.setSummary(cycles == null ? fail : cycles);
        }
    }
}

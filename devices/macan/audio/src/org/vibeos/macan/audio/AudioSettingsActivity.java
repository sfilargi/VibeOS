// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio;

import android.content.ContentResolver;
import android.os.Bundle;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.provider.Settings;

import androidx.preference.ListPreference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

/**
 * Settings > Sound & vibration > "Audio features" page exposing the stock OxygenOS
 * audio-policy toggles ported on OnePlus 15R (macan), writing the exact stock Settings keys.
 */
public final class AudioSettingsActivity extends CollapsingToolbarBaseActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(
                            com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new AudioSettingsFragment())
                    .commit();
        }
    }

    public static final class AudioSettingsFragment extends PreferenceFragmentCompat {
        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            setPreferencesFromResource(R.xml.audio_preferences, rootKey);
            final ContentResolver cr = requireContext().getContentResolver();

            ListPreference defaultVol = findPreference("default_volume_type");
            if (defaultVol != null) {
                int cur = Settings.Secure.getIntForUser(
                        cr, Keys.SECURE_DEFAULT_VOLUME_TYPE, 0, UserHandle.USER_CURRENT);
                defaultVol.setValue(cur != 0 ? "1" : "0");
                defaultVol.setOnPreferenceChangeListener((pref, newVal) -> {
                    int v = "1".equals(newVal) ? 1 : 0;
                    Settings.Secure.putIntForUser(
                            cr, Keys.SECURE_DEFAULT_VOLUME_TYPE, v, UserHandle.USER_CURRENT);
                    return true;
                });
            }

            bindSystemSwitch(cr, "multi_sounds_play", Keys.SYS_MULTI_SOUNDS_PLAY, 0);
            if (SystemProperties.getBoolean("ro.vibeos.audio.call_voice_controller", false)) {
                SwitchPreferenceCompat sw = findPreference("voice_isolation");
                if (sw != null) {
                    sw.setVisible(false);
                }
            } else {
                bindSystemSwitch(cr, "voice_isolation", Keys.SYS_VOICE_CALL_NC_ENABLED, 0);
            }
            bindGlobalSwitch(cr, "ring_bt_only", Keys.GLOBAL_RING_NOT_DUPLICATE_OUTPUT, 0);
            bindSystemSwitch(cr, "mute_on_call", Keys.SYS_MUTE_ON_CALL, 1);
            bindSecureSwitch(cr, "thermal_safety_mode", Keys.SECURE_THERMAL_SAFETY_MODE, 0);
        }

        private void bindSystemSwitch(
                ContentResolver cr, String prefKey, String settingKey, int defVal) {
            SwitchPreferenceCompat sw = findPreference(prefKey);
            if (sw == null) return;
            sw.setChecked(
                    Settings.System.getIntForUser(cr, settingKey, defVal, UserHandle.USER_CURRENT)
                            != 0);
            sw.setOnPreferenceChangeListener((p, newVal) -> {
                boolean on = Boolean.TRUE.equals(newVal);
                Settings.System.putIntForUser(
                        cr, settingKey, on ? 1 : 0, UserHandle.USER_CURRENT);
                return true;
            });
        }

        private void bindGlobalSwitch(
                ContentResolver cr, String prefKey, String settingKey, int defVal) {
            SwitchPreferenceCompat sw = findPreference(prefKey);
            if (sw == null) return;
            sw.setChecked(Settings.Global.getInt(cr, settingKey, defVal) != 0);
            sw.setOnPreferenceChangeListener((p, newVal) -> {
                boolean on = Boolean.TRUE.equals(newVal);
                Settings.Global.putInt(cr, settingKey, on ? 1 : 0);
                return true;
            });
        }

        private void bindSecureSwitch(
                ContentResolver cr, String prefKey, String settingKey, int defVal) {
            SwitchPreferenceCompat sw = findPreference(prefKey);
            if (sw == null) return;
            sw.setChecked(
                    Settings.Secure.getIntForUser(cr, settingKey, defVal, UserHandle.USER_CURRENT)
                            != 0);
            sw.setOnPreferenceChangeListener((p, newVal) -> {
                boolean on = Boolean.TRUE.equals(newVal);
                Settings.Secure.putIntForUser(
                        cr, settingKey, on ? 1 : 0, UserHandle.USER_CURRENT);
                return true;
            });
        }
    }
}

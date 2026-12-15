// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.callvoice;

import android.content.ContentResolver;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.provider.Settings;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

/**
 * Settings > Sound & vibration > "Clear Voice" and Settings > Privacy > "Clear Voice"
 * (matching stock PhoneManager VoiceCallNCDetailActivity).
 *
 * Writes stock Settings.System.op_voice_call_nc_enabled (0/1, default 0) and records
 * Settings.System.has_show_voice_call_nc_detail = 1 so subsequent Quick Settings tile
 * clicks toggle directly.
 */
public final class ClearVoiceSettingsActivity extends CollapsingToolbarBaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Mark detail page seen (stock VoiceCallNCDetailActivity.java:78).
        Settings.System.putIntForUser(
                getContentResolver(),
                Keys.SYS_HAS_SHOW_VOICE_CALL_NC_DETAIL,
                1,
                UserHandle.USER_CURRENT);
        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(
                            com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new ClearVoiceFragment())
                    .commit();
        }
    }

    public static final class ClearVoiceFragment extends PreferenceFragmentCompat {
        private SwitchPreferenceCompat mMasterSwitch;
        private Preference mStatusPref;
        private ContentObserver mObserver;

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            setPreferencesFromResource(R.xml.clear_voice_preferences, rootKey);
            final ContentResolver cr = requireContext().getContentResolver();

            mMasterSwitch = findPreference("clear_voice_switch");
            mStatusPref = findPreference("clear_voice_status");

            if (mMasterSwitch != null) {
                mMasterSwitch.setOnPreferenceChangeListener((pref, newVal) -> {
                    boolean on = Boolean.TRUE.equals(newVal);
                    Settings.System.putIntForUser(
                            cr,
                            Keys.SYS_VOICE_CALL_NC_ENABLED,
                            on ? 1 : 0,
                            UserHandle.USER_CURRENT);
                    return true;
                });
            }

            mObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    refreshState();
                }
            };
        }

        @Override
        public void onStart() {
            super.onStart();
            ContentResolver cr = requireContext().getContentResolver();
            cr.registerContentObserver(
                    Settings.System.getUriFor(Keys.SYS_VOICE_CALL_NC_ENABLED),
                    false,
                    mObserver,
                    UserHandle.USER_ALL);
            cr.registerContentObserver(
                    Settings.Global.getUriFor(Keys.GLOBAL_VOICE_CALL_NC_STATE),
                    false,
                    mObserver);
            refreshState();
        }

        @Override
        public void onStop() {
            super.onStop();
            requireContext().getContentResolver().unregisterContentObserver(mObserver);
        }

        private void refreshState() {
            if (!isAdded()) {
                return;
            }
            ContentResolver cr = requireContext().getContentResolver();
            boolean enabled = Settings.System.getIntForUser(
                    cr, Keys.SYS_VOICE_CALL_NC_ENABLED, 0, UserHandle.USER_CURRENT) == 1;
            boolean working = Settings.Global.getInt(
                    cr, Keys.GLOBAL_VOICE_CALL_NC_STATE, 0) == 1;

            if (mMasterSwitch != null && mMasterSwitch.isChecked() != enabled) {
                mMasterSwitch.setChecked(enabled);
            }
            if (mStatusPref != null) {
                if (enabled && working) {
                    mStatusPref.setSummary(R.string.clear_voice_working);
                } else if (enabled) {
                    mStatusPref.setSummary(R.string.clear_voice_on);
                } else {
                    mStatusPref.setSummary(R.string.clear_voice_off);
                }
            }
        }
    }
}

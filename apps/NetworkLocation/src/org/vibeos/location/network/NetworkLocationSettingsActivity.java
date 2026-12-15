// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network;

import android.content.Context;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.FooterPreference;

/**
 * Settings page opened from Settings > Location > Location services > "Wi-Fi & mobile network
 * location". Controls {@link SettingsKeys#KEY_ENABLED} (off by default) and documents BeaconDB
 * lookup privacy.
 */
public final class NetworkLocationSettingsActivity extends CollapsingToolbarBaseActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getSupportFragmentManager().findFragmentById(
                com.android.settingslib.collapsingtoolbar.R.id.content_frame) == null) {
            getSupportFragmentManager().beginTransaction()
                    .add(com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new NetworkLocationFragment())
                    .commit();
        }
    }

    public static final class NetworkLocationFragment extends PreferenceFragmentCompat {
        private SwitchPreferenceCompat mToggle;
        private final ContentObserver mObserver =
                new ContentObserver(new Handler(Looper.getMainLooper())) {
                    @Override
                    public void onChange(boolean selfChange) {
                        if (isResumed()) {
                            refresh();
                        }
                    }
                };

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            Context ctx = getPreferenceManager().getContext();
            PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(ctx);
            setPreferenceScreen(screen);

            mToggle = new SwitchPreferenceCompat(ctx);
            mToggle.setTitle(R.string.network_location_switch_title);
            mToggle.setSummary(R.string.network_location_switch_summary);
            mToggle.setPersistent(false);
            mToggle.setOnPreferenceChangeListener((pref, newValue) -> {
                SettingsKeys.setEnabled(ctx, (Boolean) newValue);
                return true;
            });
            screen.addPreference(mToggle);

            FooterPreference footer = new FooterPreference(ctx);
            footer.setTitle(R.string.network_location_privacy_footer);
            screen.addPreference(footer);
        }

        @Override
        public void onResume() {
            super.onResume();
            Context ctx = getPreferenceManager().getContext();
            ctx.getContentResolver().registerContentObserver(
                    SettingsKeys.enabledUri(), false, mObserver);
            refresh();
        }

        @Override
        public void onPause() {
            Context ctx = getPreferenceManager().getContext();
            ctx.getContentResolver().unregisterContentObserver(mObserver);
            super.onPause();
        }

        private void refresh() {
            if (mToggle != null) {
                mToggle.setChecked(SettingsKeys.isEnabled(getPreferenceManager().getContext()));
            }
        }
    }
}

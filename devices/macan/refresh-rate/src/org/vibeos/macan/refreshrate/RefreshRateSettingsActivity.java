/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.macan.refreshrate;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.FooterPreference;
import com.android.settingslib.widget.SelectorWithWidgetPreference;

/**
 * Stock OxygenOS "Screen refresh rate" page injected into Settings > Display.
 *
 * <p>Exposes stock's three options on {@code Settings.Secure.oplus_customize_screen_refresh_rate}
 * (default {@code 0} = Auto select):
 * <ul>
 *   <li>{@code 0}: Auto select (per-app 90/120/144/165/60 Hz from stock config)</li>
 *   <li>{@code 2}: Standard (max 60 Hz)</li>
 *   <li>{@code 3}: High (up to 120 Hz UI, 144/165 Hz supported games, reveals per-app overrides)</li>
 * </ul>
 */
public final class RefreshRateSettingsActivity extends CollapsingToolbarBaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getSupportFragmentManager().findFragmentById(
                com.android.settingslib.collapsingtoolbar.R.id.content_frame) == null) {
            getSupportFragmentManager().beginTransaction()
                    .add(com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new RefreshRateFragment())
                    .commit();
        }
    }

    public static final class RefreshRateFragment extends PreferenceFragmentCompat
            implements SelectorWithWidgetPreference.OnClickListener {

        private final Handler mMain = new Handler(Looper.getMainLooper());
        private SelectorWithWidgetPreference mAutoPref;
        private SelectorWithWidgetPreference mStandardPref;
        private SelectorWithWidgetPreference mHighPref;
        private Preference mAppSpecificPref;
        private FooterPreference mFooterPref;

        private final ContentObserver mObserver = new ContentObserver(mMain) {
            @Override
            public void onChange(boolean selfChange) {
                if (isResumed()) {
                    refreshState();
                }
            }
        };

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            Context c = getPreferenceManager().getContext();
            PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(c);
            setPreferenceScreen(screen);

            mAutoPref = makeRadio(c, "mode_auto",
                    R.string.screen_refresh_rate_auto_switch,
                    R.string.screen_refresh_rate_auto_summary);
            mStandardPref = makeRadio(c, "mode_standard",
                    R.string.standard_refresh_rate_title,
                    R.string.standard_refresh_rate_summary);
            mHighPref = makeRadio(c, "mode_high",
                    R.string.high_refresh_rate_title,
                    R.string.high_refresh_rate_summary);

            screen.addPreference(mAutoPref);
            screen.addPreference(mStandardPref);
            screen.addPreference(mHighPref);

            mAppSpecificPref = new Preference(c);
            mAppSpecificPref.setKey("screen_refresh_high");
            mAppSpecificPref.setTitle(R.string.high_refresh_rate_supported_apps_title);
            mAppSpecificPref.setOnPreferenceClickListener(pref -> {
                startActivity(new Intent(c, AppRefreshRateActivity.class));
                return true;
            });
            screen.addPreference(mAppSpecificPref);

            mFooterPref = new FooterPreference(c);
            mFooterPref.setSelectable(false);
            mFooterPref.setTitle(R.string.refresh_rate_adfr_detail);
            screen.addPreference(mFooterPref);
        }

        private SelectorWithWidgetPreference makeRadio(
                Context c, String key, int titleRes, int summaryRes) {
            SelectorWithWidgetPreference p = new SelectorWithWidgetPreference(c);
            p.setKey(key);
            p.setTitle(titleRes);
            p.setSummary(summaryRes);
            p.setOnClickListener(this);
            return p;
        }

        @Override
        public void onResume() {
            super.onResume();
            ContentResolver cr = requireContext().getContentResolver();
            cr.registerContentObserver(
                    Settings.Secure.getUriFor(RefreshRatePolicyHelper.SETTING_SCREEN_REFRESH_RATE),
                    false, mObserver);
            cr.registerContentObserver(
                    Settings.Secure.getUriFor(RefreshRatePolicyHelper.SETTING_SYS_FORCE_60HZ),
                    false, mObserver);
            cr.registerContentObserver(
                    Settings.Global.getUriFor(Settings.Global.LOW_POWER_MODE),
                    false, mObserver);
            refreshState();
        }

        @Override
        public void onPause() {
            super.onPause();
            requireContext().getContentResolver().unregisterContentObserver(mObserver);
        }

        @Override
        public void onRadioButtonClicked(SelectorWithWidgetPreference pref) {
            int newMode = RefreshRatePolicyHelper.MODE_AUTO;
            if (pref == mStandardPref) {
                newMode = RefreshRatePolicyHelper.MODE_STANDARD;
            } else if (pref == mHighPref) {
                newMode = RefreshRatePolicyHelper.MODE_HIGH;
            }
            ContentResolver cr = requireContext().getContentResolver();
            Settings.Secure.putInt(
                    cr, RefreshRatePolicyHelper.SETTING_SCREEN_REFRESH_RATE, newMode);
            RefreshRateSummaryProvider.notifySummaryChanged(requireContext());
            refreshState();
        }

        private void refreshState() {
            ContentResolver cr = requireContext().getContentResolver();
            int mode = RefreshRatePolicyHelper.sanitizeMode(Settings.Secure.getInt(
                    cr, RefreshRatePolicyHelper.SETTING_SCREEN_REFRESH_RATE,
                    RefreshRatePolicyHelper.MODE_AUTO));
            boolean forced60 = Settings.Secure.getInt(
                    cr, RefreshRatePolicyHelper.SETTING_SYS_FORCE_60HZ, 0) != 0
                    || Settings.Global.getInt(cr, Settings.Global.LOW_POWER_MODE, 0) != 0;

            mAutoPref.setChecked(!forced60 && mode == RefreshRatePolicyHelper.MODE_AUTO);
            mStandardPref.setChecked(forced60 || mode == RefreshRatePolicyHelper.MODE_STANDARD);
            mHighPref.setChecked(!forced60 && mode == RefreshRatePolicyHelper.MODE_HIGH);

            mAutoPref.setEnabled(!forced60);
            mStandardPref.setEnabled(!forced60);
            mHighPref.setEnabled(!forced60);

            boolean showAppSpecific = !forced60 && mode == RefreshRatePolicyHelper.MODE_HIGH;
            mAppSpecificPref.setVisible(showAppSpecific);
            mAppSpecificPref.setEnabled(showAppSpecific);

            mFooterPref.setTitle(forced60
                    ? R.string.refresh_rate_forced_60_notice
                    : (mode == RefreshRatePolicyHelper.MODE_HIGH
                            ? R.string.high_refresh_rate_page_tip
                            : R.string.refresh_rate_adfr_detail));
        }
    }
}

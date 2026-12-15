/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.macan.refreshrate;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.FooterPreference;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Stock OxygenOS "App-specific refresh rate" sub-page (accessible when High mode is selected).
 *
 * <p>Lists launchable apps partitioned into "Supported apps" (customizable to Default / 60 /
 * 90 / 120 Hz) and "Apps that don't support system settings" ("Follow in-app settings",
 * matching stock {@code ScreenRefreshHighAppNewFragment}), plus a "Reset to default" menu action.
 */
public final class AppRefreshRateActivity extends CollapsingToolbarBaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getSupportFragmentManager().findFragmentById(
                com.android.settingslib.collapsingtoolbar.R.id.content_frame) == null) {
            getSupportFragmentManager().beginTransaction()
                    .add(com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new AppRefreshRateFragment())
                    .commit();
        }
    }

    public static final class AppRefreshRateFragment extends PreferenceFragmentCompat {
        private static final int MENU_RESET_ID = 1;
        private static final ExecutorService IO = Executors.newSingleThreadExecutor();
        private final Handler mMain = new Handler(Looper.getMainLooper());

        private PreferenceCategory mSupportedCat;
        private PreferenceCategory mUnsupportedCat;
        private RefreshRatePolicyHelper.AppConfigCatalog mCatalog =
                RefreshRatePolicyHelper.AppConfigCatalog.empty();

        private static final class AppEntry {
            final String pkg;
            final String label;
            final Drawable icon;
            final boolean unsupported;

            AppEntry(String pkg, String label, Drawable icon, boolean unsupported) {
                this.pkg = pkg;
                this.label = label;
                this.icon = icon;
                this.unsupported = unsupported;
            }
        }

        @Override
        public void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            setHasOptionsMenu(true);
        }

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            Context c = getPreferenceManager().getContext();
            PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(c);
            setPreferenceScreen(screen);

            FooterPreference tip = new FooterPreference(c);
            tip.setSelectable(false);
            tip.setTitle(R.string.high_refresh_rate_page_tip);
            screen.addPreference(tip);

            mSupportedCat = new PreferenceCategory(c);
            mSupportedCat.setTitle(R.string.high_refresh_rate_supported_apps_title);
            screen.addPreference(mSupportedCat);

            mUnsupportedCat = new PreferenceCategory(c);
            mUnsupportedCat.setTitle(R.string.refresh_rate_unsupported_category);
            screen.addPreference(mUnsupportedCat);
        }

        @Override
        public void onResume() {
            super.onResume();
            loadAppsAsync();
        }

        @Override
        public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
            menu.add(Menu.NONE, MENU_RESET_ID, Menu.NONE, R.string.refresh_rate_reset_default)
                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
            super.onCreateOptionsMenu(menu, inflater);
        }

        @Override
        public boolean onOptionsItemSelected(MenuItem item) {
            if (item.getItemId() == MENU_RESET_ID) {
                ContentResolver cr = requireContext().getContentResolver();
                Settings.Secure.putString(
                        cr, RefreshRatePolicyHelper.SETTING_APP_OVERRIDE_MAP, "");
                loadAppsAsync();
                return true;
            }
            return super.onOptionsItemSelected(item);
        }

        private void loadAppsAsync() {
            Context appCtx = requireContext().getApplicationContext();
            IO.execute(() -> {
                RefreshRatePolicyHelper.AppConfigCatalog catalog =
                        RefreshRatePolicyHelper.loadCatalogFromFile(
                                RefreshRatePolicyHelper.CONFIG_XML_PATH);
                PackageManager pm = appCtx.getPackageManager();
                Intent mainIntent = new Intent(Intent.ACTION_MAIN);
                mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> resolved = pm.queryIntentActivities(mainIntent, 0);

                Set<String> seen = new HashSet<>();
                List<AppEntry> entries = new ArrayList<>();
                for (ResolveInfo ri : resolved) {
                    if (ri.activityInfo == null || ri.activityInfo.packageName == null) {
                        continue;
                    }
                    String pkg = ri.activityInfo.packageName;
                    if (!seen.add(pkg)) {
                        continue;
                    }
                    CharSequence labelCs = ri.loadLabel(pm);
                    String label = labelCs != null ? labelCs.toString() : pkg;
                    Drawable icon = ri.loadIcon(pm);
                    boolean unsupported = catalog.isUnsupportedForOverride(pkg);
                    entries.add(new AppEntry(pkg, label, icon, unsupported));
                }
                Collator collator = Collator.getInstance();
                entries.sort((a, b) -> collator.compare(a.label, b.label));

                String rawOverrides = Settings.Secure.getString(
                        appCtx.getContentResolver(),
                        RefreshRatePolicyHelper.SETTING_APP_OVERRIDE_MAP);
                Map<String, Integer> overrides =
                        RefreshRatePolicyHelper.parseOverrideMap(rawOverrides);

                mMain.post(() -> {
                    if (!isAdded()) {
                        return;
                    }
                    mCatalog = catalog;
                    populateCategories(entries, overrides);
                });
            });
        }

        private void populateCategories(List<AppEntry> entries, Map<String, Integer> overrides) {
            Context c = getPreferenceManager().getContext();
            mSupportedCat.removeAll();
            mUnsupportedCat.removeAll();

            for (AppEntry entry : entries) {
                if (entry.unsupported) {
                    Preference p = new Preference(c);
                    p.setKey("unsup_" + entry.pkg);
                    p.setTitle(entry.label);
                    p.setIcon(entry.icon);
                    p.setSummary(R.string.refresh_rate_follow_app_setting_hint);
                    p.setSelectable(false);
                    mUnsupportedCat.addPreference(p);
                    continue;
                }

                int defaultHz = mCatalog.getDefaultHighHz(entry.pkg);
                int overrideId = overrides.getOrDefault(
                        entry.pkg, RefreshRatePolicyHelper.RATE_ID_UNSPECIFIED);

                ListPreference lp = new ListPreference(c);
                lp.setKey("app_" + entry.pkg);
                lp.setTitle(entry.label);
                lp.setDialogTitle(entry.label);
                lp.setIcon(entry.icon);
                lp.setPersistent(false);

                CharSequence[] labels = new CharSequence[]{
                        c.getString(R.string.refresh_rate_default_hz, defaultHz),
                        c.getString(R.string.refresh_rate_hz_format, 60),
                        c.getString(R.string.refresh_rate_hz_format, 90),
                        c.getString(R.string.refresh_rate_hz_format, 120),
                };
                CharSequence[] values = new CharSequence[]{
                        String.valueOf(RefreshRatePolicyHelper.RATE_ID_UNSPECIFIED),
                        String.valueOf(RefreshRatePolicyHelper.RATE_ID_60),
                        String.valueOf(RefreshRatePolicyHelper.RATE_ID_90),
                        String.valueOf(RefreshRatePolicyHelper.RATE_ID_120),
                };
                lp.setEntries(labels);
                lp.setEntryValues(values);
                lp.setValue(String.valueOf(overrideId));
                lp.setSummary(formatSummary(c, defaultHz, overrideId));

                lp.setOnPreferenceChangeListener((pref, newVal) -> {
                    int chosenId = Integer.parseInt((String) newVal);
                    ContentResolver cr = requireContext().getContentResolver();
                    String cur = Settings.Secure.getString(
                            cr, RefreshRatePolicyHelper.SETTING_APP_OVERRIDE_MAP);
                    String updated = RefreshRatePolicyHelper.updateOverride(
                            cur, entry.pkg, chosenId);
                    Settings.Secure.putString(
                            cr, RefreshRatePolicyHelper.SETTING_APP_OVERRIDE_MAP, updated);
                    Settings.Secure.putInt(
                            cr, RefreshRatePolicyHelper.SETTING_OVERRIDE_ENABLE, 1);
                    lp.setSummary(formatSummary(c, defaultHz, chosenId));
                    return true;
                });

                mSupportedCat.addPreference(lp);
            }

            mUnsupportedCat.setVisible(mUnsupportedCat.getPreferenceCount() > 0);
        }

        private static String formatSummary(Context c, int defaultHz, int overrideId) {
            int hz = RefreshRatePolicyHelper.rateIdToHz(overrideId);
            if (hz > 0) {
                return c.getString(R.string.refresh_rate_hz_format, hz);
            }
            return c.getString(R.string.refresh_rate_default_hz, defaultHz);
        }
    }
}

/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.macan.refreshrate;

import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Stock OxygenOS "Supported apps" per-app refresh-rate sub-page (accessible when High mode is
 * selected), reproducing {@code ScreenRefreshHighAppNewFragment}, {@code ScreenRefreshAppPreference},
 * {@code ScreenRefreshRateAppPreLoad}, and {@code ScreenRefreshUtils} for macan.
 *
 * <p>Lists launchable apps excluding {@code com.oplus.camera}, games, {@code <notSupportOverride>},
 * and {@code <enableAwlaysOriginal>} CTS packages (unsupported apps are hidden per stock
 * {@code ScreenRefreshUtils.SHOW_NOT_SUPPORTED_REFRESH_APPS = false}). Each app has a binary switch
 * toggling between stock's {@code getAppSwitchTargets} pair ({@code 120 Hz / 60 Hz} for 60 Hz apps,
 * {@code 120 Hz / 90 Hz} for 90 Hz, 120 Hz, and unlisted apps), plus a "Restore to defaults" menu
 * action with stock's confirmation dialog.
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
        private static final String TAG = "VibeOSRefreshRate";
        private static final int MENU_RESET_ID = 1;
        private static final ExecutorService IO = Executors.newSingleThreadExecutor();
        private final Handler mMain = new Handler(Looper.getMainLooper());

        private RefreshRatePolicyHelper.AppConfigCatalog mCatalog;
        private int mLoadGeneration;
        private AlertDialog mResetDialog;

        private static final class AppEntry {
            final String pkg;
            final String label;
            final Drawable icon;

            AppEntry(String pkg, String label, Drawable icon) {
                this.pkg = pkg;
                this.label = label;
                this.icon = icon;
            }
        }

        @Override
        public void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            setHasOptionsMenu(true);
            ContentResolver cr = requireContext().getContentResolver();
            if (Settings.Secure.getInt(cr, RefreshRatePolicyHelper.SETTING_OVERRIDE_ENABLE, 0)
                    == 0) {
                Settings.Secure.putInt(cr, RefreshRatePolicyHelper.SETTING_OVERRIDE_ENABLE, 1);
            }
        }

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            Context c = getPreferenceManager().getContext();
            PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(c);
            setPreferenceScreen(screen);
        }

        @Override
        public void onResume() {
            super.onResume();
            loadAppsAsync();
        }

        @Override
        public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
            menu.add(Menu.NONE, MENU_RESET_ID, Menu.NONE, R.string.custom_app_refresh_rate_reset)
                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
            super.onCreateOptionsMenu(menu, inflater);
        }

        @Override
        public boolean onOptionsItemSelected(MenuItem item) {
            if (item.getItemId() == MENU_RESET_ID) {
                showResetDialog();
                return true;
            }
            return super.onOptionsItemSelected(item);
        }

        @Override
        public void onDestroyView() {
            mLoadGeneration++;
            if (mResetDialog != null) {
                mResetDialog.dismiss();
                mResetDialog = null;
            }
            super.onDestroyView();
        }

        private void showResetDialog() {
            Context ctx = getContext();
            if (ctx == null) {
                return;
            }
            if (mResetDialog != null) {
                mResetDialog.dismiss();
            }
            mResetDialog = new AlertDialog.Builder(ctx)
                    .setTitle(R.string.custom_app_refresh_rate_reset_dialog_title)
                    .setPositiveButton(R.string.confirm, (dialog, which) -> {
                        Context cbCtx = getContext();
                        if (cbCtx == null) {
                            return;
                        }
                        ContentResolver cr = cbCtx.getContentResolver();
                        Settings.Secure.putString(
                                cr, RefreshRatePolicyHelper.SETTING_APP_OVERRIDE_MAP, "");
                        loadAppsAsync();
                    })
                    .setNegativeButton(R.string.edit_list_cancel, null)
                    .create();
            mResetDialog.show();
        }

        private void loadAppsAsync() {
            Context ctx = getContext();
            if (ctx == null) {
                return;
            }
            final Context appCtx = ctx.getApplicationContext();
            final int gen = ++mLoadGeneration;
            IO.execute(() -> {
                final RefreshRatePolicyHelper.AppConfigCatalog catalog;
                try {
                    catalog = RefreshRatePolicyHelper.loadCatalogFromFile(
                            RefreshRatePolicyHelper.CONFIG_XML_PATH);
                } catch (Exception e) {
                    Log.e(TAG, "Failed to load refresh rate catalog from "
                            + RefreshRatePolicyHelper.CONFIG_XML_PATH, e);
                    mMain.post(() -> {
                        if (!isAdded() || gen != mLoadGeneration) {
                            return;
                        }
                        mCatalog = null;
                        showCatalogError(e);
                    });
                    return;
                }

                PackageManager pm = appCtx.getPackageManager();
                Intent mainIntent = new Intent(Intent.ACTION_MAIN);
                mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> resolved = pm.queryIntentActivities(mainIntent, 0);

                Set<String> seen = new HashSet<>();
                Set<String> gamePackages = new HashSet<>();
                List<AppEntry> entries = new ArrayList<>();
                for (ResolveInfo ri : resolved) {
                    if (ri.activityInfo == null || ri.activityInfo.packageName == null) {
                        continue;
                    }
                    String pkg = ri.activityInfo.packageName;
                    if (!seen.add(pkg)) {
                        continue;
                    }
                    ApplicationInfo ai = ri.activityInfo.applicationInfo;
                    boolean isGame = ai != null
                            && (ai.category == ApplicationInfo.CATEGORY_GAME
                                    || (ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0);
                    if (isGame) {
                        gamePackages.add(pkg);
                    }
                    if (catalog.isUnsupportedForOverride(pkg, isGame)) {
                        continue;
                    }
                    CharSequence labelCs = ai != null ? ai.loadLabel(pm) : ri.loadLabel(pm);
                    String label = labelCs != null ? labelCs.toString() : "";
                    if (TextUtils.isEmpty(label)) {
                        continue;
                    }
                    Drawable icon = ai != null ? ai.loadIcon(pm) : ri.loadIcon(pm);
                    entries.add(new AppEntry(pkg, label, icon));
                }
                Collator collator = Collator.getInstance();
                entries.sort((a, b) -> collator.compare(a.label, b.label));

                mMain.post(() -> {
                    if (!isAdded() || gen != mLoadGeneration) {
                        return;
                    }
                    mCatalog = catalog;
                    ContentResolver cr = requireContext().getContentResolver();
                    String rawOverrides = Settings.Secure.getString(
                            cr, RefreshRatePolicyHelper.SETTING_APP_OVERRIDE_MAP);
                    String migratedOverrides =
                            catalog.migrateOverrideMap(rawOverrides, gamePackages);
                    if (rawOverrides != null && !rawOverrides.equals(migratedOverrides)) {
                        Settings.Secure.putString(
                                cr, RefreshRatePolicyHelper.SETTING_APP_OVERRIDE_MAP,
                                migratedOverrides);
                    }
                    Map<String, Integer> overrides =
                            RefreshRatePolicyHelper.parseOverrideMap(migratedOverrides);
                    populateApps(entries, overrides);
                });
            });
        }

        private void populateApps(List<AppEntry> entries, Map<String, Integer> overrides) {
            Context c = getPreferenceManager().getContext();
            PreferenceScreen screen = getPreferenceScreen();
            screen.removeAll();

            for (AppEntry entry : entries) {
                SwitchPreferenceCompat sw = new SwitchPreferenceCompat(c);
                sw.setKey("app_" + entry.pkg);
                sw.setTitle(entry.label);
                sw.setIcon(entry.icon);
                sw.setPersistent(false);
                sw.setChecked(mCatalog.isSwitchChecked(entry.pkg, overrides));

                sw.setOnPreferenceChangeListener((pref, newVal) -> {
                    boolean checked = Boolean.TRUE.equals(newVal);
                    ContentResolver cr = requireContext().getContentResolver();
                    String cur = Settings.Secure.getString(
                            cr, RefreshRatePolicyHelper.SETTING_APP_OVERRIDE_MAP);
                    String updated = mCatalog.toggleOverride(cur, entry.pkg, checked);
                    Settings.Secure.putString(
                            cr, RefreshRatePolicyHelper.SETTING_APP_OVERRIDE_MAP, updated);
                    Settings.Secure.putInt(
                            cr, RefreshRatePolicyHelper.SETTING_OVERRIDE_ENABLE, 1);
                    return true;
                });

                screen.addPreference(sw);
            }
        }

        private void showCatalogError(Exception error) {
            Context c = getPreferenceManager().getContext();
            PreferenceScreen screen = getPreferenceScreen();
            screen.removeAll();
            Preference err = new Preference(c);
            err.setKey("catalog_error");
            err.setSelectable(false);
            err.setTitle(R.string.refresh_rate_catalog_error_title);
            String detail = error.getMessage();
            if (TextUtils.isEmpty(detail)) {
                detail = error.getClass().getSimpleName();
            }
            err.setSummary(getString(
                    R.string.refresh_rate_catalog_error_summary,
                    RefreshRatePolicyHelper.CONFIG_XML_PATH,
                    detail));
            screen.addPreference(err);
        }
    }
}

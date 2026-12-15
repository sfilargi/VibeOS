/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.macan.refreshrate;

import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;

import com.android.settingslib.drawer.SwitchesProvider;
import com.android.settingslib.drawer.TileUtils;

/**
 * Provides the live summary ("Auto select", "Standard", or "High") for the injected
 * "Screen refresh rate" entry in Settings > Display.
 */
public final class RefreshRateSummaryProvider extends ContentProvider {
    public static final String AUTHORITY = "org.vibeos.macan.refreshrate.summary";
    private static final Uri SUMMARY_URI = Uri.parse(
            "content://" + AUTHORITY + "/" + SwitchesProvider.METHOD_GET_DYNAMIC_SUMMARY
                    + "/refresh_rate");

    public static void notifySummaryChanged(Context context) {
        context.getContentResolver().notifyChange(SUMMARY_URI, null);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (!SwitchesProvider.METHOD_GET_DYNAMIC_SUMMARY.equals(method)) {
            return null;
        }
        Context c = getContext();
        if (c == null) {
            return null;
        }
        ContentResolver cr = c.getContentResolver();
        int mode = RefreshRatePolicyHelper.sanitizeMode(Settings.Secure.getInt(
                cr, RefreshRatePolicyHelper.SETTING_SCREEN_REFRESH_RATE,
                RefreshRatePolicyHelper.MODE_AUTO));
        boolean forced60 = Settings.Secure.getInt(
                cr, RefreshRatePolicyHelper.SETTING_SYS_FORCE_60HZ, 0) != 0
                || Settings.Global.getInt(cr, Settings.Global.LOW_POWER_MODE, 0) != 0;

        int resId;
        if (forced60 || mode == RefreshRatePolicyHelper.MODE_STANDARD) {
            resId = R.string.standard_refresh_rate_title;
        } else if (mode == RefreshRatePolicyHelper.MODE_HIGH) {
            resId = R.string.high_refresh_rate_title;
        } else {
            resId = R.string.screen_refresh_rate_auto_switch;
        }
        Bundle b = new Bundle();
        b.putString(TileUtils.META_DATA_PREFERENCE_SUMMARY, c.getString(resId));
        return b;
    }

    @Override
    public Cursor query(Uri uri, String[] proj, String sel, String[] args, String sort) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String sel, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String sel, String[] args) {
        return 0;
    }
}

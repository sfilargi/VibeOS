/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.macan.ramexpand;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

import com.android.settingslib.drawer.SwitchesProvider;
import com.android.settingslib.drawer.TileUtils;

/**
 * Provides the live RAM summary (e.g. "12 GB + 12 GB" or "16 GB") for the injected "RAM" entry
 * in Settings > About phone.
 */
public final class RamExpandSummaryProvider extends ContentProvider {
    public static final String AUTHORITY = "org.vibeos.macan.ramexpand.summary";
    private static final Uri SUMMARY_URI = Uri.parse(
            "content://" + AUTHORITY + "/" + SwitchesProvider.METHOD_GET_DYNAMIC_SUMMARY
                    + "/ram_info");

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
        Context context = getContext();
        if (context == null) {
            return null;
        }
        Bundle result = new Bundle();
        result.putString(
                TileUtils.META_DATA_PREFERENCE_SUMMARY,
                RamExpandProps.getAboutPhoneSummary(context));
        return result;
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

// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.content.Context;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.fragment.app.Fragment;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A settings page in AOSP Settings' style (collapsing toolbar, SettingsLib theme), hosting
 * one preference fragment. The pages run in our persistent process, user 0 only, as stock.
 */
abstract class SettingsPage extends CollapsingToolbarBaseActivity {
    protected abstract Fragment fragment();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Charging.get() == null) {
            finish();
            return;
        }
        if (getSupportFragmentManager().findFragmentById(
                com.android.settingslib.collapsingtoolbar.R.id.content_frame) == null) {
            getSupportFragmentManager().beginTransaction()
                    .add(com.android.settingslib.collapsingtoolbar.R.id.content_frame, fragment())
                    .commit();
        }
    }

    /** Base for the fragments: preferences built in code, HAL reads off the main thread. */
    abstract static class Page extends PreferenceFragmentCompat {
        static final ExecutorService IO = Executors.newSingleThreadExecutor();
        final Handler mMain = new Handler(Looper.getMainLooper());
        private final ContentObserver mObserver = new ContentObserver(mMain) {
            @Override
            public void onChange(boolean selfChange) {
                if (isResumed()) {
                    refresh();
                }
            }
        };

        Context ctx() {
            return getPreferenceManager().getContext();
        }

        PreferenceScreen screen() {
            PreferenceScreen s = getPreferenceManager().createPreferenceScreen(ctx());
            setPreferenceScreen(s);
            return s;
        }

        Preference text(int title) {
            Preference p = new Preference(ctx());
            p.setTitle(title);
            p.setSelectable(false);
            p.setPersistent(false);
            return p;
        }

        SwitchPreferenceCompat toggle(int title, int summary) {
            SwitchPreferenceCompat p = new SwitchPreferenceCompat(ctx());
            p.setTitle(title);
            if (summary != 0) {
                p.setSummary(summary);
            }
            p.setPersistent(false);
            return p;
        }

        /** Settings keys whose changes re-read the page while it is visible. */
        abstract String[] watched();

        abstract void refresh();

        @Override
        public void onResume() {
            super.onResume();
            for (String k : watched()) {
                ctx().getContentResolver().registerContentObserver(Keys.uri(k), false, mObserver, Keys.USER);
            }
            refresh();
        }

        @Override
        public void onPause() {
            ctx().getContentResolver().unregisterContentObserver(mObserver);
            super.onPause();
        }

        /** Runs a HAL read off the main thread and hands the result to the UI. */
        <T> void load(java.util.function.Supplier<T> read, java.util.function.Consumer<T> show) {
            IO.execute(() -> {
                T v = read.get();
                mMain.post(() -> {
                    if (isAdded()) {
                        show.accept(v);
                    }
                });
            });
        }

        static Charging charging() {
            return Charging.get();
        }
    }
}

// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.screenshotalarm;

import android.content.ContentResolver;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.provider.Settings;

import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

import org.vibeos.macan.screenshotalarm.core.ScreenshotSettingsDefaults;

/**
 * Settings > System > Gestures > "Screenshot & screen recording"
 * (and stock oplus.intent.action.SCREENSHOT_SETTINGS).
 *
 * Exposes stock OnePlus 15R (CPH2771) screenshot gestures, sound, hide system bars,
 * screenshot detection notice, preview floating window, and screen recorder privacy
 * protection switch using stock's exact Settings keys, tables, and defaults.
 */
public final class ScreenshotSettingsActivity extends CollapsingToolbarBaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(
                            com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new ScreenshotSettingsFragment())
                    .commit();
        }
    }

    public static final class ScreenshotSettingsFragment extends PreferenceFragmentCompat {
        private SwitchPreferenceCompat mThreeFingerPref;
        private SwitchPreferenceCompat mPhysicalKeysPref;
        private SwitchPreferenceCompat mHideSystemBarPref;
        private SwitchPreferenceCompat mSoundPref;
        private SwitchPreferenceCompat mNotifyAppsPref;
        private SwitchPreferenceCompat mPreviewWindowPref;
        private SwitchPreferenceCompat mRecordPrivacyPref;
        private ContentObserver mObserver;

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            setPreferencesFromResource(R.xml.screenshot_settings, rootKey);
            final ContentResolver cr = requireContext().getContentResolver();

            mThreeFingerPref = findPreference("pref_three_finger_swipe_down");
            mPhysicalKeysPref = findPreference("pref_physical_keys_screenshot");
            mHideSystemBarPref = findPreference("pref_hide_system_bar");
            mSoundPref = findPreference("pref_screenshot_sound");
            mNotifyAppsPref = findPreference("pref_screenshot_notify_apps");
            mPreviewWindowPref = findPreference("pref_screenshot_preview_window");
            mRecordPrivacyPref = findPreference("pref_screen_record_privacy");

            bindSystemSwitch(
                    mThreeFingerPref,
                    cr,
                    ScreenshotSettingsDefaults.SYS_THREE_FINGER_SWIPE_DOWN);
            bindSystemSwitch(
                    mPhysicalKeysPref,
                    cr,
                    ScreenshotSettingsDefaults.SYS_PHYSICAL_KEYS_SCREENSHOT);
            bindSystemSwitch(
                    mHideSystemBarPref,
                    cr,
                    ScreenshotSettingsDefaults.SYS_HIDE_SYSTEM_BAR);
            bindSystemSwitch(
                    mPreviewWindowPref,
                    cr,
                    ScreenshotSettingsDefaults.SYS_SHOW_PREVIEW_WINDOW);
            bindSystemSwitch(
                    mRecordPrivacyPref,
                    cr,
                    ScreenshotSettingsDefaults.SYS_RECORD_PRIVACY_PROTECTION);

            if (mSoundPref != null) {
                mSoundPref.setOnPreferenceChangeListener((pref, newVal) -> {
                    boolean enabled = Boolean.TRUE.equals(newVal);
                    Settings.Secure.putIntForUser(
                            cr,
                            ScreenshotSettingsDefaults.SECURE_DISABLE_SCREEN_CAPTURE_SOUND,
                            ScreenshotSettingsDefaults.toDisableSoundSetting(enabled),
                            UserHandle.USER_CURRENT);
                    return true;
                });
            }

            if (mNotifyAppsPref != null) {
                mNotifyAppsPref.setOnPreferenceChangeListener((pref, newVal) -> {
                    boolean enabled = Boolean.TRUE.equals(newVal);
                    Settings.Secure.putIntForUser(
                            cr,
                            ScreenshotSettingsDefaults.SECURE_NOTIFY_APP_LISTENERS,
                            enabled ? 1 : 0,
                            UserHandle.USER_CURRENT);
                    return true;
                });
            }

            refresh();
        }

        private static void bindSystemSwitch(
                SwitchPreferenceCompat pref, ContentResolver cr, String key) {
            if (pref == null) {
                return;
            }
            pref.setOnPreferenceChangeListener((p, newVal) -> {
                boolean enabled = Boolean.TRUE.equals(newVal);
                Settings.System.putIntForUser(cr, key, enabled ? 1 : 0, UserHandle.USER_CURRENT);
                return true;
            });
        }

        @Override
        public void onStart() {
            super.onStart();
            ContentResolver cr = requireContext().getContentResolver();
            mObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    refresh();
                }
            };
            cr.registerContentObserver(
                    Settings.System.getUriFor(
                            ScreenshotSettingsDefaults.SYS_THREE_FINGER_SWIPE_DOWN),
                    false, mObserver, UserHandle.USER_ALL);
            cr.registerContentObserver(
                    Settings.System.getUriFor(
                            ScreenshotSettingsDefaults.SYS_PHYSICAL_KEYS_SCREENSHOT),
                    false, mObserver, UserHandle.USER_ALL);
            cr.registerContentObserver(
                    Settings.System.getUriFor(ScreenshotSettingsDefaults.SYS_HIDE_SYSTEM_BAR),
                    false, mObserver, UserHandle.USER_ALL);
            cr.registerContentObserver(
                    Settings.System.getUriFor(ScreenshotSettingsDefaults.SYS_SHOW_PREVIEW_WINDOW),
                    false, mObserver, UserHandle.USER_ALL);
            cr.registerContentObserver(
                    Settings.System.getUriFor(
                            ScreenshotSettingsDefaults.SYS_RECORD_PRIVACY_PROTECTION),
                    false, mObserver, UserHandle.USER_ALL);
            cr.registerContentObserver(
                    Settings.Secure.getUriFor(
                            ScreenshotSettingsDefaults.SECURE_DISABLE_SCREEN_CAPTURE_SOUND),
                    false, mObserver, UserHandle.USER_ALL);
            cr.registerContentObserver(
                    Settings.Secure.getUriFor(
                            ScreenshotSettingsDefaults.SECURE_NOTIFY_APP_LISTENERS),
                    false, mObserver, UserHandle.USER_ALL);
            refresh();
        }

        @Override
        public void onStop() {
            super.onStop();
            if (mObserver != null) {
                requireContext().getContentResolver().unregisterContentObserver(mObserver);
                mObserver = null;
            }
        }

        private void refresh() {
            if (!isAdded()) {
                return;
            }
            ContentResolver cr = requireContext().getContentResolver();
            if (mThreeFingerPref != null) {
                mThreeFingerPref.setChecked(Settings.System.getIntForUser(
                        cr,
                        ScreenshotSettingsDefaults.SYS_THREE_FINGER_SWIPE_DOWN,
                        ScreenshotSettingsDefaults.DEFAULT_THREE_FINGER_SWIPE_DOWN,
                        UserHandle.USER_CURRENT) != 0);
            }
            if (mPhysicalKeysPref != null) {
                mPhysicalKeysPref.setChecked(Settings.System.getIntForUser(
                        cr,
                        ScreenshotSettingsDefaults.SYS_PHYSICAL_KEYS_SCREENSHOT,
                        ScreenshotSettingsDefaults.DEFAULT_PHYSICAL_KEYS_SCREENSHOT,
                        UserHandle.USER_CURRENT) != 0);
            }
            if (mHideSystemBarPref != null) {
                mHideSystemBarPref.setChecked(Settings.System.getIntForUser(
                        cr,
                        ScreenshotSettingsDefaults.SYS_HIDE_SYSTEM_BAR,
                        ScreenshotSettingsDefaults.DEFAULT_HIDE_SYSTEM_BAR,
                        UserHandle.USER_CURRENT) != 0);
            }
            if (mSoundPref != null) {
                int disableVal = Settings.Secure.getIntForUser(
                        cr,
                        ScreenshotSettingsDefaults.SECURE_DISABLE_SCREEN_CAPTURE_SOUND,
                        ScreenshotSettingsDefaults.DEFAULT_DISABLE_SCREEN_CAPTURE_SOUND,
                        UserHandle.USER_CURRENT);
                mSoundPref.setChecked(
                        ScreenshotSettingsDefaults.isScreenshotSoundEnabled(disableVal));
            }
            if (mNotifyAppsPref != null) {
                mNotifyAppsPref.setChecked(Settings.Secure.getIntForUser(
                        cr,
                        ScreenshotSettingsDefaults.SECURE_NOTIFY_APP_LISTENERS,
                        ScreenshotSettingsDefaults.DEFAULT_NOTIFY_APP_LISTENERS,
                        UserHandle.USER_CURRENT) != 0);
            }
            if (mPreviewWindowPref != null) {
                mPreviewWindowPref.setChecked(Settings.System.getIntForUser(
                        cr,
                        ScreenshotSettingsDefaults.SYS_SHOW_PREVIEW_WINDOW,
                        ScreenshotSettingsDefaults.DEFAULT_SHOW_PREVIEW_WINDOW,
                        UserHandle.USER_CURRENT) != 0);
            }
            if (mRecordPrivacyPref != null) {
                mRecordPrivacyPref.setChecked(Settings.System.getIntForUser(
                        cr,
                        ScreenshotSettingsDefaults.SYS_RECORD_PRIVACY_PROTECTION,
                        ScreenshotSettingsDefaults.DEFAULT_RECORD_PRIVACY_PROTECTION,
                        UserHandle.USER_CURRENT) != 0);
            }
        }
    }
}

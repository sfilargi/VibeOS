/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.macan.ramexpand;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.UserHandle;
import android.view.MenuItem;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.FooterPreference;

import java.util.List;

/**
 * Settings > About phone > RAM activity reproducing stock {@code RamExpandFragment}:
 * toggle ({@code persist.sys.oplus.nandswap}), 4/8/12 GB slider
 * ({@code persist.sys.oplus.nandswap.lvl}), storage check ({@code storage.min} GiB),
 * reboot tip footer, and 3-button reboot prompt on exit when pending changes exist.
 */
public final class RamExpandSettingsActivity extends CollapsingToolbarBaseActivity {
    private RamExpandFragment mFragment;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) {
            finish();
            return;
        }
        setTitle(R.string.device_info_show_RAM);
        if (savedInstanceState == null) {
            mFragment = new RamExpandFragment();
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            mFragment)
                    .commit();
        } else {
            mFragment = (RamExpandFragment) getSupportFragmentManager().findFragmentById(
                    com.android.settingslib.collapsingtoolbar.R.id.content_frame);
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home && mFragment != null
                && mFragment.handleExitRequested()) {
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    public static final class RamExpandFragment extends PreferenceFragmentCompat {
        private static final String KEY_SWITCH = "ram_expand_switch";
        private static final String KEY_SIZE = "ram_expand_size_preference";
        private static final String KEY_TIPS = "ram_expand_tips_key";

        private SwitchPreferenceCompat mSwitchPreference;
        private RamExpandSizePreference mSizePreference;
        private FooterPreference mTipsPreference;
        private boolean mIsDataDirectoryEnough;
        private boolean mBackCallbackRegistered;
        private AlertDialog mRebootDialog;

        private final OnBackInvokedCallback mBackCallback = () -> {
            if (!handleExitRequested()) {
                Activity a = getActivity();
                if (a != null) {
                    a.finish();
                }
            }
        };

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            setPreferencesFromResource(R.xml.ram_expand_settings, rootKey);
            mSwitchPreference = findPreference(KEY_SWITCH);
            mSizePreference = findPreference(KEY_SIZE);
            mTipsPreference = findPreference(KEY_TIPS);

            if (mSwitchPreference != null) {
                mSwitchPreference.setOnPreferenceChangeListener((pref, newVal) -> {
                    boolean checked = Boolean.TRUE.equals(newVal);
                    RamExpandProps.setRamExpandChecked(checked);
                    updateSizeControlsEnabled(checked);
                    updateTipsAndBackCallback();
                    if (getContext() != null) {
                        RamExpandSummaryProvider.notifySummaryChanged(getContext());
                    }
                    return true;
                });
            }
            if (mSizePreference != null) {
                mSizePreference.setOnLevelChangedListener(lvl -> {
                    updateTipsAndBackCallback();
                    if (getContext() != null) {
                        RamExpandSummaryProvider.notifySummaryChanged(getContext());
                    }
                });
            }
            refreshPreferences();
        }

        @Override
        public void onResume() {
            super.onResume();
            refreshPreferences();
        }

        @Override
        public void onDestroy() {
            if (mRebootDialog != null) {
                mRebootDialog.dismiss();
                mRebootDialog = null;
            }
            unregisterBackCallback();
            super.onDestroy();
        }

        private void refreshPreferences() {
            mIsDataDirectoryEnough = RamExpandProps.isDataDirectoryEnough();
            boolean checked = RamExpandProps.isRamExpandChecked();
            boolean supported = RamExpandProps.isSupportRamExpand();

            if (mSwitchPreference != null) {
                mSwitchPreference.setVisible(supported);
                mSwitchPreference.setChecked(checked);
                mSwitchPreference.setEnabled(mIsDataDirectoryEnough);
            }
            if (mSizePreference != null) {
                if (!supported) {
                    mSizePreference.setVisible(false);
                } else {
                    List<Integer> options = RamExpandProps.getExpandOptions();
                    mSizePreference.setVisible(true);
                    mSizePreference.setOptions(options, RamExpandProps.getExpandLvl());
                    updateSizeControlsEnabled(checked);
                }
            }
            updateTipsAndBackCallback();
        }

        private void updateSizeControlsEnabled(boolean checked) {
            if (mSizePreference != null) {
                mSizePreference.setControlsEnabled(mIsDataDirectoryEnough && checked);
            }
        }

        private void updateTipsAndBackCallback() {
            if (mTipsPreference == null) {
                return;
            }
            if (!RamExpandProps.isSupportRamExpand()) {
                mTipsPreference.setVisible(false);
                unregisterBackCallback();
                return;
            }
            if (!mIsDataDirectoryEnough) {
                mTipsPreference.setVisible(true);
                mTipsPreference.setTitle(R.string.oplus_ram_expand_disable_new);
                unregisterBackCallback();
                return;
            }
            if (RamExpandProps.isUserSetIneffective()) {
                mTipsPreference.setVisible(true);
                mTipsPreference.setTitle(R.string.oplus_ram_expand_reboot_to_enable_new);
                registerBackCallback();
            } else {
                mTipsPreference.setVisible(false);
                unregisterBackCallback();
            }
        }

        private void registerBackCallback() {
            Activity activity = getActivity();
            if (activity == null || mBackCallbackRegistered) {
                return;
            }
            mBackCallbackRegistered = true;
            activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, mBackCallback);
        }

        private void unregisterBackCallback() {
            Activity activity = getActivity();
            if (activity == null || !mBackCallbackRegistered) {
                return;
            }
            mBackCallbackRegistered = false;
            activity.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(mBackCallback);
        }

        boolean handleExitRequested() {
            if (mIsDataDirectoryEnough && RamExpandProps.isUserSetIneffective()) {
                showRebootDialog();
                return true;
            }
            return false;
        }

        private void showRebootDialog() {
            Activity activity = getActivity();
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
            DialogInterface.OnClickListener listener = (dialog, which) -> {
                if (which == DialogInterface.BUTTON_NEUTRAL) {
                    if (ActivityManager.isUserAMonkey()) {
                        RamExpandProps.cancelUserSet();
                        activity.finish();
                        return;
                    }
                    PowerManager pm = activity.getSystemService(PowerManager.class);
                    if (pm != null) {
                        pm.reboot(null);
                    } else {
                        RamExpandProps.cancelUserSet();
                        activity.finish();
                    }
                } else if (which == DialogInterface.BUTTON_POSITIVE) {
                    Toast.makeText(
                            activity.getApplicationContext(),
                            R.string.oplus_ram_expand_toast_mesage,
                            Toast.LENGTH_SHORT).show();
                    activity.finish();
                } else if (which == DialogInterface.BUTTON_NEGATIVE) {
                    RamExpandProps.cancelUserSet();
                    RamExpandSummaryProvider.notifySummaryChanged(activity);
                    activity.finish();
                }
            };
            if (mRebootDialog != null) {
                mRebootDialog.dismiss();
            }
            mRebootDialog = new AlertDialog.Builder(activity)
                    .setTitle(R.string.oplus_ram_expand_dialog_message)
                    .setNeutralButton(R.string.oplus_ram_expand_dialog_reboot_new, listener)
                    .setPositiveButton(R.string.oplus_ram_expand_dialog_after_new, listener)
                    .setNegativeButton(R.string.oplus_ram_expand_dialog_cancel_new, listener)
                    .create();
            mRebootDialog.setCanceledOnTouchOutside(false);
            mRebootDialog.show();
        }
    }
}

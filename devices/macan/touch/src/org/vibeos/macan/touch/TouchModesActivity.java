// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.provider.Settings;

import androidx.preference.ListPreference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

/**
 * "Touch assist" (stock SmartTouchFragment + UnderwaterCameraFragment + EdgePreventMistouch),
 * injected into Settings > Display and automatically enabled only when the live touch HAL
 * reports support for at least one of its nodes (179 smart touch, 247 rain touch, 195
 * underwater master, or multi-gear edge mistouch XML on node 8).
 */
public final class TouchModesActivity extends CollapsingToolbarBaseActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (TouchModes.get() == null) {
            finish();
            return;
        }
        if (getSupportFragmentManager().findFragmentById(
                com.android.settingslib.collapsingtoolbar.R.id.content_frame) == null) {
            getSupportFragmentManager().beginTransaction()
                    .add(com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new TouchModesFragment())
                    .commit();
        }
    }

    public static final class TouchModesFragment extends PreferenceFragmentCompat {
        private final Handler mMain = new Handler(Looper.getMainLooper());
        private final ContentObserver mObserver = new ContentObserver(mMain) {
            @Override
            public void onChange(boolean selfChange) {
                if (isResumed()) {
                    refresh();
                }
            }
        };

        private SwitchPreferenceCompat mMembrane;
        private SwitchPreferenceCompat mBag;
        private SwitchPreferenceCompat mRainstorm;
        private SwitchPreferenceCompat mUnderwater;
        private ListPreference mEdgeMistouch;

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            Context ctx = getPreferenceManager().getContext();
            PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(ctx);
            setPreferenceScreen(screen);
            TouchModes modes = TouchModes.get();
            if (modes == null) {
                return;
            }

            if (modes.isSmartTouchSupported()) {
                mMembrane = new SwitchPreferenceCompat(ctx);
                mMembrane.setPersistent(false);
                mMembrane.setTitle(R.string.oplus_smart_touch_membrane);
                mMembrane.setSummary(R.string.oplus_smart_touch_membrane_summary);
                mMembrane.setOnPreferenceChangeListener((p, v) -> {
                    boolean membrane = (Boolean) v;
                    boolean bag = TouchNodeLogic.smartTouchBagEnabled(modes.getSmartTouchBits());
                    modes.setSmartTouch(bag, membrane);
                    return true;
                });
                screen.addPreference(mMembrane);

                mBag = new SwitchPreferenceCompat(ctx);
                mBag.setPersistent(false);
                mBag.setTitle(R.string.oplus_smart_touch_bag);
                mBag.setSummary(R.string.oplus_smart_touch_bag_summary);
                mBag.setOnPreferenceChangeListener((p, v) -> {
                    boolean bag = (Boolean) v;
                    boolean membrane =
                            TouchNodeLogic.smartTouchMembraneEnabled(modes.getSmartTouchBits());
                    modes.setSmartTouch(bag, membrane);
                    return true;
                });
                screen.addPreference(mBag);
            }

            if (modes.isRainstormSupported()) {
                mRainstorm = new SwitchPreferenceCompat(ctx);
                mRainstorm.setPersistent(false);
                mRainstorm.setTitle(R.string.oplus_smart_touch_rainstorm_new);
                mRainstorm.setSummary(R.string.oplus_smart_touch_rainstorm_summary);
                mRainstorm.setOnPreferenceChangeListener((p, v) -> {
                    modes.setRainstorm((Boolean) v);
                    return true;
                });
                screen.addPreference(mRainstorm);
            }

            if (modes.isUnderwaterMasterSupported()) {
                mUnderwater = new SwitchPreferenceCompat(ctx);
                mUnderwater.setPersistent(false);
                mUnderwater.setTitle(R.string.underwater_camera_title);
                mUnderwater.setOnPreferenceChangeListener((p, v) -> {
                    modes.setUnderwaterMaster((Boolean) v);
                    return true;
                });
                screen.addPreference(mUnderwater);
            }

            if (modes.isEdgeMultiGearSupported()) {
                mEdgeMistouch = new ListPreference(ctx);
                mEdgeMistouch.setPersistent(false);
                mEdgeMistouch.setTitle(R.string.edge_prevent_mistouch_title);
                mEdgeMistouch.setDialogTitle(R.string.edge_prevent_mistouch_title);
                mEdgeMistouch.setEntries(new CharSequence[] {
                        ctx.getString(R.string.edge_prevent_mistouch_level_null),
                        ctx.getString(R.string.edge_prevent_mistouch_level_weak),
                        ctx.getString(R.string.edge_prevent_mistouch_level_default),
                        ctx.getString(R.string.edge_prevent_mistouch_level_strong),
                });
                mEdgeMistouch.setEntryValues(new CharSequence[] {"0", "1", "2", "3"});
                mEdgeMistouch.setOnPreferenceChangeListener((p, v) -> {
                    int level = Integer.parseInt((String) v);
                    Settings.System.putIntForUser(ctx.getContentResolver(),
                            TouchKeys.SYSTEM_EDGE_MISTOUCH, level, UserHandle.USER_SYSTEM);
                    return true;
                });
                screen.addPreference(mEdgeMistouch);
            }
        }

        @Override
        public void onResume() {
            super.onResume();
            ContentResolver cr = requireContext().getContentResolver();
            cr.registerContentObserver(
                    Settings.Global.getUriFor(TouchKeys.GLOBAL_SMART_TOUCH_VALUE),
                    false, mObserver, UserHandle.USER_ALL);
            cr.registerContentObserver(
                    Settings.Global.getUriFor(TouchKeys.GLOBAL_RAINSTORM_SWITCH),
                    false, mObserver, UserHandle.USER_ALL);
            cr.registerContentObserver(
                    Settings.System.getUriFor(TouchKeys.SYSTEM_UNDERWATER_MASTER),
                    false, mObserver, UserHandle.USER_ALL);
            cr.registerContentObserver(
                    Settings.System.getUriFor(TouchKeys.SYSTEM_EDGE_MISTOUCH),
                    false, mObserver, UserHandle.USER_ALL);
            refresh();
        }

        @Override
        public void onPause() {
            requireContext().getContentResolver().unregisterContentObserver(mObserver);
            super.onPause();
        }

        private void refresh() {
            TouchModes modes = TouchModes.get();
            if (modes == null) {
                return;
            }
            if (mMembrane != null || mBag != null) {
                String bits = modes.getSmartTouchBits();
                boolean bag = TouchNodeLogic.smartTouchBagEnabled(bits);
                boolean membrane = TouchNodeLogic.smartTouchMembraneEnabled(bits);
                if (mMembrane != null) {
                    mMembrane.setChecked(membrane);
                }
                if (mBag != null) {
                    mBag.setChecked(bag);
                    mBag.setSummary(bag
                            ? R.string.oplus_smart_touch_bag_auto_close
                            : R.string.oplus_smart_touch_bag_summary);
                }
            }
            if (mRainstorm != null) {
                boolean on = modes.isRainstormOn();
                mRainstorm.setChecked(on);
                mRainstorm.setSummary(on
                        ? R.string.oplus_smart_touch_bag_auto_close
                        : R.string.oplus_smart_touch_rainstorm_summary);
            }
            if (mUnderwater != null) {
                boolean on = modes.isUnderwaterMasterOn();
                mUnderwater.setChecked(on);
                mUnderwater.setSummary(on
                        ? getString(R.string.oplus_smart_touch_bag_auto_close) : null);
            }
            if (mEdgeMistouch != null) {
                int level = Settings.System.getIntForUser(requireContext().getContentResolver(),
                        TouchKeys.SYSTEM_EDGE_MISTOUCH, 2, UserHandle.USER_SYSTEM);
                if (level < 0 || level > 3) {
                    level = 2;
                }
                mEdgeMistouch.setValue(Integer.toString(level));
                mEdgeMistouch.setSummary(mEdgeMistouch.getEntries()[level]);
            }
        }
    }
}

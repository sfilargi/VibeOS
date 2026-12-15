// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.widget.Toast;

import androidx.preference.ListPreference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.FooterPreference;

/**
 * Settings screen injected under Settings > Network & internet for 5G/NR (W1.13)
 * and Dual-SIM (W1.14) controls matching stock OxygenOS keys, defaults, and strings.
 */
public final class NrDualSimSettingsActivity extends CollapsingToolbarBaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UserManager um = getSystemService(UserManager.class);
        if (um == null || !um.isSystemUser()) {
            Toast.makeText(getApplicationContext(),
                    R.string.only_system_user, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new NrDualSimFragment())
                    .commit();
        }
    }

    public static final class NrDualSimFragment extends PreferenceFragmentCompat
            implements NrDualSimController.StateListener {

        private final Handler mMainHandler = new Handler(Looper.getMainLooper());
        private final Runnable mRefreshRunnable = this::requestRefresh;
        private ListPreference mNrModePref;
        private SwitchPreferenceCompat mSmart5gPref;
        private final SwitchPreferenceCompat[] mVoNrPrefs =
                new SwitchPreferenceCompat[NrDualSimContract.SLOT_COUNT];
        private SwitchPreferenceCompat mSmartDdsPref;
        private SwitchPreferenceCompat mTempDdsPref;
        private FooterPreference mStatusFooter;
        private boolean mBinding;

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(requireContext());
            setPreferenceScreen(screen);

            PreferenceCategory cat5g = new PreferenceCategory(requireContext());
            cat5g.setTitle(R.string.category_5g_title);
            screen.addPreference(cat5g);

            mNrModePref = new ListPreference(requireContext());
            mNrModePref.setKey("nr_mode");
            mNrModePref.setTitle(R.string.nr_mode_title);
            mNrModePref.setDialogTitle(R.string.nr_mode_title);
            mNrModePref.setEntries(R.array.nr_mode_entries);
            mNrModePref.setEntryValues(R.array.nr_mode_values);
            mNrModePref.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
            mNrModePref.setOnPreferenceChangeListener((pref, newVal) -> {
                if (mBinding) return true;
                NrDualSimController c = NrDualSimApp.getController();
                if (c != null) {
                    c.setUserNrModeChoice(Integer.parseInt((String) newVal));
                }
                return true;
            });
            cat5g.addPreference(mNrModePref);

            mSmart5gPref = new SwitchPreferenceCompat(requireContext());
            mSmart5gPref.setKey("smart_5g");
            mSmart5gPref.setTitle(R.string.smart_5g_title);
            mSmart5gPref.setSummary(R.string.smart_5g_summary);
            mSmart5gPref.setOnPreferenceChangeListener((pref, newVal) -> {
                if (mBinding) return true;
                NrDualSimController c = NrDualSimApp.getController();
                if (c != null) {
                    c.setUserSmart5gEnabled((Boolean) newVal);
                }
                return true;
            });
            cat5g.addPreference(mSmart5gPref);

            for (int slot = 0; slot < NrDualSimContract.SLOT_COUNT; slot++) {
                final int s = slot;
                SwitchPreferenceCompat p = new SwitchPreferenceCompat(requireContext());
                p.setKey("vonr_slot_" + slot);
                p.setSummary(R.string.vonr_summary);
                p.setOnPreferenceChangeListener((pref, newVal) -> {
                    if (mBinding) return true;
                    NrDualSimController c = NrDualSimApp.getController();
                    if (c != null) {
                        c.setUserVoNrEnabled(s, (Boolean) newVal);
                    }
                    return true;
                });
                cat5g.addPreference(p);
                mVoNrPrefs[slot] = p;
            }

            PreferenceCategory catDualSim = new PreferenceCategory(requireContext());
            catDualSim.setTitle(R.string.category_dualsim_title);
            screen.addPreference(catDualSim);

            mSmartDdsPref = new SwitchPreferenceCompat(requireContext());
            mSmartDdsPref.setKey("smart_dds");
            mSmartDdsPref.setTitle(R.string.smart_dds_title);
            mSmartDdsPref.setSummary(R.string.smart_dds_summary);
            mSmartDdsPref.setOnPreferenceChangeListener((pref, newVal) -> {
                if (mBinding) return true;
                NrDualSimController c = NrDualSimApp.getController();
                if (c != null) {
                    c.setUserSmartDdsEnabled((Boolean) newVal);
                }
                return true;
            });
            catDualSim.addPreference(mSmartDdsPref);

            mTempDdsPref = new SwitchPreferenceCompat(requireContext());
            mTempDdsPref.setKey("temp_dds");
            mTempDdsPref.setTitle(R.string.temp_dds_title);
            mTempDdsPref.setSummary(R.string.temp_dds_summary);
            mTempDdsPref.setOnPreferenceChangeListener((pref, newVal) -> {
                if (mBinding) return true;
                NrDualSimController c = NrDualSimApp.getController();
                if (c != null) {
                    c.setUserTempDdsEnabled((Boolean) newVal);
                }
                return true;
            });
            catDualSim.addPreference(mTempDdsPref);

            mStatusFooter = new FooterPreference(requireContext());
            screen.addPreference(mStatusFooter);
        }

        @Override
        public void onStart() {
            super.onStart();
            NrDualSimController c = NrDualSimApp.getController();
            if (c != null) {
                c.addListener(this);
            }
            requestRefresh();
        }

        @Override
        public void onStop() {
            mMainHandler.removeCallbacks(mRefreshRunnable);
            NrDualSimController c = NrDualSimApp.getController();
            if (c != null) {
                c.removeListener(this);
            }
            super.onStop();
        }

        @Override
        public void onStateChanged() {
            // Invoked on the controller worker thread; never touch fragment/activity state here.
            mMainHandler.removeCallbacks(mRefreshRunnable);
            mMainHandler.post(mRefreshRunnable);
        }

        private void requestRefresh() {
            NrDualSimController c = NrDualSimApp.getController();
            if (c == null || !isAdded()) {
                return;
            }
            c.requestSnapshot(this::applySnapshot);
        }

        private void applySnapshot(NrDualSimController.UiSnapshot s) {
            if (!isAdded() || s == null) {
                return;
            }
            mBinding = true;
            try {
                int selectedMode = (s.userAutoMode == NrModePolicy.AUTO_MODE_ON
                        || !NrModePolicy.isConcreteMode(s.userNrMode))
                        ? NrModePolicy.MODE_AUTO
                        : NrModePolicy.toHalMode(s.userNrMode);
                mNrModePref.setValue(String.valueOf(selectedMode));

                mSmart5gPref.setVisible(s.smart5gVisible);
                mSmart5gPref.setChecked(s.smart5gEnabled);

                for (int slot = 0; slot < NrDualSimContract.SLOT_COUNT; slot++) {
                    NrDualSimController.SlotSnapshot sl = s.slots[slot];
                    SwitchPreferenceCompat p = mVoNrPrefs[slot];
                    p.setVisible(sl.active && sl.vonrVisible);
                    p.setTitle(getString(R.string.vonr_title_format, sl.displayName));
                    p.setChecked(sl.vonrEnabled);
                }

                boolean dualActive = s.activeSubCount >= 2;
                mSmartDdsPref.setEnabled(dualActive);
                mSmartDdsPref.setChecked(s.smartDdsEnabled);
                mTempDdsPref.setEnabled(dualActive);
                mTempDdsPref.setChecked(s.tempDdsEnabled);

                String dualPsText = s.dualDataCapable
                        ? (s.dualPsActive ? getString(R.string.status_on) : getString(R.string.status_ready))
                        : getString(R.string.status_unavailable);
                String msimText = (s.msimSubModeString != null && !s.msimSubModeString.isEmpty())
                        ? s.msimSubModeString : "MsimSubMode:INVALID;DsdaTxMode:INVALID";
                mStatusFooter.setTitle(getString(
                        R.string.status_footer_format, dualPsText, msimText));
            } finally {
                mBinding = false;
            }
        }
    }
}

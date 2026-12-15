// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.esimswitch;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserManager;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.telephony.euicc.EuiccManager;
import android.util.Log;
import android.widget.Toast;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.FooterPreference;

/**
 * Settings > Network & internet > "SIM & eSIM settings" (matching stock TeleService
 * EsimSettingsActivity). Lets the user switch physical slot 1 (SIM 2) between physical SIM 2
 * and the built-in NXP SN220U eUICC via IOplusEsim + TelephonyManager.setSimSlotMapping.
 */
public final class EsimSwitchActivity extends CollapsingToolbarBaseActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UserManager um = getSystemService(UserManager.class);
        if (um == null || !um.isSystemUser()) {
            Toast.makeText(getApplicationContext(),
                    R.string.esim_only_system_user, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        if (getSupportFragmentManager().findFragmentById(
                com.android.settingslib.collapsingtoolbar.R.id.content_frame) == null) {
            getSupportFragmentManager().beginTransaction()
                    .add(com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new EsimSwitchFragment())
                    .commit();
        }
    }

    public static final class EsimSwitchFragment extends PreferenceFragmentCompat {
        private static final String TAG = HalBinder.TAG;
        private static final String KEY_ESIM_SWITCH = "enable_esim_profile";
        private static final String KEY_SLOT2_MODE = "slot2_current_mode";
        private static final String KEY_MANAGE_ESIM = "manage_esim_profiles";

        private final Handler mMain = new Handler(Looper.getMainLooper());
        private EsimSwitchController mController;
        private SwitchPreferenceCompat mEsimSwitch;
        private Preference mSlot2ModePref;
        private Preference mManageEsimPref;
        private AlertDialog mConfirmDialog;

        private int mCurrentGpio = EsimSwitchContract.GPIO_ESIM;
        private long mLastClickElapsedMs = 0L;
        private boolean mReceiverRegistered = false;

        private final ContentObserver mSettingObserver = new ContentObserver(mMain) {
            @Override
            public void onChange(boolean selfChange) {
                if (isResumed()) {
                    refreshAsync();
                }
            }
        };

        private final BroadcastReceiver mStateReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (isResumed()) {
                    refreshAsync();
                }
            }
        };

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            Context ctx = getPreferenceManager().getContext();
            mController = EsimSwitchController.get(ctx);

            PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(ctx);
            setPreferenceScreen(screen);

            mEsimSwitch = new SwitchPreferenceCompat(ctx);
            mEsimSwitch.setKey(KEY_ESIM_SWITCH);
            mEsimSwitch.setTitle(R.string.esim_title);
            mEsimSwitch.setSummary(R.string.esim_switch_summary);
            mEsimSwitch.setPersistent(false);
            mEsimSwitch.setOnPreferenceChangeListener((pref, newValue) -> {
                onSwitchClicked(Boolean.TRUE.equals(newValue));
                return false;
            });
            screen.addPreference(mEsimSwitch);

            mSlot2ModePref = new Preference(ctx);
            mSlot2ModePref.setKey(KEY_SLOT2_MODE);
            mSlot2ModePref.setTitle(R.string.esim_slot2_mode_title);
            mSlot2ModePref.setSelectable(false);
            mSlot2ModePref.setPersistent(false);
            screen.addPreference(mSlot2ModePref);

            mManageEsimPref = new Preference(ctx);
            mManageEsimPref.setKey(KEY_MANAGE_ESIM);
            mManageEsimPref.setTitle(R.string.esim_manage_profiles_title);
            mManageEsimPref.setSummary(R.string.esim_manage_profiles_summary);
            mManageEsimPref.setPersistent(false);
            mManageEsimPref.setOnPreferenceClickListener(pref -> {
                launchEsimManager();
                return true;
            });
            screen.addPreference(mManageEsimPref);

            FooterPreference footer = new FooterPreference(ctx);
            footer.setSummary(R.string.esim_footer_description);
            screen.addPreference(footer);
        }

        @Override
        public void onResume() {
            super.onResume();
            Context ctx = requireContext();
            ctx.getContentResolver().registerContentObserver(
                    Settings.System.getUriFor(EsimSwitchContract.SETTING_ESIM_SWITCH_STATUS),
                    false, mSettingObserver);
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
            filter.addAction(TelephonyManager.ACTION_SIM_SLOT_STATUS_CHANGED);
            ctx.registerReceiver(mStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            mReceiverRegistered = true;
            refreshAsync();
        }

        @Override
        public void onPause() {
            Context ctx = requireContext();
            ctx.getContentResolver().unregisterContentObserver(mSettingObserver);
            if (mReceiverRegistered) {
                try {
                    ctx.unregisterReceiver(mStateReceiver);
                } catch (IllegalArgumentException ignored) {
                }
                mReceiverRegistered = false;
            }
            dismissDialog();
            super.onPause();
        }

        private void refreshAsync() {
            mController.post(() -> {
                int gpio = mController.resolveCurrentGpio();
                boolean supported = mController.isSwitchSupported();
                boolean airplane = mController.isAirplaneModeOn();
                boolean busy = mController.isBusy();
                boolean euiccReady = mController.isEuiccManagerEnabled();
                mMain.post(() -> {
                    if (!isAdded()) {
                        return;
                    }
                    mCurrentGpio = gpio;
                    boolean esimOn = gpio == EsimSwitchContract.GPIO_ESIM;
                    mEsimSwitch.setVisible(supported);
                    mEsimSwitch.setChecked(esimOn);
                    mEsimSwitch.setEnabled(supported && !airplane && !busy);
                    if (busy) {
                        mEsimSwitch.setSummary(esimOn
                                ? R.string.sim_enabler_disabling : R.string.sim_enabler_enabling);
                    } else if (airplane) {
                        mEsimSwitch.setSummary(R.string.esim_unavailable_airplane_mode);
                    } else {
                        mEsimSwitch.setSummary(R.string.esim_switch_summary);
                    }
                    mSlot2ModePref.setSummary(esimOn
                            ? R.string.esim_slot2_mode_esim : R.string.esim_slot2_mode_psim2);
                    mManageEsimPref.setVisible(esimOn);
                    mManageEsimPref.setEnabled(esimOn && !airplane && !busy && euiccReady);
                });
            });
        }

        private void onSwitchClicked(boolean enableEsim) {
            Context ctx = getContext();
            if (ctx == null) {
                return;
            }
            int targetGpio = enableEsim
                    ? EsimSwitchContract.GPIO_ESIM : EsimSwitchContract.GPIO_PSIM2;
            long now = SystemClock.elapsedRealtime();
            long prevClick = mLastClickElapsedMs;
            mLastClickElapsedMs = now;
            if (prevClick > 0
                    && Math.abs(now - prevClick) <= EsimSwitchContract.CLICK_DEBOUNCE_MS) {
                return;
            }
            if (mController.isBusy() || mCurrentGpio == targetGpio) {
                return;
            }

            final Context appCtx = ctx.getApplicationContext();
            final int currentGpioSnapshot = mCurrentGpio;
            mController.post(() -> {
                UserManager um = appCtx.getSystemService(UserManager.class);
                boolean isSystemUser = um != null && um.isSystemUser();
                boolean inCall = mController.isInCall();
                boolean airplane = mController.isAirplaneModeOn();
                boolean busy = mController.isBusy();
                EsimSwitchPolicy.GuardResult guard = EsimSwitchPolicy.checkCanSwitch(
                        isSystemUser,
                        inCall,
                        airplane,
                        busy,
                        now,
                        prevClick,
                        currentGpioSnapshot,
                        targetGpio);
                mMain.post(() -> {
                    if (!isAdded()) {
                        return;
                    }
                    handleGuardResult(guard, enableEsim);
                });
            });
        }

        private void handleGuardResult(EsimSwitchPolicy.GuardResult guard, boolean enableEsim) {
            Context ctx = getContext();
            if (ctx == null) {
                return;
            }
            switch (guard) {
                case BLOCKED_IN_CALL:
                    Toast.makeText(ctx.getApplicationContext(),
                            R.string.sim_enabler_in_call, Toast.LENGTH_LONG).show();
                    return;
                case BLOCKED_AIRPLANE_MODE:
                    Toast.makeText(ctx.getApplicationContext(),
                            R.string.esim_unavailable_airplane_mode, Toast.LENGTH_SHORT).show();
                    refreshAsync();
                    return;
                case BLOCKED_NOT_SYSTEM_USER:
                    Toast.makeText(ctx.getApplicationContext(),
                            R.string.esim_only_system_user, Toast.LENGTH_LONG).show();
                    return;
                case BLOCKED_FAST_CLICK:
                case BLOCKED_BUSY:
                case NO_OP_ALREADY_IN_STATE:
                    return;
                case ALLOWED:
                    break;
            }

            if (enableEsim) {
                showEnableConfirmDialogAsync();
            } else {
                startSwitch(EsimSwitchContract.GPIO_PSIM2);
            }
        }

        private void showEnableConfirmDialogAsync() {
            mController.post(() -> {
                boolean slot1Present = mController.isPhysicalSimPresentInSlot(0);
                boolean slot2Present = mController.isPhysicalSimPresentInSlot(1);
                EsimSwitchPolicy.EnableDialogVariant variant =
                        EsimSwitchPolicy.chooseEnableDialog(slot1Present, slot2Present);
                mMain.post(() -> {
                    if (!isAdded()) {
                        return;
                    }
                    dismissDialog();
                    int msgRes = variant == EsimSwitchPolicy.EnableDialogVariant.MIGRATION_TIP
                            ? R.string.dialog_slot2_unavailable_with_migration_tip
                            : R.string.dialog_slot2_unavailable;
                    mConfirmDialog = new AlertDialog.Builder(requireContext())
                            .setTitle(R.string.dialog_title_enable_sim)
                            .setMessage(msgRes)
                            .setPositiveButton(R.string.esim_enable,
                                    (d, w) -> startSwitch(EsimSwitchContract.GPIO_ESIM))
                            .setNegativeButton(R.string.cancel, null)
                            .show();
                });
            });
        }

        private void startSwitch(int targetGpio) {
            boolean enabling = targetGpio == EsimSwitchContract.GPIO_ESIM;
            mEsimSwitch.setEnabled(false);
            mEsimSwitch.setSummary(enabling
                    ? R.string.sim_enabler_enabling : R.string.sim_enabler_disabling);
            mManageEsimPref.setEnabled(false);

            mController.switchToAsync(targetGpio, result -> mMain.post(() -> {
                if (!isAdded()) {
                    return;
                }
                showSwitchOutcomeToast(result);
                refreshAsync();
            }));
        }

        private void showSwitchOutcomeToast(EsimSwitchPolicy.SwitchResult result) {
            if (result == EsimSwitchPolicy.SwitchResult.SUCCESS
                    || result == EsimSwitchPolicy.SwitchResult.BLOCKED_BUSY) {
                return;
            }
            int msgRes;
            switch (result) {
                case BLOCKED_IN_CALL:
                    msgRes = R.string.sim_enabler_in_call;
                    break;
                case BLOCKED_AIRPLANE_MODE:
                    msgRes = R.string.esim_unavailable_airplane_mode;
                    break;
                case FAILED_DISABLE_PROFILE:
                    msgRes = R.string.esim_switch_failed_disable_profile;
                    break;
                case FAILED_SE_WAKE:
                    msgRes = R.string.esim_switch_failed_se_wake;
                    break;
                default:
                    msgRes = R.string.esim_switch_failed;
                    break;
            }
            Toast.makeText(requireContext().getApplicationContext(),
                    msgRes, Toast.LENGTH_LONG).show();
        }

        private void launchEsimManager() {
            Intent intent = new Intent(EuiccManager.ACTION_MANAGE_EMBEDDED_SUBSCRIPTIONS);
            try {
                startActivity(intent);
            } catch (ActivityNotFoundException e) {
                Log.w(TAG, "No activity for ACTION_MANAGE_EMBEDDED_SUBSCRIPTIONS", e);
                Toast.makeText(requireContext().getApplicationContext(),
                        R.string.esim_manage_unavailable, Toast.LENGTH_SHORT).show();
            }
        }

        private void dismissDialog() {
            if (mConfirmDialog != null) {
                mConfirmDialog.dismiss();
                mConfirmDialog = null;
            }
        }
    }
}

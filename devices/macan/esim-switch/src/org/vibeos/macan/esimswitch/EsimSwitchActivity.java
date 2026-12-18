// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.esimswitch;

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

import androidx.activity.ComponentActivity;

/**
 * Settings > Network & internet > "SIM & eSIM settings" (matching stock TeleService
 * EsimSettingsActivity), rendered in the VibeOS v5 Compose design system. Lets the user
 * switch physical slot 1 (SIM 2) between physical SIM 2 and the built-in NXP SN220U eUICC
 * via IOplusEsim + TelephonyManager.setSimSlotMapping.
 */
public final class EsimSwitchActivity extends ComponentActivity {
    private static final String TAG = HalBinder.TAG;

    private final Handler mMain = new Handler(Looper.getMainLooper());
    private EsimSwitchController mController;
    private EsimSwitchUiStateHolder mUiHolder;

    private int mCurrentGpio = EsimSwitchContract.GPIO_ESIM;
    private long mLastClickElapsedMs = 0L;
    private boolean mResumed = false;
    private boolean mReceiverRegistered = false;

    private final ContentObserver mSettingObserver = new ContentObserver(mMain) {
        @Override
        public void onChange(boolean selfChange) {
            if (mResumed) {
                refreshAsync();
            }
        }
    };

    private final BroadcastReceiver mStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (mResumed) {
                refreshAsync();
            }
        }
    };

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

        mController = EsimSwitchController.get(this);
        EsimSwitchUiState initial = new EsimSwitchUiState(
                getString(R.string.esim_setting_title),
                /* switchSupported= */ true,
                /* esimActive= */ true,
                /* airplaneMode= */ false,
                /* busy= */ false,
                /* euiccReady= */ false,
                getString(R.string.esim_title),
                getString(R.string.esim_switch_summary),
                getString(R.string.esim_slot2_mode_title),
                getString(R.string.esim_slot2_mode_esim),
                getString(R.string.esim_manage_profiles_title),
                getString(R.string.esim_manage_profiles_summary),
                getString(R.string.esim_footer_description),
                /* confirmDialog= */ null);
        mUiHolder = new EsimSwitchUiStateHolder(initial);

        EsimSwitchComposeHost.attach(this, mUiHolder, new EsimSwitchUiCallbacks() {
            @Override
            public void onBack() {
                finish();
            }

            @Override
            public void onToggleEsim(boolean enableEsim) {
                onSwitchClicked(enableEsim);
            }

            @Override
            public void onManageProfiles() {
                launchEsimManager();
            }

            @Override
            public void onConfirmEnable() {
                mUiHolder.dismissConfirmDialog();
                startSwitch(EsimSwitchContract.GPIO_ESIM);
            }

            @Override
            public void onDismissDialog() {
                mUiHolder.dismissConfirmDialog();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mController == null) {
            return;
        }
        mResumed = true;
        getContentResolver().registerContentObserver(
                Settings.System.getUriFor(EsimSwitchContract.SETTING_ESIM_SWITCH_STATUS),
                false, mSettingObserver);
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
        filter.addAction(TelephonyManager.ACTION_SIM_SLOT_STATUS_CHANGED);
        registerReceiver(mStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        mReceiverRegistered = true;
        refreshAsync();
    }

    @Override
    protected void onPause() {
        mResumed = false;
        if (mController != null) {
            getContentResolver().unregisterContentObserver(mSettingObserver);
            if (mReceiverRegistered) {
                try {
                    unregisterReceiver(mStateReceiver);
                } catch (IllegalArgumentException ignored) {
                }
                mReceiverRegistered = false;
            }
        }
        if (mUiHolder != null) {
            mUiHolder.dismissConfirmDialog();
        }
        super.onPause();
    }

    private boolean isActivityAlive() {
        return !isFinishing() && !isDestroyed();
    }

    private void refreshAsync() {
        mController.post(() -> {
            int gpio = mController.resolveCurrentGpio();
            boolean supported = mController.isSwitchSupported();
            boolean airplane = mController.isAirplaneModeOn();
            boolean busy = mController.isBusy();
            boolean euiccReady = mController.isEuiccManagerEnabled();
            mMain.post(() -> {
                if (!isActivityAlive()) {
                    return;
                }
                mCurrentGpio = gpio;
                boolean esimOn = gpio == EsimSwitchContract.GPIO_ESIM;
                int summaryRes;
                if (busy) {
                    summaryRes = esimOn
                            ? R.string.sim_enabler_disabling : R.string.sim_enabler_enabling;
                } else if (airplane) {
                    summaryRes = R.string.esim_unavailable_airplane_mode;
                } else {
                    summaryRes = R.string.esim_switch_summary;
                }
                int modeRes = esimOn
                        ? R.string.esim_slot2_mode_esim : R.string.esim_slot2_mode_psim2;
                mUiHolder.updateSnapshot(
                        supported,
                        esimOn,
                        airplane,
                        busy,
                        euiccReady,
                        getString(summaryRes),
                        getString(modeRes));
            });
        });
    }

    private void onSwitchClicked(boolean enableEsim) {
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

        final Context appCtx = getApplicationContext();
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
                if (!isActivityAlive()) {
                    return;
                }
                handleGuardResult(guard, enableEsim);
            });
        });
    }

    private void handleGuardResult(EsimSwitchPolicy.GuardResult guard, boolean enableEsim) {
        switch (guard) {
            case BLOCKED_IN_CALL:
                Toast.makeText(getApplicationContext(),
                        R.string.sim_enabler_in_call, Toast.LENGTH_LONG).show();
                return;
            case BLOCKED_AIRPLANE_MODE:
                Toast.makeText(getApplicationContext(),
                        R.string.esim_unavailable_airplane_mode, Toast.LENGTH_SHORT).show();
                refreshAsync();
                return;
            case BLOCKED_NOT_SYSTEM_USER:
                Toast.makeText(getApplicationContext(),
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
                if (!isActivityAlive()) {
                    return;
                }
                int msgRes = variant == EsimSwitchPolicy.EnableDialogVariant.MIGRATION_TIP
                        ? R.string.dialog_slot2_unavailable_with_migration_tip
                        : R.string.dialog_slot2_unavailable;
                mUiHolder.showConfirmDialog(
                        getString(R.string.dialog_title_enable_sim),
                        getString(msgRes),
                        getString(R.string.esim_enable),
                        getString(R.string.cancel));
            });
        });
    }

    private void startSwitch(int targetGpio) {
        boolean enabling = targetGpio == EsimSwitchContract.GPIO_ESIM;
        mUiHolder.markSwitching(getString(
                enabling ? R.string.sim_enabler_enabling : R.string.sim_enabler_disabling));

        mController.switchToAsync(targetGpio, result -> mMain.post(() -> {
            if (!isActivityAlive()) {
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
        Toast.makeText(getApplicationContext(), msgRes, Toast.LENGTH_LONG).show();
    }

    private void launchEsimManager() {
        Intent intent = new Intent(EuiccManager.ACTION_MANAGE_EMBEDDED_SUBSCRIPTIONS);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Log.w(TAG, "No activity for ACTION_MANAGE_EMBEDDED_SUBSCRIPTIONS", e);
            Toast.makeText(getApplicationContext(),
                    R.string.esim_manage_unavailable, Toast.LENGTH_SHORT).show();
        }
    }
}

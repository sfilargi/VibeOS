// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nfcse;

import android.nfc.NfcAdapter;
import android.os.Bundle;
import android.os.SystemProperties;
import android.provider.Settings;
import android.se.omapi.Reader;
import android.se.omapi.SEService;
import android.util.Log;
import android.widget.Toast;

import androidx.activity.ComponentActivity;

import org.vibeos.macan.nfcse.core.HceAccessCardCodec;
import org.vibeos.macan.nfcse.core.MultiSeRouter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * Settings -> Connected devices -> Connection preferences -> "Secure element & card routing".
 *
 * Exposes W6.16 user controls in the VibeOS v5 design language (`RamsDesignSystem`):
 * - Multi-SE active payment location selector (HCE / Embedded SE / SIM1 / SIM2)
 * - HCE access-card region control toggle & reset
 * - NFC antenna area hint (upper rear, x=34mm, y=48mm on 68x146mm)
 * - Smart card switch status note (disabled on global EX01 / excluded DeepThinker + Wallet)
 * - Live NFC chip & OMAPI reader summary
 */
public final class NfcSeSettingsActivity extends ComponentActivity {
    private static final String SETTING_HCE_REGION_ENABLED = "vibeos_hce_accesscard_region_enabled";

    private NfcSeUiStateHolder mUiState;
    private volatile SEService mSeService;
    private volatile String mSeServiceError;
    private ExecutorService mOmapiExecutor;
    private ExecutorService mBgExecutor;
    private boolean mSuppressSwitchCallback;

    private static final class DiagnosticsSnapshot {
        final String chipName;
        final String antennaAreaValue;
        final String hceModeValue;
        final String omapiReadersValue;

        DiagnosticsSnapshot(String chipName, String antennaAreaValue,
                String hceModeValue, String omapiReadersValue) {
            this.chipName = chipName;
            this.antennaAreaValue = antennaAreaValue;
            this.hceModeValue = hceModeValue;
            this.omapiReadersValue = omapiReadersValue;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mBgExecutor = Executors.newSingleThreadExecutor();
        mUiState = new NfcSeUiStateHolder(new NfcSeUiState(
                getString(R.string.nfc_se_settings_title),
                getString(R.string.multise_section_title),
                getString(R.string.multise_section_summary),
                getString(R.string.multise_nfc_off_summary),
                false,
                Collections.emptyList(),
                MultiSeRouter.SE_HCE,
                getString(R.string.hce_region_title),
                getString(R.string.hce_region_summary),
                getString(R.string.hce_region_switch_label),
                true,
                getString(R.string.hce_reset_button),
                getString(R.string.antenna_hint_title),
                getString(R.string.antenna_hint_body),
                getString(R.string.smart_switch_title),
                getString(R.string.smart_switch_summary),
                getString(R.string.diagnostics_title),
                "unknown",
                "top (34 mm, 48 mm on 68 x 146 mm)",
                "0",
                "connecting..."
        ));

        NfcSeComposeHost.attach(this, mUiState, new NfcSeUiCallbacks() {
            @Override
            public void onBack() {
                finish();
            }

            @Override
            public void onSelectSe(String seToken) {
                handleSelectSe(seToken);
            }

            @Override
            public void onToggleHceRegion(boolean enabled) {
                handleToggleHceRegion(enabled);
            }

            @Override
            public void onResetHce() {
                resetHceTypeAConfigAsync(true);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        populateMultiSeOptions(false);
        boolean regionOn = Settings.Global.getInt(
                getContentResolver(), SETTING_HCE_REGION_ENABLED, 1) == 1
                && SystemProperties.getBoolean(HceAccessCardCodec.PROP_HCE_ACCESSCARD, true);
        mSuppressSwitchCallback = true;
        try {
            mUiState.updateHceRegionEnabled(regionOn);
        } finally {
            mSuppressSwitchCallback = false;
        }
        connectOmapiForStatus();
        refreshMultiSeAndStatusAsync();
    }

    @Override
    protected void onPause() {
        super.onPause();
        SEService se = mSeService;
        mSeService = null;
        if (se != null && se.isConnected()) {
            try {
                se.shutdown();
            } catch (IllegalStateException e) {
                Log.w(HalBinder.TAG, "SEService shutdown failed in onPause", e);
            }
        }
        if (mOmapiExecutor != null) {
            mOmapiExecutor.shutdownNow();
            mOmapiExecutor = null;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mBgExecutor != null) {
            mBgExecutor.shutdownNow();
            mBgExecutor = null;
        }
    }

    private void handleSelectSe(String se) {
        if (se == null || !mUiState.getState().getNfcEnabled()) {
            return;
        }
        if (se.equals(mUiState.getState().getActiveSe())) {
            return;
        }
        NfcSeApp app = NfcSeApp.get();
        if (app != null && app.getMultiSeController() != null) {
            app.getMultiSeController().selectActiveSeByUser(se);
        } else {
            Settings.Global.putInt(getContentResolver(),
                    MultiSeRouter.SETTING_MULTISE_ACTIVE_BY_USER, 1);
            Settings.Global.putString(getContentResolver(),
                    MultiSeRouter.SETTING_MULTISE_ACTIVE, se);
        }
        mUiState.updateActiveSe(se);
        Toast.makeText(this, getString(R.string.multise_applied_toast, displayName(se)),
                Toast.LENGTH_SHORT).show();
    }

    private void handleToggleHceRegion(boolean isChecked) {
        if (mSuppressSwitchCallback) {
            return;
        }
        Settings.Global.putInt(getContentResolver(),
                SETTING_HCE_REGION_ENABLED, isChecked ? 1 : 0);
        mUiState.updateHceRegionEnabled(isChecked);
        if (!isChecked) {
            resetHceTypeAConfigAsync(false);
        } else {
            updateStatusAsync();
        }
    }

    private void populateMultiSeOptions(boolean nfcOn) {
        String rawList = Settings.Global.getString(
                getContentResolver(), MultiSeRouter.SETTING_MULTISE_LIST);
        String active = Settings.Global.getString(
                getContentResolver(), MultiSeRouter.SETTING_MULTISE_ACTIVE);
        if (active == null || active.isEmpty()) {
            active = MultiSeRouter.SE_HCE;
        }
        List<String> items = MultiSeRouter.parseSeList(rawList);
        List<NfcSeOption> options = new ArrayList<>(items.size());
        for (String se : items) {
            options.add(new NfcSeOption(se, displayName(se)));
        }
        mUiState.updateMultiSe(nfcOn, options, active);
    }

    private void runBg(Runnable task) {
        ExecutorService exec = mBgExecutor;
        if (exec == null || exec.isShutdown()) {
            return;
        }
        try {
            exec.execute(task);
        } catch (RejectedExecutionException ignored) {
        }
    }

    private void refreshMultiSeAndStatusAsync() {
        runBg(() -> {
            NfcAdapter adapter = NfcAdapter.getDefaultAdapter(this);
            boolean nfcOn = adapter != null && adapter.isEnabled();
            NfcSeApp app = NfcSeApp.get();
            if (nfcOn && app != null && app.getMultiSeController() != null) {
                app.getMultiSeController().refreshSupportedSeList(adapter);
            }
            DiagnosticsSnapshot snapshot = buildDiagnosticsSnapshot();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                populateMultiSeOptions(nfcOn);
                applyDiagnostics(snapshot);
            });
        });
    }

    private void resetHceTypeAConfigAsync(boolean showToast) {
        runBg(() -> {
            NfcSeApp app = NfcSeApp.get();
            if (app != null && app.getAdapterService() != null) {
                app.getAdapterService().setHceTypeAConfig(false, null, null, null);
            }
            Settings.Global.putInt(getContentResolver(), HceAccessCardCodec.SETTING_MODE, 0);
            Settings.Global.putString(getContentResolver(), HceAccessCardCodec.SETTING_ATQA, "");
            Settings.Global.putString(getContentResolver(), HceAccessCardCodec.SETTING_SAK, "");
            Settings.Global.putString(getContentResolver(), HceAccessCardCodec.SETTING_UID, "");
            DiagnosticsSnapshot snapshot = buildDiagnosticsSnapshot();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                applyDiagnostics(snapshot);
                if (showToast) {
                    Toast.makeText(this, R.string.hce_reset_done, Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void connectOmapiForStatus() {
        if (mOmapiExecutor != null) {
            mOmapiExecutor.shutdownNow();
        }
        mSeServiceError = null;
        mOmapiExecutor = Executors.newSingleThreadExecutor();
        try {
            mSeService = new SEService(this, mOmapiExecutor, this::updateStatusAsync);
        } catch (SecurityException e) {
            Log.e(HalBinder.TAG, "SEService bind permission denied", e);
            mSeServiceError = "error: " + e.getClass().getSimpleName();
        } catch (IllegalStateException e) {
            Log.e(HalBinder.TAG, "SEService bind failed", e);
            mSeServiceError = "error: " + e.getClass().getSimpleName();
        }
    }

    private void updateStatusAsync() {
        runBg(() -> {
            DiagnosticsSnapshot snapshot = buildDiagnosticsSnapshot();
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    applyDiagnostics(snapshot);
                }
            });
        });
    }

    private void applyDiagnostics(DiagnosticsSnapshot snapshot) {
        mUiState.updateDiagnostics(
                snapshot.chipName,
                snapshot.antennaAreaValue,
                snapshot.hceModeValue,
                snapshot.omapiReadersValue);
    }

    private DiagnosticsSnapshot buildDiagnosticsSnapshot() {
        NfcSeApp app = NfcSeApp.get();
        String chip = (app != null && app.getOplusNfcHal() != null)
                ? app.getOplusNfcHal().getChipVersionName()
                : SystemProperties.get("persist.sys.nfc.chip_name", "unknown");
        String antennaArea = SystemProperties.get("persist.sys.oplus.nfc.antenna_area", "top")
                + " (34 mm, 48 mm on 68 x 146 mm)";
        String hceMode = String.valueOf(Settings.Global.getInt(
                getContentResolver(), HceAccessCardCodec.SETTING_MODE, 0));

        StringBuilder readersSb = new StringBuilder();
        SEService se = mSeService;
        if (se != null && se.isConnected()) {
            try {
                Reader[] readers = se.getReaders();
                if (readers.length == 0) {
                    readersSb.append("none");
                } else {
                    for (int i = 0; i < readers.length; i++) {
                        if (i > 0) readersSb.append(", ");
                        readersSb.append(readers[i].getName())
                                .append(readers[i].isSecureElementPresent()
                                        ? " (present)" : " (absent)");
                    }
                }
            } catch (SecurityException e) {
                Log.e(HalBinder.TAG, "SEService.getReaders permission denied", e);
                readersSb.append("permission denied");
            } catch (IllegalStateException e) {
                Log.e(HalBinder.TAG, "SEService.getReaders failed", e);
                readersSb.append("unavailable");
            }
        } else if (mSeServiceError != null) {
            readersSb.append(mSeServiceError);
        } else {
            readersSb.append("connecting...");
        }
        return new DiagnosticsSnapshot(chip, antennaArea, hceMode, readersSb.toString());
    }

    private String displayName(String token) {
        if (MultiSeRouter.SE_HCE.equals(token)) {
            return getString(R.string.se_name_hce);
        }
        if (MultiSeRouter.SE_ESE.equals(token)) {
            return getString(R.string.se_name_ese);
        }
        if (MultiSeRouter.SE_SIM1.equals(token)) {
            return getString(R.string.se_name_sim1);
        }
        if (MultiSeRouter.SE_SIM2.equals(token)) {
            return getString(R.string.se_name_sim2);
        }
        return token;
    }
}

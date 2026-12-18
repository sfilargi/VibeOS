// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.widget.Toast;

import androidx.activity.ComponentActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * Settings screen injected under Settings > Network & internet for 5G/NR (W1.13)
 * and Dual-SIM (W1.14) controls matching stock OxygenOS keys, defaults, and strings,
 * rendered in the VibeOS v5 Compose design system.
 */
public final class NrDualSimSettingsActivity extends ComponentActivity
        implements NrDualSimController.StateListener {

    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final Runnable mRefreshRunnable = this::requestRefresh;
    private final NrDualSimStateHolder mStateHolder = new NrDualSimStateHolder();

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
        NrDualSimActivityHost.attach(
                this,
                mStateHolder,
                this::finish,
                mode -> {
                    NrDualSimController c = NrDualSimApp.getController();
                    if (c != null) {
                        c.setUserNrModeChoice(mode);
                    }
                },
                enabled -> {
                    NrDualSimController c = NrDualSimApp.getController();
                    if (c != null) {
                        c.setUserSmart5gEnabled(enabled);
                    }
                },
                (slot, enabled) -> {
                    NrDualSimController c = NrDualSimApp.getController();
                    if (c != null) {
                        c.setUserVoNrEnabled(slot, enabled);
                    }
                },
                enabled -> {
                    NrDualSimController c = NrDualSimApp.getController();
                    if (c != null) {
                        c.setUserSmartDdsEnabled(enabled);
                    }
                },
                enabled -> {
                    NrDualSimController c = NrDualSimApp.getController();
                    if (c != null) {
                        c.setUserTempDdsEnabled(enabled);
                    }
                });
    }

    @Override
    protected void onStart() {
        super.onStart();
        NrDualSimController c = NrDualSimApp.getController();
        if (c != null) {
            c.addListener(this);
        }
        requestRefresh();
    }

    @Override
    protected void onStop() {
        mMainHandler.removeCallbacks(mRefreshRunnable);
        NrDualSimController c = NrDualSimApp.getController();
        if (c != null) {
            c.removeListener(this);
        }
        super.onStop();
    }

    @Override
    public void onStateChanged() {
        // Invoked on the controller worker thread; never touch activity state directly here.
        mMainHandler.removeCallbacks(mRefreshRunnable);
        mMainHandler.post(mRefreshRunnable);
    }

    private void requestRefresh() {
        NrDualSimController c = NrDualSimApp.getController();
        if (c == null || isDestroyed() || isFinishing()) {
            return;
        }
        c.requestSnapshot(this::applySnapshot);
    }

    private void applySnapshot(NrDualSimController.UiSnapshot s) {
        if (s == null || isDestroyed() || isFinishing()) {
            return;
        }
        mStateHolder.update(toUiState(s));
    }

    static NrDualSimUiState toUiState(NrDualSimController.UiSnapshot s) {
        int selectedMode = (s.userAutoMode == NrModePolicy.AUTO_MODE_ON
                || !NrModePolicy.isConcreteMode(s.userNrMode))
                ? NrModePolicy.MODE_AUTO
                : NrModePolicy.toHalMode(s.userNrMode);

        List<NrDualSimSlotUiState> slots = new ArrayList<>(NrDualSimContract.SLOT_COUNT);
        for (int slot = 0; slot < NrDualSimContract.SLOT_COUNT; slot++) {
            NrDualSimController.SlotSnapshot sl = s.slots[slot];
            slots.add(new NrDualSimSlotUiState(
                    slot,
                    sl.displayName != null ? sl.displayName : ("SIM " + (slot + 1)),
                    sl.active && sl.vonrVisible,
                    sl.vonrEnabled));
        }

        String msimText = (s.msimSubModeString != null && !s.msimSubModeString.isEmpty())
                ? s.msimSubModeString
                : NrDualSimUiState.DEFAULT_MSIM_STATUS;

        return new NrDualSimUiState(
                selectedMode,
                s.smart5gVisible,
                s.smart5gEnabled,
                slots,
                s.activeSubCount >= 2,
                s.smartDdsEnabled,
                s.tempDdsEnabled,
                s.dualDataCapable,
                s.dualPsActive,
                msimText);
    }
}

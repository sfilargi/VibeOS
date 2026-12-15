// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Receives exact modem DSDA / MSIM sub-mode state forwarded by {@code VibeOSRfExposure}
 * over the protected broadcast {@link NrDualSimContract#ACTION_MSIM_SUB_MODE_CHANGED},
 * guarded by the signature permission {@link NrDualSimContract#PERMISSION_MSIM_SUB_MODE}.
 */
public final class MsimSubModeReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null
                || !NrDualSimContract.ACTION_MSIM_SUB_MODE_CHANGED.equals(intent.getAction())) {
            return;
        }
        NrDualSimController controller = NrDualSimApp.getController();
        if (controller == null) {
            Log.w(HalBinder.TAG, "MsimSubMode broadcast ignored: controller not initialized");
            return;
        }
        int slot = intent.getIntExtra(NrDualSimContract.EXTRA_SLOT, -1);
        int msimSubMode = intent.getIntExtra(NrDualSimContract.EXTRA_MSIM_SUB_MODE,
                DualSimPolicy.MSIM_SUB_MODE_INVALID_STOCK);
        int dsdaTxMode = intent.getIntExtra(NrDualSimContract.EXTRA_DSDA_TX_MODE,
                DualSimPolicy.DSDA_TX_MODE_INVALID_STOCK);
        int indicationType = intent.getIntExtra(NrDualSimContract.EXTRA_INDICATION_TYPE, -1);
        String source = intent.getStringExtra(NrDualSimContract.EXTRA_SOURCE);
        long timestampMs = intent.getLongExtra(NrDualSimContract.EXTRA_TIMESTAMP_MS, 0L);

        controller.onForwardedMsimSubMode(
                slot, msimSubMode, dsdaTxMode, indicationType, source, timestampMs);
    }
}

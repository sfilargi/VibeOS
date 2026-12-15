// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.rfexposure;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Receives startup / refresh requests from {@code VibeOSMacanNrDualSim} for the modem's
 * current DSDA / MSIM sub-mode state. Guarded by the signature permission
 * {@link MsimSubModeForwarder#PERMISSION_MSIM_SUB_MODE} and declared as a
 * {@code <protected-broadcast>}.
 */
public final class MsimSubModeRequestReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null
                || !MsimSubModeForwarder.ACTION_REQUEST_MSIM_SUB_MODE.equals(intent.getAction())) {
            return;
        }
        CellularSarController controller = RfExposureApp.getController();
        if (controller == null) {
            Log.w(SubsysHal.TAG, "msim request ignored: controller not started");
            return;
        }
        boolean refresh = intent.getBooleanExtra(MsimSubModeForwarder.EXTRA_REFRESH, true);
        controller.requestMsimSubModeState(refresh);
    }
}

// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.esimswitch;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Syncs Settings.System.esim_switch_status with the hardware GPIO state restored by
 * vendor.oplus.hardware.esim@1.0-service and reconciles modem slot mapping if it disagrees,
 * matching stock OplusEsimController.checkEsimStateWithModem().
 */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)) {
            Log.i(HalBinder.TAG, "Received " + action + "; scheduling eSIM GPIO reconciliation");
            EsimSwitchController.get(context).reconcileAtBootAsync();
        }
    }
}

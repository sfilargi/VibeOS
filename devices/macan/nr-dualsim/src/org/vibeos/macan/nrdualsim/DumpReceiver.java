// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * DUMP-permissioned diagnostic receiver for on-phone verification:
 * {@code adb shell am broadcast -a org.vibeos.macan.nrdualsim.DUMP -n org.vibeos.macan.nrdualsim/.DumpReceiver}
 */
public final class DumpReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        NrDualSimController controller = NrDualSimApp.getController();
        if (controller == null) {
            String dump = "VibeOSMacanNrDualSim: controller not initialized\n";
            Log.i(HalBinder.TAG, dump);
            setResultData(dump);
            return;
        }
        PendingResult pending = goAsync();
        controller.requestDumpStatus(dump -> {
            try {
                Log.i(HalBinder.TAG, dump);
                pending.setResultData(dump);
            } finally {
                pending.finish();
            }
        });
    }
}

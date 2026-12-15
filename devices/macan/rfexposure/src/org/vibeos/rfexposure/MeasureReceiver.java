// SPDX-License-Identifier: Apache-2.0
package org.vibeos.rfexposure;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Diagnostic measurement / dump trigger:
 * {@code adb shell am broadcast -a org.vibeos.rfexposure.MEASURE -n org.vibeos.rfexposure/.MeasureReceiver}.
 */
public final class MeasureReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        CellularSarController controller = RfExposureApp.getController();
        if (controller == null) {
            Log.w(SubsysHal.TAG, "measure: controller not started");
            return;
        }
        PendingResult result = goAsync();
        new Thread(() -> {
            try {
                String summary = controller.measure("broadcast");
                result.setResultData(summary);
            } finally {
                result.finish();
            }
        }, "rfexposure-measure").start();
    }
}

// SPDX-License-Identifier: Apache-2.0
package org.vibeos.rfexposure;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Runs one read-only measurement off the main thread. */
public final class MeasureReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        PendingResult result = goAsync();
        new Thread(() -> {
            try {
                Measurement.run("broadcast");
            } finally {
                result.finish();
            }
        }, "rfexposure-measure").start();
    }
}

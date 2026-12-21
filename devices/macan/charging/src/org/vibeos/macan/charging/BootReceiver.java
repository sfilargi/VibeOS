// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Restores the hardware OTG switch from the Global setting at BOOT_COMPLETED. */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            return;
        }
        Charging ch = Charging.get();
        if (ch == null) {
            return;
        }
        PendingResult pending = goAsync();
        ch.post(() -> {
            try {
                Otg.setOtgRealState(ch.context);
            } finally {
                pending.finish();
            }
        });
    }
}

// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * BOOT_COMPLETED: what stock does at this point in other components. EapConfigReceiver
 * turns bypass charging off (kernel and switch); Settings' BootCompletedService restores
 * OTG from the Global setting (setOtgRealState), the only restore, as the kernel starts at 0.
 */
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
                ch.bypass.boot();
                Otg.setOtgRealState(ch.context);
            } finally {
                pending.finish();
            }
        });
    }
}

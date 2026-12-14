// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * *#*#588#*#* (stock BatterySecretCodeReceiver): the battery information page, only on
 * eco-design devices (getChgConfig(8) is "1").
 */
public final class SecretCodeReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Charging ch = Charging.get();
        if (ch == null) {
            return;
        }
        PendingResult pending = goAsync();
        ch.post(() -> {
            try {
                if (ch.protection.eco()) {
                    context.startActivity(new Intent(context, BatteryInfoActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
            } finally {
                pending.finish();
            }
        });
    }
}

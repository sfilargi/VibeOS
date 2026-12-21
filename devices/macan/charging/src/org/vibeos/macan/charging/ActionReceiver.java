// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Private alarm receiver for the 10-minute OTG idle auto-off timer. */
public final class ActionReceiver extends BroadcastReceiver {
    private static final String P = "org.vibeos.macan.charging.action.";
    static final String OTG_AUTO_OFF = P + "OTG_AUTO_OFF";

    static Intent intent(Context c, String action) {
        return new Intent(action).setClass(c, ActionReceiver.class);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        Charging ch = Charging.get();
        String action = intent.getAction();
        if (ch == null || action == null) {
            Log.w(ChargerHal.TAG, "action " + action + " without a running service");
            return;
        }
        PendingResult pending = goAsync();
        ch.post(() -> {
            try {
                ch.onAction(action);
            } finally {
                pending.finish();
            }
        });
    }
}

// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Notification actions and alarms. Not exported: only our own PendingIntents reach it.
 * Stock uses oplus.intent.action.* broadcasts to its own package for the same purposes.
 */
public final class ActionReceiver extends BroadcastReceiver {
    private static final String P = "org.vibeos.macan.charging.action.";
    /** "Charge normally this time" (stock smartchargeprotection.end). */
    static final String SMART_END = P + "SMART_END";
    /** Smart charging window alarms (stock chargeprotection.start / .end). */
    static final String SMART_START_ALARM = P + "SMART_START_ALARM";
    static final String SMART_END_ALARM = P + "SMART_END_ALARM";
    /** "Charge to full" (stock regularchargeprotection.chargefull). */
    static final String LIMIT_CHARGE_FULL = P + "LIMIT_CHARGE_FULL";
    /** "Don't show this again" (stock smartcharge.guide.nomore). */
    static final String RAPID_GUIDE_NOMORE = P + "RAPID_GUIDE_NOMORE";
    /** "Turn off" in notification 100 (stock bypass_charge_close). */
    static final String BYPASS_CLOSE = P + "BYPASS_CLOSE";
    /** "Turn off now" in notification 12 (stock ACTION_THERMAL_NOTIFY_FIRST). */
    static final String THERMAL_NOTIFY_FIRST = P + "THERMAL_NOTIFY_FIRST";
    /** "Turn off now" in notification 10 (stock TorchManagerService flashlight_close). */
    static final String TORCH_CLOSE_NOW = P + "TORCH_CLOSE_NOW";
    /** The OTG idle alarm (stock SystemUI OtgHelper). */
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
        Log.i(ChargerHal.TAG, "action " + action.substring(P.length()));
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

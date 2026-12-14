// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Handles exact-alarm expirations (12 h auto-off) and notification actions ("Turn off" / tap)
 * for waterproof pouch mode, rain touch mode, and underwater mode.
 */
public final class TouchActionReceiver extends BroadcastReceiver {
    static final String ACTION_BAG_OFF = "org.vibeos.macan.touch.ACTION_BAG_OFF";
    static final String ACTION_RAINSTORM_OFF = "org.vibeos.macan.touch.ACTION_RAINSTORM_OFF";
    static final String ACTION_UNDERWATER_MASTER_OFF =
            "org.vibeos.macan.touch.ACTION_UNDERWATER_MASTER_OFF";
    static final String ACTION_UNDERWATER_STATUS_OFF =
            "org.vibeos.macan.touch.ACTION_UNDERWATER_STATUS_OFF";
    static final String ACTION_OPEN_TOUCH_MODES = "org.vibeos.macan.touch.ACTION_OPEN_TOUCH_MODES";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) {
            return;
        }
        String action = intent.getAction();
        Log.i(TouchHal.TAG, "touch action: " + action);
        TouchModes modes = TouchModes.get();
        if (ACTION_OPEN_TOUCH_MODES.equals(action)) {
            if (!TouchModes.ENABLE_SMART_TOUCH && !TouchModes.ENABLE_RAINSTORM
                    && !TouchModes.ENABLE_UNDERWATER_MASTER) {
                return;
            }
            Intent open = new Intent(context, TouchModesActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(open);
            return;
        }
        if (modes == null) {
            return;
        }
        if (ACTION_BAG_OFF.equals(action) && TouchModes.ENABLE_SMART_TOUCH) {
            modes.post(modes::closeSmartTouchBag);
        } else if (ACTION_RAINSTORM_OFF.equals(action) && TouchModes.ENABLE_RAINSTORM) {
            modes.post(modes::closeRainstorm);
        } else if (ACTION_UNDERWATER_MASTER_OFF.equals(action)
                && TouchModes.ENABLE_UNDERWATER_MASTER) {
            modes.post(modes::closeUnderwaterMaster);
        } else if (ACTION_UNDERWATER_STATUS_OFF.equals(action)) {
            modes.post(modes::closeUnderwaterStatus);
        }
    }
}

// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.callvoice;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Ensures the Clear Voice controller is started at direct-boot and full boot. */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        CallVoiceApp.startControllerIfSystemUser(context);
    }
}

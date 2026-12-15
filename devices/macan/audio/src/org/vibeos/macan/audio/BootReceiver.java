// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Ensures AudioController is started at earliest direct-boot and full-boot milestones. */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        AudioApp.startControllerIfSystemUser(context);
    }
}

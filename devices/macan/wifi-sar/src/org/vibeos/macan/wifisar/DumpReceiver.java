// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.macan.wifisar;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Shell-accessible diagnostic dump receiver (protected by {@code android.permission.DUMP}).
 *
 * <p>Trigger via:
 * {@code adb shell am broadcast -a org.vibeos.macan.wifisar.DUMP -n org.vibeos.macan.wifisar/.DumpReceiver}
 */
public final class DumpReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        WifiSarController controller = WifiSarApp.getController();
        if (controller == null) {
            setResultData("controller not started");
            return;
        }
        setResultData(controller.dumpState());
    }
}

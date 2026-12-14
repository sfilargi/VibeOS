// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.macan.wifisar;

import android.app.Application;
import android.util.Log;

/**
 * Persistent direct-boot-aware application hosting the macan Wi-Fi SAR v2 controller.
 */
public final class WifiSarApp extends Application {
    private static final String TAG = "VibeOSWifiSar";

    private static volatile WifiSarController sController;

    @Override
    public void onCreate() {
        super.onCreate();
        Log.i(TAG, "starting Wi-Fi SAR v2 controller");
        WifiSarController controller = new WifiSarController(this);
        sController = controller;
        controller.start();
    }

    public static WifiSarController getController() {
        return sController;
    }
}

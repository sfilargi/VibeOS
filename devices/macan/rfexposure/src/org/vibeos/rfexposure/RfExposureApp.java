// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.rfexposure;

import android.app.Application;
import android.os.UserHandle;
import android.util.Log;

/**
 * Persistent direct-boot-aware application hosting the macan cellular SAR controller.
 */
public final class RfExposureApp extends Application {
    private static final String TAG = SubsysHal.TAG;

    private static volatile CellularSarController sController;

    @Override
    public void onCreate() {
        super.onCreate();
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) {
            return;
        }
        Log.i(TAG, "starting cellular SAR controller");
        CellularSarController controller = new CellularSarController(this);
        sController = controller;
        controller.start();
    }

    static CellularSarController getController() {
        return sController;
    }
}

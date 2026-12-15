// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

import android.app.Application;

/**
 * Persistent direct-boot-aware system application hosting {@link NrDualSimController}
 * so HAL callbacks and telephony listeners stay live from early boot.
 */
public final class NrDualSimApp extends Application {
    private static NrDualSimController sController;

    @Override
    public void onCreate() {
        super.onCreate();
        sController = new NrDualSimController(this);
        sController.start();
    }

    static NrDualSimController getController() {
        return sController;
    }
}

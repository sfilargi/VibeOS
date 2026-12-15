// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

import android.app.Application;
import android.os.UserHandle;

/**
 * Persistent direct-boot-aware system application hosting {@link NrDualSimController}
 * so HAL callbacks and telephony listeners stay live from early boot on user 0.
 */
public final class NrDualSimApp extends Application {
    private static NrDualSimController sController;

    @Override
    public void onCreate() {
        super.onCreate();
        if (UserHandle.myUserId() == UserHandle.USER_SYSTEM) {
            sController = new NrDualSimController(this);
            sController.start();
        }
    }

    static NrDualSimController getController() {
        return sController;
    }
}

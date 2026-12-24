// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.app.Application;
import android.os.UserHandle;
import android.util.Log;

/**
 * Persistent thin hardware shim for macan touch and panel DDIC seed registers.
 * Runs in user 0 only so secondary users never race on IOplusTouch / IDisplayPanelFeature.
 */
public final class TouchApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) {
            Log.i(TouchHal.TAG, "user " + UserHandle.myUserId()
                    + ": touch HAL shim runs for user 0 only");
            return;
        }
        new TapToWake(this).start();
        new PickupToWake(this).start();
        new PanelSeed(this).start();
    }
}

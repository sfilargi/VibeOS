// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.app.Application;
import android.os.UserHandle;
import android.util.Log;

/**
 * Persistent process; the work is in {@link TapToWake}, {@link LiftToWake}, {@link PalmToSleep},
 * {@link PanelSeed} and {@link TouchModes}. Hardware controllers run in user 0 only so secondary
 * users never spawn a second daemon racing on touch HAL nodes or registering duplicate sensors.
 */
public final class TouchApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) {
            Log.i(TouchHal.TAG, "user " + UserHandle.myUserId()
                    + ": touch daemon runs for user 0 only");
            return;
        }
        new TapToWake(this).start();
        LiftToWake.init(this);
        new PalmToSleep(this).start();
        new PanelSeed(this).start();
        TouchModes.init(this);
    }
}

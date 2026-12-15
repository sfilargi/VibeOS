// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.app.Application;

/**
 * Persistent process; the work is in {@link TapToWake}, {@link LiftToWake}, {@link PalmToSleep},
 * {@link PanelSeed} and {@link TouchModes}.
 */
public final class TouchApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        new TapToWake(this).start();
        LiftToWake.init(this);
        new PalmToSleep(this).start();
        new PanelSeed(this).start();
        TouchModes.init(this);
    }
}

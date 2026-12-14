// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio;

import android.app.Application;

/** Persistent system application hosting the macan audio parameter and policy controller. */
public final class AudioApp extends Application {
    private static AudioController sController;

    @Override
    public void onCreate() {
        super.onCreate();
        ensureController(this).start();
    }

    static synchronized AudioController ensureController(android.content.Context context) {
        if (sController == null) {
            sController = new AudioController(context);
        }
        return sController;
    }
}

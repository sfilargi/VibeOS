// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio;

import android.app.Application;
import android.os.UserHandle;

/** Persistent system application hosting the macan audio parameter and policy controller. */
public final class AudioApp extends Application {
    private static AudioController sController;

    @Override
    public void onCreate() {
        super.onCreate();
        startControllerIfSystemUser(this);
    }

    static void startControllerIfSystemUser(android.content.Context context) {
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) {
            return;
        }
        ensureController(context).start();
    }

    static synchronized AudioController ensureController(android.content.Context context) {
        if (sController == null) {
            sController = new AudioController(context);
        }
        return sController;
    }
}

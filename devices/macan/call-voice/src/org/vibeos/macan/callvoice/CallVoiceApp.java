// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.callvoice;

import android.app.Application;
import android.content.Context;
import android.os.UserHandle;

/**
 * Persistent system application hosting the macan Clear Voice (W1.5) controller.
 *
 * Guards controller startup to {@link UserHandle#USER_SYSTEM} so secondary users do not
 * spawn duplicate HAL controllers while Settings UI and Quick Settings tile remain usable
 * for all users.
 */
public final class CallVoiceApp extends Application {
    private static CallVoiceController sController;

    @Override
    public void onCreate() {
        super.onCreate();
        startControllerIfSystemUser(this);
    }

    static void startControllerIfSystemUser(Context context) {
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) {
            return;
        }
        ensureController(context).start();
    }

    static synchronized CallVoiceController ensureController(Context context) {
        if (sController == null) {
            sController = new CallVoiceController(context);
        }
        return sController;
    }
}

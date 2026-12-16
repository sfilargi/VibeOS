// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.pluskey;

import android.app.Application;
import android.os.UserHandle;

/**
 * Persistent process: PhoneWindowManager sends the key's gestures to a registered receiver
 * in the system user. Secondary-user UI launches of PlusKeySettingsActivity skip starting
 * a duplicate controller.
 */
public final class PlusKeyApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        if (UserHandle.myUserId() == UserHandle.USER_SYSTEM) {
            new ActionKeyController(this).start();
        }
    }
}

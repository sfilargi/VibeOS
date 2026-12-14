// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.app.Application;
import android.os.UserHandle;
import android.util.Log;

/**
 * Persistent and direct-boot aware, like stock's com.oplus.battery, so the charging
 * features run from early boot. Stock does all of this for user 0 only; so do we.
 */
public final class ChargingApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        if (UserHandle.myUserId() != 0) {
            Log.i(ChargerHal.TAG, "user " + UserHandle.myUserId() + ": charging service runs for user 0 only");
            return;
        }
        Charging.start(this);
    }
}

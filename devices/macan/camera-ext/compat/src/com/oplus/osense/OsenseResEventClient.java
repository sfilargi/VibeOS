// SPDX-License-Identifier: Apache-2.0
package com.oplus.osense;

import android.os.Bundle;

import com.oplus.osense.eventinfo.EventConfig;
import com.oplus.osense.eventinfo.OsenseEventCallback;

/**
 * Clean-room VibeOS no-op shim for stock oplus-framework {@code OsenseResEventClient}.
 * Returns {@code -1} on callback registration/unregistration, matching stock's return
 * value when the {@code osensemanager} binder service is unavailable.
 */
public class OsenseResEventClient {
    private static volatile OsenseResEventClient sInstance;

    private OsenseResEventClient() {}

    public static OsenseResEventClient getInstance() {
        if (sInstance == null) {
            synchronized (OsenseResEventClient.class) {
                if (sInstance == null) {
                    sInstance = new OsenseResEventClient();
                }
            }
        }
        return sInstance;
    }

    public int registerEventCallback(OsenseEventCallback callback, EventConfig eventConfig) {
        return -1;
    }

    public int unregisterEventCallback(OsenseEventCallback callback) {
        return -1;
    }

    public int unregisterEventCallbackWithConfig(
            OsenseEventCallback callback, EventConfig eventConfig) {
        return -1;
    }

    public void requestSceneAction(Bundle bundle) {}
}

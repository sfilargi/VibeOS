// SPDX-License-Identifier: Apache-2.0
package com.oplus.osense;

import android.os.Bundle;

import java.util.HashMap;

/**
 * Clean-room VibeOS no-op shim for stock oplus-framework {@code OsenseResClient}.
 * OnePlus's osense resource manager is absent on VibeOS; the CameraUnit SDK uses
 * this only for optional thread/resource priority hints.
 */
public class OsenseResClient {
    private static final HashMap<String, OsenseResClient> sClients = new HashMap<>();

    protected OsenseResClient(Class<?> cls) {}

    public static OsenseResClient get(Class<?> cls) {
        if (cls == null) {
            return null;
        }
        String name = cls.getSimpleName();
        synchronized (sClients) {
            OsenseResClient client = sClients.get(name);
            if (client == null) {
                client = new OsenseResClient(cls);
                sClients.put(name, client);
            }
            return client;
        }
    }

    public void reportKeyThread(
            String threadName, int tid, int supportedEventId, Bundle extra) {}

    public void removeKeyThread(int tid, Bundle extra) {}

    public void removeKeyThread(String threadName, Bundle extra) {}

    public void requestSysResource(int eventId, Bundle extra) {}

    public void releaseSysResource(int eventId) {}

    public long[][][] osenseGetPerfLimit() {
        return null;
    }
}

// SPDX-License-Identifier: Apache-2.0
// Part of vibeos-oplus-compat: stand-ins for OnePlus framework classes that the
// ported QTI IMS app (devices/macan/ports.txt) links against. See ../../../../README.
package com.oplus.nec;

import android.content.Context;
import android.os.Bundle;

/** Stock: reports network events to OnePlus's diagnostics. VibeOS has no such service. */
public class OplusNecManager {
    private static OplusNecManager sInstance;

    private OplusNecManager() {}

    public static synchronized OplusNecManager getInstance(Context context) {
        if (sInstance == null) {
            sInstance = new OplusNecManager();
        }
        return sInstance;
    }

    public void broadcastNecEvent(int slotId, int event, Bundle data) {}
}

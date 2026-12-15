// SPDX-License-Identifier: Apache-2.0
package com.oplus.osense.eventinfo;

import android.os.Binder;

/**
 * Clean-room VibeOS shim for stock oplus-framework {@code OsenseEventCallback}.
 * Subclassed by {@code CameraPerformance$1} in {@code com.oplus.camera.unit.sdk.jar}.
 */
public class OsenseEventCallback extends Binder {
    public OsenseEventCallback() {}

    public void onEventSceneChanged(OsenseEventResult eventResult) {}

    public void onTerminateStateChanged(int pid, int uid, boolean isRegister) {}

    public void onRequestTerminate(int pid, String reason) {}

    public void onProcessTerminate(String reason) {}
}

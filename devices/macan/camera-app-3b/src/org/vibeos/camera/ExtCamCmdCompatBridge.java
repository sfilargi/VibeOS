// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera;

import android.content.Context;
import android.hardware.camera2.IOplusCameraManager;
import android.hardware.camera2.OplusCameraManager;

/**
 * Lazily-loaded compat bridge isolating all bytecode references to
 * {@code vibeos-oplus-camera-compat.jar} ({@link OplusCameraManager} and
 * {@link IOplusCameraManager.Cmd}) from {@link ExtCamCmdDispatcher}.
 *
 * <p>When {@code com.oplus.camera.unit.sdk} is absent, this class is only touched inside
 * {@link ExtCamCmdDispatcher}'s {@code catch (LinkageError)} block so the app falls back
 * to {@link PlainCamera2Engine} without crashing.
 */
final class ExtCamCmdCompatBridge {
    private ExtCamCmdCompatBridge() {}

    static void send(Context appContext, int cmdOrdinal, int[] payload) {
        IOplusCameraManager.Cmd[] values = IOplusCameraManager.Cmd.values();
        if (cmdOrdinal < 0 || cmdOrdinal >= values.length) {
            return;
        }
        OplusCameraManager.getInstance()
                .sendOplusExtCamCmd(appContext, values[cmdOrdinal], payload);
    }
}

// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera;

import android.content.Context;
import android.util.Log;

import org.vibeos.camera.core.CameraServiceLifecycle;

/**
 * Factory creating the stock {@code com.oplus.camera.unit.sdk} engine
 * ({@link OplusCameraUnitEngine}). No plain Camera2 fallback exists: if the SDK is missing
 * or fails to load, the real error is logged under {@code VibeOSCamera} and surfaced to the UI.
 */
public final class CameraEngineFactory {
    private static final String TAG = "VibeOSCamera";

    private CameraEngineFactory() {}

    public static CameraEngine create(
            Context context, ExtCamCmdDispatcher extCamCmd, CameraEngine.Listener listener) {
        try {
            Class.forName("com.oplus.ocs.camera.CameraUnitImpl");
            return new OplusCameraUnitEngine(context, extCamCmd, listener);
        } catch (Throwable t) {
            Log.e(TAG, "com.oplus.camera.unit.sdk unavailable", t);
            if (listener != null) {
                listener.onSessionError(
                        CameraServiceLifecycle.ERROR_SDK_UNAVAILABLE,
                        "Camera SDK unavailable",
                        false);
            }
            return null;
        }
    }
}

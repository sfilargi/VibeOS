// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera;

import android.content.Context;
import android.util.Log;

/**
 * Guarded factory that instantiates {@link OplusCameraUnitEngine} when stock
 * {@code com.oplus.camera.unit.sdk.jar} is present on the classpath, and transparently
 * returns {@link PlainCamera2Engine} if loading the SDK fails with any {@link Throwable}.
 */
public final class CameraEngineFactory {
    private static final String TAG = "VibeOSCamFactory";

    private CameraEngineFactory() {}

    public static CameraEngine createPreferred(
            Context context, ExtCamCmdDispatcher extCamCmd, CameraEngine.Listener listener) {
        try {
            Class.forName("com.oplus.ocs.camera.CameraUnitImpl");
            return new OplusCameraUnitEngine(context, extCamCmd, listener);
        } catch (Throwable t) {
            Log.w(TAG, "com.oplus.camera.unit.sdk unavailable; using plain Camera2 fallback", t);
            return new PlainCamera2Engine(context, listener);
        }
    }

    public static CameraEngine createFallback(Context context, CameraEngine.Listener listener) {
        return new PlainCamera2Engine(context, listener);
    }
}

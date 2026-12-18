// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.util.Log;

/**
 * Asynchronous dispatcher for stock {@code media.camera} transaction {@code 10015}
 * ({@code SEND_OPLUS_EXT_CAM_CMD}) on a dedicated {@link HandlerThread}, mirroring
 * stock {@code com.oplus.camera.CamCmdUtil}.
 *
 * <p>All calls fail soft if {@code vibeos-oplus-camera-compat.jar} is absent or if
 * cameraserver rejects a command, so this class can never crash the app or cameraserver.
 */
public final class ExtCamCmdDispatcher {
    private static final String TAG = "VibeOSCamCmd";

    private final Context mAppContext;
    private final HandlerThread mThread;
    private final Handler mHandler;
    private volatile boolean mReleased = false;
    private volatile boolean mCompatAvailable = true;
    private volatile int mSupportMask = 0;
    private volatile boolean mSupportMaskLoaded = false;

    public ExtCamCmdDispatcher(Context context) {
        mAppContext = context.getApplicationContext();
        mThread = new HandlerThread("VibeOSCamCmdThread");
        mThread.start();
        mHandler = new Handler(mThread.getLooper());
    }

    /** Updates the runtime support bitmask read from {@code com.oplus.cam.cmd.support.value}. */
    public void setSupportMask(int supportMask) {
        mSupportMask = Math.max(0, supportMask);
        mSupportMaskLoaded = true;
    }

    public boolean isSupportMaskLoaded() {
        return mSupportMaskLoaded;
    }

    public int getSupportMask() {
        return mSupportMask;
    }

    /**
     * Stock {@code CamCmdUtil.a(int)}: the command channel is initialised and bit
     * {@code oneBasedBit} of {@code com.oplus.cam.cmd.support.value} is set.
     */
    public boolean isCamCmdSupported(int oneBasedBit) {
        return mSupportMaskLoaded && ExtCamCmdNative.isCmdSupported(mSupportMask, oneBasedBit);
    }

    /** Sends CMD_PRE_OPEN (ord 2) with stock launch mode (0 = DEFAULT_MODE). */
    public void sendPreOpen(int launchMode) {
        if (!ExtCamCmdNative.isCmdSupported(mSupportMask, 2)) {
            return;
        }
        enqueue(
                ExtCamCmdNative.CMD_PRE_OPEN,
                ExtCamCmdNative.buildPreOpenPayload(launchMode));
    }

    /** Sends CMD_OPLUS_IO_PRIORITY (ord 16) with our process PID for RT I/O priority. */
    public void sendIoPriority() {
        int[] payload = ExtCamCmdNative.buildIoPriorityPayload(Process.myPid());
        if (payload != null) {
            enqueue(ExtCamCmdNative.CMD_OPLUS_IO_PRIORITY, payload);
        }
    }

    /** Sends 1-arg CMD_UI_EVENT (ord 6), e.g. DOUBLEFINGERZOOM_DOWN / UP. */
    public void sendUiEvent(int uiEventOrdinal) {
        int[] payload = ExtCamCmdNative.buildUiEventPayload(uiEventOrdinal);
        if (payload != null) {
            enqueue(ExtCamCmdNative.CMD_UI_EVENT, payload);
        }
    }

    /** Sends 2-arg zoom CMD_UI_EVENT (ord 6), e.g. ZOOM_RATIO / TAPZOOM_DOWN / TAPZOOM_UP. */
    public void sendUiEventZoom(int uiEventOrdinal, float zoomRatio) {
        int[] payload = ExtCamCmdNative.buildUiEventZoomPayload(uiEventOrdinal, zoomRatio);
        if (payload != null) {
            enqueue(ExtCamCmdNative.CMD_UI_EVENT, payload);
        }
    }

    /**
     * Sends CMD_PRE_EVLIST (ord 3) synchronously if the APS preview decision qualifies.
     *
     * @return true if a valid PRE_EVLIST payload was dispatched to cameraserver
     */
    public boolean sendPreEvListSync(
            ExtCamCmdNative.PreEvDecision decision, long previewTimestampNs) {
        if (!ExtCamCmdNative.isCmdSupported(mSupportMask, 3)) {
            return false;
        }
        int[] payload = ExtCamCmdNative.buildPreEvListPayload(decision, previewTimestampNs);
        if (payload == null) {
            return false;
        }
        dispatchNow(ExtCamCmdNative.CMD_PRE_EVLIST, payload);
        return true;
    }

    private void enqueue(int cmdOrdinal, int[] payload) {
        if (mReleased || !mCompatAvailable) {
            return;
        }
        mHandler.post(() -> dispatchNow(cmdOrdinal, payload));
    }

    private void dispatchNow(int cmdOrdinal, int[] payload) {
        if (mReleased || !mCompatAvailable) {
            return;
        }
        try {
            ExtCamCmdCompatBridge.send(mAppContext, cmdOrdinal, payload);
        } catch (LinkageError e) {
            mCompatAvailable = false;
            Log.w(TAG, "OplusCameraManager compat library unavailable; disabling ExtCamCmd", e);
        } catch (Throwable t) {
            Log.w(TAG, "sendOplusExtCamCmd(" + cmdOrdinal + ") failed", t);
        }
    }

    public void release() {
        mReleased = true;
        mThread.quitSafely();
    }
}

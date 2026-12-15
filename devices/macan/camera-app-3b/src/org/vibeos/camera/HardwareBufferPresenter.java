// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera;

import android.hardware.HardwareBuffer;
import android.hardware.SyncFence;
import android.util.Log;
import android.view.SurfaceControl;
import android.view.SurfaceView;

import org.vibeos.camera.core.PreviewTransformMath;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * Zero-copy {@link HardwareBuffer} preview presenter backed by a child {@link SurfaceControl}
 * parented to our viewfinder {@link SurfaceView}.
 *
 * <p>When running as {@code com.oplus.camera}, {@code com.oplus.camera.unit.sdk.jar} routes
 * preview frames through APS and delivers each frame as a {@link HardwareBuffer} in
 * {@code CameraPreviewCallbackAdapter.onPreviewReceived} rather than drawing onto an app
 * {@code Surface}. Presenting directly via {@link SurfaceControl.Transaction#setBuffer}
 * handles vendor-private YUV/UBWC/AFBC formats with zero CPU copies, hardware rotation/mirror,
 * and deterministic buffer release back to the SDK's {@code ImageReader} pool.
 */
public final class HardwareBufferPresenter {
    private static final String TAG = "VibeOSPreviewPresenter";
    private static final Duration FENCE_AWAIT_TIMEOUT = Duration.ofSeconds(1);

    private final Object mLock = new Object();
    private final ExecutorService mReleaseExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "VibeOSFenceRelease");
        t.setDaemon(true);
        return t;
    });
    private SurfaceControl mChildSc;
    private SurfaceControl mParentSc;
    private int mLastBufW = -1;
    private int mLastBufH = -1;
    private int mLastViewW = -1;
    private int mLastViewH = -1;
    private int mLastTransform = -1;

    /** Attaches a child SurfaceControl to {@code surfaceView}'s SurfaceControl if needed. */
    public boolean ensureAttached(SurfaceView surfaceView) {
        if (surfaceView == null) {
            return false;
        }
        SurfaceControl parent = surfaceView.getSurfaceControl();
        if (parent == null || !parent.isValid()) {
            return false;
        }
        synchronized (mLock) {
            if (mChildSc != null && mChildSc.isValid() && mParentSc == parent) {
                return true;
            }
            detachLocked();
            try {
                mChildSc = new SurfaceControl.Builder()
                        .setName("VibeOSCameraPreview")
                        .setParent(parent)
                        .setBufferSize(
                                Math.max(1, surfaceView.getWidth()),
                                Math.max(1, surfaceView.getHeight()))
                        .build();
                mParentSc = parent;
                mLastBufW = -1;
                mLastBufH = -1;
                mLastTransform = -1;
                return true;
            } catch (Throwable t) {
                Log.e(TAG, "Failed to create preview SurfaceControl", t);
                mChildSc = null;
                mParentSc = null;
                return false;
            }
        }
    }

    /**
     * Presents {@code buffer} on the child {@link SurfaceControl} and guarantees that
     * {@code onReleased} is invoked once SurfaceFlinger finishes reading the buffer (or
     * immediately on error / detachment).
     */
    public void present(
            SurfaceView surfaceView,
            HardwareBuffer buffer,
            int bufferTransform,
            Runnable onReleased) {
        if (buffer == null || buffer.isClosed()) {
            safeRun(onReleased);
            return;
        }
        if (!ensureAttached(surfaceView)) {
            safeRun(onReleased);
            return;
        }
        int viewW = surfaceView.getWidth();
        int viewH = surfaceView.getHeight();
        int bufW = buffer.getWidth();
        int bufH = buffer.getHeight();
        if (viewW <= 0 || viewH <= 0 || bufW <= 0 || bufH <= 0) {
            safeRun(onReleased);
            return;
        }

        synchronized (mLock) {
            if (mChildSc == null || !mChildSc.isValid()) {
                safeRun(onReleased);
                return;
            }
            try (SurfaceControl.Transaction tx = new SurfaceControl.Transaction()) {
                if (bufW != mLastBufW
                        || bufH != mLastBufH
                        || viewW != mLastViewW
                        || viewH != mLastViewH
                        || bufferTransform != mLastTransform) {
                    PreviewTransformMath.FitLayout layout =
                            PreviewTransformMath.computeFitLayout(
                                    bufW, bufH, viewW, viewH, bufferTransform);
                    tx.setBufferTransform(mChildSc, bufferTransform);
                    tx.setScale(mChildSc, layout.scaleX, layout.scaleY);
                    tx.setPosition(mChildSc, layout.posX, layout.posY);
                    tx.setVisibility(mChildSc, true);
                    mLastBufW = bufW;
                    mLastBufH = bufH;
                    mLastViewW = viewW;
                    mLastViewH = viewH;
                    mLastTransform = bufferTransform;
                }
                tx.setBuffer(
                        mChildSc,
                        buffer,
                        null,
                        releaseFence -> dispatchRelease(releaseFence, onReleased));
                tx.apply();
            } catch (Throwable t) {
                Log.w(TAG, "Failed to present HardwareBuffer frame", t);
                safeRun(onReleased);
            }
        }
    }

    /** Clears the current buffer so SurfaceFlinger immediately releases it. */
    public void clearBuffer() {
        synchronized (mLock) {
            if (mChildSc != null && mChildSc.isValid()) {
                try (SurfaceControl.Transaction tx = new SurfaceControl.Transaction()) {
                    tx.setBuffer(mChildSc, (HardwareBuffer) null);
                    tx.setVisibility(mChildSc, false);
                    tx.apply();
                } catch (Throwable t) {
                    Log.w(TAG, "clearBuffer failed", t);
                }
            }
            mLastBufW = -1;
            mLastBufH = -1;
            mLastTransform = -1;
        }
    }

    /** Detaches and releases the child SurfaceControl. */
    public void detach() {
        synchronized (mLock) {
            detachLocked();
        }
    }

    private void detachLocked() {
        if (mChildSc != null) {
            if (mChildSc.isValid()) {
                try (SurfaceControl.Transaction tx = new SurfaceControl.Transaction()) {
                    tx.setBuffer(mChildSc, (HardwareBuffer) null);
                    tx.setVisibility(mChildSc, false);
                    tx.remove(mChildSc);
                    tx.apply();
                } catch (Throwable t) {
                    Log.w(TAG, "detach SurfaceControl failed", t);
                }
            }
            mChildSc.release();
            mChildSc = null;
        }
        mParentSc = null;
        mLastBufW = -1;
        mLastBufH = -1;
        mLastTransform = -1;
    }

    /** Detaches the SurfaceControl and shuts down the fence-release worker. */
    public void release() {
        detach();
        mReleaseExecutor.shutdown();
    }

    private void dispatchRelease(SyncFence releaseFence, Runnable onReleased) {
        Runnable task = () -> {
            awaitAndClose(releaseFence);
            safeRun(onReleased);
        };
        if (mReleaseExecutor.isShutdown()) {
            task.run();
            return;
        }
        try {
            mReleaseExecutor.execute(task);
        } catch (RejectedExecutionException e) {
            task.run();
        }
    }

    private static void awaitAndClose(SyncFence fence) {
        if (fence == null) {
            return;
        }
        try {
            if (fence.isValid()) {
                fence.await(FENCE_AWAIT_TIMEOUT);
            }
        } catch (Throwable ignored) {
        } finally {
            try {
                fence.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void safeRun(Runnable r) {
        if (r != null) {
            try {
                r.run();
            } catch (Throwable ignored) {
            }
        }
    }
}

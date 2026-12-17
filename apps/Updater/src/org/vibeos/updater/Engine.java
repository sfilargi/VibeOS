// SPDX-License-Identifier: Apache-2.0
package org.vibeos.updater;

import android.os.Handler;
import android.os.Looper;
import android.os.UpdateEngine;
import android.os.UpdateEngineCallback;
import android.util.Log;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** One update_engine binding per process, shared by the UI and the background job. */
public final class Engine {
    private static final String TAG = "VibeOSUpdater";

    interface Listener {
        void onStatus(int status, float percent);

        void onComplete(int errorCode);
    }

    private static Engine sInstance;

    private final UpdateEngine mEngine;
    private final CopyOnWriteArrayList<Listener> mListeners = new CopyOnWriteArrayList<>();
    private final CountDownLatch mReadyLatch = new CountDownLatch(1);
    private volatile int mStatus = -1;
    private volatile float mPercent;

    static synchronized Engine get() {
        if (sInstance == null) {
            sInstance = new Engine();
        }
        return sInstance;
    }

    private Engine() {
        mEngine = new UpdateEngine();
        boolean bound = mEngine.bind(new UpdateEngineCallback() {
            @Override
            public void onStatusUpdate(int status, float percent) {
                dispatchStatusUpdate(status, percent);
            }

            @Override
            public void onPayloadApplicationComplete(int errorCode) {
                for (Listener l : mListeners) {
                    l.onComplete(errorCode);
                }
            }
        }, new Handler(Looper.getMainLooper()));
        if (!bound) {
            Log.e(TAG, "UpdateEngine.bind returned false");
        }
    }

    /** Creates an unbound Engine instance for host unit tests without invoking UpdateEngine.bind. */
    public static Engine createForTesting() {
        return new Engine(null);
    }

    private Engine(UpdateEngine engine) {
        mEngine = engine;
    }

    public void dispatchStatusUpdate(int status, float percent) {
        mStatus = status;
        mPercent = percent;
        mReadyLatch.countDown();
        for (Listener l : mListeners) {
            l.onStatus(status, percent);
        }
    }

    /**
     * Blocks until update_engine delivers its first onStatusUpdate callback or the timeout
     * elapses. Returns true if a status was received.
     */
    public boolean awaitReady(long timeout, TimeUnit unit) throws InterruptedException {
        return mReadyLatch.await(timeout, unit);
    }

    void addListener(Listener l) {
        mListeners.add(l);
        if (mStatus >= 0) {
            l.onStatus(mStatus, mPercent);
        }
    }

    void removeListener(Listener l) {
        mListeners.remove(l);
    }

    /** Last status reported by update_engine, or -1 before the first report. */
    public int status() {
        return mStatus;
    }

    void apply(Releases.Payload p) {
        mEngine.applyPayload(p.url, p.offset, p.size, p.headers);
    }
}

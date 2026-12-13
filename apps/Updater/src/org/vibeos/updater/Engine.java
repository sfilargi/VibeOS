// SPDX-License-Identifier: Apache-2.0
package org.vibeos.updater;

import android.os.Handler;
import android.os.Looper;
import android.os.UpdateEngine;
import android.os.UpdateEngineCallback;

import java.util.concurrent.CopyOnWriteArrayList;

/** One update_engine binding per process, shared by the UI and the background job. */
final class Engine {
    interface Listener {
        void onStatus(int status, float percent);

        void onComplete(int errorCode);
    }

    private static Engine sInstance;

    private final UpdateEngine mEngine = new UpdateEngine();
    private final CopyOnWriteArrayList<Listener> mListeners = new CopyOnWriteArrayList<>();
    private volatile int mStatus = -1;
    private volatile float mPercent;

    static synchronized Engine get() {
        if (sInstance == null) {
            sInstance = new Engine();
        }
        return sInstance;
    }

    private Engine() {
        mEngine.bind(new UpdateEngineCallback() {
            @Override
            public void onStatusUpdate(int status, float percent) {
                mStatus = status;
                mPercent = percent;
                for (Listener l : mListeners) {
                    l.onStatus(status, percent);
                }
            }

            @Override
            public void onPayloadApplicationComplete(int errorCode) {
                for (Listener l : mListeners) {
                    l.onComplete(errorCode);
                }
            }
        }, new Handler(Looper.getMainLooper()));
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
    int status() {
        return mStatus;
    }

    void apply(Releases.Payload p) {
        mEngine.applyPayload(p.url, p.offset, p.size, p.headers);
    }
}

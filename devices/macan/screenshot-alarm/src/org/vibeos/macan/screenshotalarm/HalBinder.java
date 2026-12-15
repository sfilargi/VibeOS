// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.screenshotalarm;

import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Log;

/**
 * Looks up a stable-AIDL vendor HAL ("<descriptor>/default") and keeps its binder,
 * after checking it serves the frozen version and hash of the contract.
 * Re-resolves on demand when a lazy/oneshot HAL exits or dies.
 */
final class HalBinder {
    static final String TAG = "VibeOSScreenshotAlarm";
    private static final int TX_GET_INTERFACE_HASH = 16777214;
    private static final int TX_GET_INTERFACE_VERSION = 16777215;

    final String descriptor;
    private final String mInstance;
    private final int mVersion;
    private final String mHash;
    private IBinder mBinder;

    HalBinder(String descriptor, int version, String hash) {
        this.descriptor = descriptor;
        mInstance = descriptor + "/default";
        mVersion = version;
        mHash = hash;
    }

    /** The HAL's binder, or null if it is missing, of another version, or unreachable. */
    synchronized IBinder get() {
        try {
            return lookup();
        } catch (RuntimeException e) {
            Log.w(TAG, mInstance + ": " + e);
            return null;
        }
    }

    synchronized void invalidate(IBinder dead) {
        if (mBinder == dead) {
            mBinder = null;
        }
    }

    private IBinder lookup() {
        if (mBinder != null && mBinder.isBinderAlive()) {
            return mBinder;
        }
        mBinder = null;
        if (!ServiceManager.isDeclared(mInstance)) {
            Log.w(TAG, mInstance + ": not declared");
            return null;
        }
        IBinder b = ServiceManager.waitForDeclaredService(mInstance);
        if (b == null) {
            Log.w(TAG, mInstance + ": not available");
            return null;
        }
        int version = remoteInt(b, TX_GET_INTERFACE_VERSION);
        String hash = remoteString(b, TX_GET_INTERFACE_HASH);
        Log.i(TAG, mInstance + ": version " + version + ", hash " + hash);
        if (version < mVersion) {
            Log.w(TAG, mInstance + ": older than V" + mVersion + " contract");
            return null;
        }
        if (version == mVersion && !mHash.equals(hash)) {
            Log.w(TAG, mInstance + ": hash differs from contract " + mHash);
            return null;
        }
        try {
            b.linkToDeath(() -> {
                synchronized (HalBinder.this) {
                    if (mBinder == b) {
                        mBinder = null;
                    }
                }
                Log.w(TAG, mInstance + ": died");
            }, 0);
        } catch (RemoteException e) {
            Log.w(TAG, mInstance + ": died before linkToDeath");
            return null;
        }
        mBinder = b;
        return b;
    }

    private int remoteInt(IBinder b, int code) {
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(descriptor);
            b.transact(code, data, reply, 0);
            reply.readException();
            return reply.readInt();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "meta " + code + ": " + e);
            return -1;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private String remoteString(IBinder b, int code) {
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(descriptor);
            b.transact(code, data, reply, 0);
            reply.readException();
            return reply.readString();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "meta " + code + ": " + e);
            return null;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }
}

// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nfcse;

import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Log;

/**
 * Looks up a stable-AIDL vendor HAL ("<descriptor>/default") and keeps its binder,
 * after verifying it serves the frozen version and hash of the stock contract.
 * Re-resolves automatically if the HAL restarts.
 */
final class HalBinder {
    static final String TAG = "VibeOSNfcSe";
    private static final int TX_GET_INTERFACE_HASH = 16777214;
    private static final int TX_GET_INTERFACE_VERSION = 16777215;

    final String descriptor;
    private final String mInstance;
    private final int mVersion;
    private final String mHash;
    private final boolean mWaitForDeclared;
    private IBinder mBinder;

    HalBinder(String descriptor, int version, String hash, boolean waitForDeclared) {
        this.descriptor = descriptor;
        this.mInstance = descriptor + "/default";
        this.mVersion = version;
        this.mHash = hash;
        this.mWaitForDeclared = waitForDeclared;
    }

    /** Returns the verified HAL binder, or null if absent, mismatched, or unreachable. */
    synchronized IBinder get() {
        try {
            return lookup(mWaitForDeclared);
        } catch (RuntimeException e) {
            Log.e(TAG, mInstance + ": lookup failed", e);
            return null;
        }
    }

    /**
     * Blocks on {@link ServiceManager#waitForDeclaredService} until the declared HAL
     * publishes, then verifies version and hash. Must only be called on a background thread.
     */
    synchronized IBinder waitForService() {
        try {
            return lookup(true);
        } catch (RuntimeException e) {
            Log.e(TAG, mInstance + ": waitForService failed", e);
            return null;
        }
    }

    private IBinder lookup(boolean waitForDeclared) {
        if (mBinder != null && mBinder.isBinderAlive()) {
            return mBinder;
        }
        mBinder = null;
        if (!ServiceManager.isDeclared(mInstance)) {
            Log.e(TAG, mInstance + ": not declared");
            return null;
        }
        IBinder b = waitForDeclared
                ? ServiceManager.waitForDeclaredService(mInstance)
                : ServiceManager.checkService(mInstance);
        if (b == null) {
            Log.i(TAG, mInstance + ": not running");
            return null;
        }
        int version = remoteInt(b, TX_GET_INTERFACE_VERSION);
        String hash = remoteString(b, TX_GET_INTERFACE_HASH);
        Log.i(TAG, mInstance + ": version=" + version + ", hash=" + hash);
        if (version < mVersion) {
            Log.w(TAG, mInstance + ": older than V" + mVersion);
            return null;
        }
        if (version == mVersion && !mHash.equals(hash)) {
            Log.w(TAG, mInstance + ": hash mismatch (expected " + mHash + ")");
            return null;
        }
        try {
            b.linkToDeath(() -> {
                synchronized (HalBinder.this) {
                    if (mBinder == b) {
                        mBinder = null;
                    }
                }
                Log.w(TAG, mInstance + ": binder died");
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
            Log.w(TAG, mInstance + " meta " + code + ": " + e);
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
            Log.w(TAG, mInstance + " meta " + code + ": " + e);
            return null;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }
}

// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.esimswitch;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Log;

/**
 * Looks up a stable-AIDL vendor HAL ("<descriptor>/<instance>") and keeps its binder,
 * after checking it serves the frozen version and hash of the contract.
 * The binder is forgotten when the HAL dies, so the next call looks it up again.
 */
final class HalBinder {
    static final String TAG = "VibeOSEsimSwitch";
    private static final int TX_GET_INTERFACE_HASH = 16777214;
    private static final int TX_GET_INTERFACE_VERSION = 16777215;

    final String descriptor;
    private final String mInstance;
    private final int mVersion;
    private final String mHash;
    private IBinder mBinder;

    HalBinder(String descriptor, String instance, int version, String hash) {
        this(descriptor + "/" + instance, descriptor, version, hash, true);
    }

    static HalBinder forService(String serviceName, String descriptor, int version, String hash) {
        return new HalBinder(serviceName, descriptor, version, hash, true);
    }

    private HalBinder(String serviceName, String descriptor, int version, String hash,
            boolean unused) {
        this.descriptor = descriptor;
        mInstance = serviceName;
        mVersion = version;
        mHash = hash;
    }

    /** The HAL's binder, or null if it is missing, of another version/hash, or cannot be reached. */
    synchronized IBinder get() {
        try {
            return lookup();
        } catch (RuntimeException e) {
            Log.w(TAG, mInstance + ": " + e);
            return null;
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
        // Non-blocking lookup so a crashed/slow HAL (or best-effort ISubsysRadio)
        // never wedges the single-threaded switch executor or leaves eSE1 open.
        IBinder b = ServiceManager.checkService(mInstance);
        if (b == null) {
            Log.w(TAG, mInstance + ": not available");
            return null;
        }
        b = Binder.allowBlocking(b);
        int version = remoteInt(b, TX_GET_INTERFACE_VERSION);
        String hash = remoteString(b, TX_GET_INTERFACE_HASH);
        Log.i(TAG, mInstance + ": version " + version + ", hash " + hash);
        if (version < mVersion) {
            Log.w(TAG, mInstance + ": older than the V" + mVersion + " contract");
            return null;
        }
        if (version == mVersion && !mHash.equals(hash)) {
            Log.w(TAG, mInstance + ": hash differs from the contract's " + mHash);
            return null;
        }
        final IBinder bound = b;
        try {
            bound.linkToDeath(() -> {
                synchronized (HalBinder.this) {
                    if (mBinder == bound) {
                        mBinder = null;
                    }
                }
                Log.w(TAG, mInstance + ": died");
            }, 0);
        } catch (RemoteException e) {
            Log.w(TAG, mInstance + ": died before linkToDeath");
            return null;
        }
        mBinder = bound;
        return bound;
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

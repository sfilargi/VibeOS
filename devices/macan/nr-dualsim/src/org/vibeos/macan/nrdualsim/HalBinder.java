// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Log;

/**
 * Looks up a stable-AIDL vendor HAL by its ServiceManager name and checks its frozen
 * version and hash using its AIDL interface descriptor (which differs from the
 * ServiceManager instance name on {@code IRadioStable} and {@code IQtiRadioStable}).
 */
final class HalBinder {
    static final String TAG = "VibeOSNrDualSim";
    static final int TX_GET_INTERFACE_HASH = 16777214;
    static final int TX_GET_INTERFACE_VERSION = 16777215;

    final String serviceName;
    final String descriptor;
    private final int mVersion;
    private final String mHash;
    private final Runnable mOnDied;
    private IBinder mBinder;
    private int mDetectedVersion = -1;
    private String mDetectedHash;

    HalBinder(String serviceName, String descriptor, int version, String hash, Runnable onDied) {
        this.serviceName = serviceName;
        this.descriptor = descriptor;
        mVersion = version;
        mHash = hash;
        mOnDied = onDied;
    }

    /** Returns the live, contract-verified binder or null if unavailable. */
    synchronized IBinder get() {
        try {
            return lookup();
        } catch (RuntimeException e) {
            Log.w(TAG, serviceName + ": " + e);
            return null;
        }
    }

    synchronized boolean isConnected() {
        return mBinder != null && mBinder.isBinderAlive();
    }

    synchronized String statusSummary() {
        if (mBinder != null && mBinder.isBinderAlive()) {
            return "connected(V" + mDetectedVersion + ")";
        }
        return "disconnected";
    }

    private IBinder lookup() {
        if (mBinder != null && mBinder.isBinderAlive()) {
            return mBinder;
        }
        mBinder = null;
        if (!ServiceManager.isDeclared(serviceName)) {
            Log.w(TAG, serviceName + ": not declared in VINTF");
            return null;
        }
        IBinder b = ServiceManager.checkService(serviceName);
        if (b == null) {
            Log.w(TAG, serviceName + ": service not yet registered");
            return null;
        }
        b = Binder.allowBlocking(b);
        int version = remoteInt(b, TX_GET_INTERFACE_VERSION);
        String hash = remoteString(b, TX_GET_INTERFACE_HASH);
        Log.i(TAG, serviceName + " (" + descriptor + "): V" + version + ", hash=" + hash);
        if (version < mVersion) {
            Log.w(TAG, serviceName + ": older than frozen V" + mVersion + " contract");
            return null;
        }
        if (version == mVersion && !mHash.equals(hash)) {
            Log.w(TAG, serviceName + ": hash " + hash + " differs from contract " + mHash);
            return null;
        }
        final IBinder bound = b;
        try {
            bound.linkToDeath(() -> {
                boolean wasCurrent;
                synchronized (HalBinder.this) {
                    wasCurrent = (mBinder == bound);
                    if (wasCurrent) {
                        mBinder = null;
                    }
                }
                Log.w(TAG, serviceName + ": HAL died");
                if (wasCurrent && mOnDied != null) {
                    mOnDied.run();
                }
            }, 0);
        } catch (RemoteException e) {
            Log.w(TAG, serviceName + ": died before linkToDeath");
            return null;
        }
        mBinder = bound;
        mDetectedVersion = version;
        mDetectedHash = hash;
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
            Log.w(TAG, serviceName + " meta " + code + ": " + e);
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
            Log.w(TAG, serviceName + " meta " + code + ": " + e);
            return null;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /**
     * Reads a VINTF-stable AIDL parcelable containing {@code intCount} leading int32 fields,
     * advancing the parcel position past the full parcelable size. Returns null if the typed
     * object nullability flag is 0.
     */
    static int[] readTypedIntParcelable(Parcel data, int intCount) {
        if (data.readInt() == 0) {
            return null;
        }
        int startPos = data.dataPosition();
        int size = data.readInt();
        if (!NrDualSimContract.isValidParcelableSize(startPos, size, data.dataSize())) {
            Log.w(TAG, "invalid parcelable size=" + size + " startPos=" + startPos
                    + " dataSize=" + data.dataSize());
            return null;
        }
        int[] out = new int[intCount];
        for (int i = 0; i < intCount; i++) {
            if (data.dataPosition() - startPos + 4 <= size) {
                out[i] = data.readInt();
            }
        }
        data.setDataPosition(startPos + size);
        return out;
    }
}

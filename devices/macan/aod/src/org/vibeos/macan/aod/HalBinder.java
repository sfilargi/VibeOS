// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.aod;

import android.os.IBinder;
import android.os.IServiceCallback;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Log;

/**
 * Looks up a stable-AIDL vendor HAL ("<descriptor>/default") and verifies its frozen
 * version and hash before caching the binder. Clears the cached binder on death and
 * notifies listeners on death and re-registration so callers can re-sync HAL state.
 */
final class HalBinder {
    static final String TAG = "VibeOSAod";
    private static final int TX_GET_INTERFACE_HASH = 16777214;
    private static final int TX_GET_INTERFACE_VERSION = 16777215;

    final String descriptor;
    private final String mInstance;
    private final int mVersion;
    private final String mHash;
    private IBinder mBinder;
    private IBinder mLastSeenBinder;
    private Runnable mOnDied;
    private Runnable mOnRegistered;

    HalBinder(String descriptor, int version, String hash) {
        this.descriptor = descriptor;
        mInstance = descriptor + "/default";
        mVersion = version;
        mHash = hash;
    }

    void registerLifecycleCallbacks(Runnable onDied, Runnable onRegistered) {
        synchronized (this) {
            mOnDied = onDied;
            mOnRegistered = onRegistered;
        }
        if (!ServiceManager.isDeclared(mInstance)) {
            Log.w(TAG, mInstance + ": not declared; cannot subscribe to notifications");
            return;
        }
        try {
            ServiceManager.registerForNotifications(mInstance, new IServiceCallback.Stub() {
                @Override
                public void onRegistration(String name, IBinder binder) {
                    Runnable cb = null;
                    synchronized (HalBinder.this) {
                        if (binder != null && binder != mLastSeenBinder) {
                            if (mBinder != null && mBinder != binder) {
                                mBinder = null;
                            }
                            cb = mOnRegistered;
                        }
                    }
                    if (cb != null) {
                        Log.i(TAG, mInstance + ": service registered");
                        cb.run();
                    }
                }
            });
        } catch (RemoteException | RuntimeException e) {
            Log.e(TAG, mInstance + ": registerForNotifications failed", e);
        }
    }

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
        IBinder b = ServiceManager.waitForDeclaredService(mInstance);
        if (b == null) {
            Log.w(TAG, mInstance + ": not available");
            return null;
        }
        int version = remoteInt(b, TX_GET_INTERFACE_VERSION);
        String hash = remoteString(b, TX_GET_INTERFACE_HASH);
        Log.i(TAG, mInstance + ": version " + version + ", hash " + hash);
        if (version < mVersion) {
            Log.w(TAG, mInstance + ": older than V" + mVersion);
            return null;
        }
        if (version == mVersion && !mHash.equals(hash)) {
            Log.w(TAG, mInstance + ": hash differs from contract " + mHash);
            return null;
        }
        try {
            b.linkToDeath(() -> {
                Runnable cb;
                synchronized (HalBinder.this) {
                    if (mBinder == b) {
                        mBinder = null;
                    }
                    cb = mOnDied;
                }
                Log.w(TAG, mInstance + ": died");
                if (cb != null) {
                    cb.run();
                }
            }, 0);
        } catch (RemoteException e) {
            Log.w(TAG, mInstance + ": died before linkToDeath", e);
            return null;
        }
        mBinder = b;
        mLastSeenBinder = b;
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

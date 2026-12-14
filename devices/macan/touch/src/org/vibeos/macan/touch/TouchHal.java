// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Log;

/**
 * Hand-written binder plumbing for the stock touch HAL (stable AIDL, NDK backend on the
 * vendor side). Descriptor, version, hash and transaction codes come from
 * {@link TouchContract}, generated from the stock stub, which also checked the
 * signatures used here: touchWriteNodeFile(int, int, String) -> int and
 * touchReadNodeFile(int, int) -> String, both synchronous.
 */
final class TouchHal {
    static final String TAG = "VibeOSTouch";
    private static final String INSTANCE = TouchContract.DESCRIPTOR + "/default";
    private static final int TX_GET_INTERFACE_HASH = 16777214;
    private static final int TX_GET_INTERFACE_VERSION = 16777215;

    /** Main panel; stock's single-panel calls use device 0. */
    static final int DEVICE_MAIN = 0;
    /** Node ids, the order of the HAL's node table (stock oplus-services uses 1 and 2). */
    static final int NODE_DOUBLE_TAP_ENABLE = 1;
    static final int NODE_COORDINATE = 2;

    private IBinder mBinder;

    private synchronized IBinder binder() {
        if (mBinder != null && mBinder.isBinderAlive()) {
            return mBinder;
        }
        mBinder = null;
        if (!ServiceManager.isDeclared(INSTANCE)) {
            Log.w(TAG, INSTANCE + ": not declared");
            return null;
        }
        IBinder b = ServiceManager.waitForDeclaredService(INSTANCE);
        if (b == null) {
            Log.w(TAG, INSTANCE + ": not available");
            return null;
        }
        int version = remoteInt(b, TX_GET_INTERFACE_VERSION);
        String hash = remoteString(b, TX_GET_INTERFACE_HASH);
        Log.i(TAG, INSTANCE + ": version " + version + ", hash " + hash);
        if (version < TouchContract.VERSION) {
            Log.w(TAG, INSTANCE + ": older than the V" + TouchContract.VERSION + " contract");
            return null;
        }
        if (version == TouchContract.VERSION && !TouchContract.HASH.equals(hash)) {
            Log.w(TAG, INSTANCE + ": hash differs from the contract's " + TouchContract.HASH);
            return null;
        }
        mBinder = b;
        return b;
    }

    /** touchWriteNodeFile(device, node, value): the HAL's result, or null on failure. */
    Integer write(int device, int node, String value) {
        IBinder b = binder();
        if (b == null) {
            return null;
        }
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(TouchContract.DESCRIPTOR);
            data.writeInt(device);
            data.writeInt(node);
            data.writeString(value);
            b.transact(TouchContract.TX_TOUCH_WRITE_NODE_FILE, data, reply, 0);
            reply.readException();
            return reply.readInt();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "touchWriteNodeFile(" + device + ", " + node + "): " + e);
            return null;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /** touchReadNodeFile(device, node), or null on failure. */
    String read(int device, int node) {
        IBinder b = binder();
        if (b == null) {
            return null;
        }
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(TouchContract.DESCRIPTOR);
            data.writeInt(device);
            data.writeInt(node);
            b.transact(TouchContract.TX_TOUCH_READ_NODE_FILE, data, reply, 0);
            reply.readException();
            return reply.readString();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "touchReadNodeFile(" + device + ", " + node + "): " + e);
            return null;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static int remoteInt(IBinder b, int code) {
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(TouchContract.DESCRIPTOR);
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

    private static String remoteString(IBinder b, int code) {
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(TouchContract.DESCRIPTOR);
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

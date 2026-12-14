// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

/**
 * Hand-written binder plumbing for the stock touch HAL (stable AIDL, NDK backend on the
 * vendor side). Descriptor, version, hash and transaction codes come from
 * {@link TouchContract}, generated from the stock stub, which also checked the
 * signatures used here: touchWriteNodeFile(int, int, String) -> int and
 * touchReadNodeFile(int, int) -> String, both synchronous.
 */
final class TouchHal {
    static final String TAG = HalBinder.TAG;

    /** Main panel; stock's single-panel calls use device 0. */
    static final int DEVICE_MAIN = 0;
    /** Node ids, the order of the HAL's node table (stock oplus-services uses 1 and 2). */
    static final int NODE_DOUBLE_TAP_ENABLE = 1;
    static final int NODE_COORDINATE = 2;
    /** Gesture bitmask (double_tap_enable_indep; HBP gesture_cfg), read as hex, written decimal. */
    static final int NODE_GESTURE_MASK = 21;

    private final HalBinder mHal =
            new HalBinder(TouchContract.DESCRIPTOR, TouchContract.VERSION, TouchContract.HASH);

    /** touchWriteNodeFile(device, node, value): the HAL's result, or null on failure. */
    Integer write(int device, int node, String value) {
        IBinder b = mHal.get();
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
            if (!b.transact(TouchContract.TX_TOUCH_WRITE_NODE_FILE, data, reply, 0)) {
                Log.w(TAG, "touchWriteNodeFile: unimplemented");
                return null;
            }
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
        IBinder b = mHal.get();
        if (b == null) {
            return null;
        }
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(TouchContract.DESCRIPTOR);
            data.writeInt(device);
            data.writeInt(node);
            if (!b.transact(TouchContract.TX_TOUCH_READ_NODE_FILE, data, reply, 0)) {
                Log.w(TAG, "touchReadNodeFile: unimplemented");
                return null;
            }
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
}

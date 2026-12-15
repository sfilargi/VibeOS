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
    /** Panel direction on rotation (oplus_tp_direction; HBP 0x100c): 0, 1 (90°), 2 (270°). */
    static final int NODE_TP_DIRECTION = 5;
    /** Edge-touch prevention command sink (kernel_grip_handle; HBP 0x1054), ";"-delimited. */
    static final int NODE_KERNEL_GRIP_HANDLE = 8;
    /** Wired charger detect (charge_detect; HBP 0x1000): "1" AC/USB, "0" unplugged. */
    static final int NODE_CHARGE_DETECT = 10;
    /** Wireless charger detect (wireless_charge_detect; HBP 0x1001): "1" wireless, "0" off. */
    static final int NODE_WIRELESS_CHARGE_DETECT = 11;
    /** Gesture bitmask (double_tap_enable_indep; HBP gesture_cfg), read as hex, written decimal. */
    static final int NODE_GESTURE_MASK = 21;
    /** Preset edge-touch XML (kernel_grip_default_para; HBP 0x1055), read-only. */
    static final int NODE_KERNEL_GRIP_DEFAULT_PARA = 23;
    /** Gesture capability report (sportify_aod / gesture_support; HBP 0x100d), e.g. "65536,". */
    static final int NODE_GESTURE_SUPPORT = 39;
    /** Palm over lock screen turns screen off (palm_to_sleep_enable; HBP 0x1009): "1" / "0". */
    static final int NODE_PALM_TO_SLEEP = 167;
    /** Reclining anti-mistouch mode (reclining_mode; HBP 0x1011), from lay_detect 33171082. */
    static final int NODE_RECLINING_MODE = 171;
    /** Smart touch: waterproof pouch & screen protector (diaphragm_touch), decimal "0".."3". */
    static final int NODE_DIAPHRAGM_TOUCH = 179;
    /** Preset effect-touch XML (touch_scene_default_para; HBP 0x1057), read-only. */
    static final int NODE_TOUCH_SCENE_DEFAULT_PARA = 187;
    /** Effect-touch scene command sink (touch_scene_para; HBP 0x1056), ";"-delimited. */
    static final int NODE_TOUCH_SCENE_PARA = 188;
    /** Gloves mode (glove_mode_enable; HBP 0x1014): "1" on, "0" off. */
    static final int NODE_GLOVE_MODE = 192;
    /** Underwater camera touch disable (disable_touch_event; HBP 0x207d): "1" disable, "0" normal. */
    static final int NODE_DISABLE_TOUCH_EVENT = 193;
    /** Underwater screen-off shutter node (under_water; unmapped in HBP): "1" on, "0" off. */
    static final int NODE_UNDER_WATER = 195;
    /** Rain touch mode (rainstorm_mode; unmapped in HBP): "1" on, "0" off. */
    static final int NODE_RAINSTORM_MODE = 247;
    /** Developer pointer location state (HBP 0x1026): "1" on, "0" off. */
    static final int NODE_POINTER_LOCATION = 249;

    private final HalBinder mHal =
            new HalBinder(TouchContract.DESCRIPTOR, TouchContract.VERSION, TouchContract.HASH);

    /** isTouchNodeSupport(device, node): true iff the HAL reports > 0 (stock ColorTouchNodeManagerService). */
    boolean isSupported(int device, int node) {
        IBinder b = mHal.get();
        if (b == null) {
            return false;
        }
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(TouchContract.DESCRIPTOR);
            data.writeInt(device);
            data.writeInt(node);
            if (!b.transact(TouchContract.TX_IS_TOUCH_NODE_SUPPORT, data, reply, 0)) {
                Log.w(TAG, "isTouchNodeSupport: unimplemented");
                return false;
            }
            reply.readException();
            return reply.readInt() > 0;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "isTouchNodeSupport(" + device + ", " + node + "): " + e);
            return false;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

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

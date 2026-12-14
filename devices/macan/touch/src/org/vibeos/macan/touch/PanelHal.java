// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

/**
 * Hand-written binder plumbing for the stock panel feature HAL. Descriptor, version,
 * hash and transaction codes come from {@link PanelContract}, generated from the stock
 * stub, which also checked the marshalling used here:
 * getDisplayPanelFeatureValue(int id, out int[] value) -> int and
 * setDisplayPanelFeatureValue(int id, in int[] value) -> int, both synchronous.
 * The id's low 12 bits are the feature, the bits above the display (0 = main).
 */
final class PanelHal {
    private static final String TAG = HalBinder.TAG;

    /** OMMDPSEED: the DDIC colour register set. */
    static final int FEATURE_SEED = 4;

    private final HalBinder mHal =
            new HalBinder(PanelContract.DESCRIPTOR, PanelContract.VERSION, PanelContract.HASH);

    /** The feature's first value, or null on failure (the HAL's result is not 0). */
    Integer get(int feature) {
        IBinder b = mHal.get();
        if (b == null) {
            return null;
        }
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(PanelContract.DESCRIPTOR);
            data.writeInt(feature);
            data.writeInt(1);
            if (!b.transact(PanelContract.TX_GET_DISPLAY_PANEL_FEATURE_VALUE, data, reply, 0)) {
                Log.w(TAG, "getDisplayPanelFeatureValue: unimplemented");
                return null;
            }
            reply.readException();
            int ret = reply.readInt();
            int[] value = new int[1];
            reply.readIntArray(value);
            return ret == 0 ? value[0] : null;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "getDisplayPanelFeatureValue(" + feature + "): " + e);
            return null;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /** setDisplayPanelFeatureValue(feature, [value]): the HAL's result, or null on failure. */
    Integer set(int feature, int value) {
        IBinder b = mHal.get();
        if (b == null) {
            return null;
        }
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(PanelContract.DESCRIPTOR);
            data.writeInt(feature);
            data.writeIntArray(new int[] {value});
            if (!b.transact(PanelContract.TX_SET_DISPLAY_PANEL_FEATURE_VALUE, data, reply, 0)) {
                Log.w(TAG, "setDisplayPanelFeatureValue: unimplemented");
                return null;
            }
            reply.readException();
            return reply.readInt();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "setDisplayPanelFeatureValue(" + feature + "): " + e);
            return null;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }
}

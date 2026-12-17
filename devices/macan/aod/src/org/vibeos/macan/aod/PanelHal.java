// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.aod;

import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

/**
 * Hand-written binder client for IDisplayPanelFeature/default:
 * setDisplayPanelFeatureValue(int id, in int[] value) -> int.
 */
final class PanelHal {
    private static final String TAG = HalBinder.TAG;

    private final HalBinder mHal =
            new HalBinder(PanelContract.DESCRIPTOR, PanelContract.VERSION, PanelContract.HASH);

    void registerLifecycleCallbacks(Runnable onDied, Runnable onRegistered) {
        mHal.registerLifecycleCallbacks(onDied, onRegistered);
    }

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
            Log.w(TAG, "setDisplayPanelFeatureValue(" + feature + ", " + value + "): " + e);
            return null;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }
}

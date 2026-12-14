// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.haptics;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Log;

/**
 * Binder client for the {@code "linearmotor"} system service
 * ({@code com.oplus.os.ILinearmotorVibratorService}) used by Settings previews and live vmax
 * adjustments.
 */
final class LinearmotorClient {
    private static final String TAG = "VibeOSHaptics";
    private static final String SERVICE_NAME = "linearmotor";
    private static final String DESCRIPTOR = "com.oplus.os.ILinearmotorVibratorService";

    private static final int TX_GET_VIBRATOR_STATUS = IBinder.FIRST_CALL_TRANSACTION + 2; // 3
    private static final int TX_SET_VIBRATOR_STRENGTH = IBinder.FIRST_CALL_TRANSACTION + 3; // 4
    private static final int TX_GET_TOUCH_STYLE = IBinder.FIRST_CALL_TRANSACTION + 7; // 8
    private static final int TX_SET_TOUCH_STYLE = IBinder.FIRST_CALL_TRANSACTION + 8; // 9
    private static final int TX_VIBRATE_EFFECT = IBinder.FIRST_CALL_TRANSACTION + 99; // 100
    private static final int TX_CANCEL_PREVIEW = IBinder.FIRST_CALL_TRANSACTION + 100; // 101

    private final IBinder mToken = new Binder();
    private IBinder mService;

    private synchronized IBinder getService() {
        if (mService != null && mService.isBinderAlive()) {
            return mService;
        }
        mService = ServiceManager.checkService(SERVICE_NAME);
        if (mService == null) {
            Log.w(TAG, SERVICE_NAME + " service unavailable");
        }
        return mService;
    }

    int getVibratorStatus() {
        IBinder b = getService();
        if (b == null) {
            return -1;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            b.transact(TX_GET_VIBRATOR_STATUS, data, reply, 0);
            reply.readException();
            return reply.readInt();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "getVibratorStatus failed", e);
            return -1;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    void setVibratorStrength(int strength) {
        IBinder b = getService();
        if (b == null) {
            return;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(strength);
            b.transact(TX_SET_VIBRATOR_STRENGTH, data, reply, 0);
            reply.readException();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "setVibratorStrength(" + strength + ") failed", e);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    void setTouchStyle(int style) {
        IBinder b = getService();
        if (b == null) {
            return;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(HapticsPolicy.normalizeTouchStyle(style));
            b.transact(TX_SET_TOUCH_STYLE, data, reply, 0);
            reply.readException();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "setTouchStyle(" + style + ") failed", e);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    int getTouchStyle() {
        IBinder b = getService();
        if (b == null) {
            return -1;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            b.transact(TX_GET_TOUCH_STYLE, data, reply, 0);
            reply.readException();
            return reply.readInt();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "getTouchStyle failed", e);
            return -1;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    void vibrateEffect(int effectId, int strength, int usage, boolean loop) {
        IBinder b = getService();
        if (b == null) {
            return;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(effectId);
            data.writeInt(strength);
            data.writeInt(usage);
            data.writeBoolean(loop);
            data.writeStrongBinder(mToken);
            b.transact(TX_VIBRATE_EFFECT, data, reply, 0);
            reply.readException();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "vibrateEffect(" + effectId + ") failed", e);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    void cancelPreview() {
        IBinder b = getService();
        if (b == null) {
            return;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeStrongBinder(mToken);
            b.transact(TX_CANCEL_PREVIEW, data, reply, 0);
            reply.readException();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "cancelPreview failed", e);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }
}

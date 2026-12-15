// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio;

import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Log;

/**
 * Client of the ported stock horae thermal daemon ("horae"), using the exact binder
 * contract verified from stock OplusHoraeThermalHelper / ThermalControlUtils:
 *   - tx 1 (com.oplus.horae.IHoraeService): register IThermalStatusListener
 *   - callback code 6 / 8 (com.oplus.thermalcontrol.IThermalStatusListener): thermal level
 */
final class HoraeClient {
    private static final String TAG = AudioController.TAG;
    private static final String SERVICE = "horae";
    private static final String DESCRIPTOR = "com.oplus.horae.IHoraeService";
    private static final String LISTENER = "com.oplus.thermalcontrol.IThermalStatusListener";
    private static final int TX_REGISTER = 1;

    private static final long RETRY_FAST_MS = 3_000L;
    private static final int RETRY_FAST_TIMES = 5;
    private static final long RETRY_SLOW_MS = 60_000L;

    interface LevelCallback {
        void onThermalLevel(int level);
    }

    private final Handler mHandler;
    private final LevelCallback mCallback;
    private final Listener mListener = new Listener();
    private final Runnable mConnect = this::connect;
    private IBinder mService;
    private int mRetries;

    HoraeClient(Handler handler, LevelCallback callback) {
        mHandler = handler;
        mCallback = callback;
    }

    void start() {
        mHandler.post(mConnect);
    }

    private void connect() {
        if (mService != null && mService.isBinderAlive()) {
            return;
        }
        IBinder b = null;
        try {
            b = ServiceManager.checkService(SERVICE);
        } catch (RuntimeException e) {
            Log.w(TAG, "horae checkService: " + e);
        }
        if (b == null || !register(b)) {
            mRetries++;
            long delay = mRetries <= RETRY_FAST_TIMES ? RETRY_FAST_MS : RETRY_SLOW_MS;
            Log.w(TAG, "horae unavailable, retry " + mRetries + " in " + delay + " ms");
            mHandler.removeCallbacks(mConnect);
            mHandler.postDelayed(mConnect, delay);
            return;
        }
        mRetries = 0;
        mService = b;
        try {
            final IBinder bound = b;
            b.linkToDeath(() -> mHandler.post(() -> {
                if (mService == bound) {
                    Log.w(TAG, "horae died, reconnecting");
                    mService = null;
                    connect();
                }
            }), 0);
        } catch (RemoteException e) {
            mService = null;
            mHandler.postDelayed(mConnect, RETRY_FAST_MS);
        }
    }

    private boolean register(IBinder b) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeStrongBinder(mListener);
            if (!b.transact(TX_REGISTER, data, reply, 0)) {
                Log.w(TAG, "horae register transact returned false");
                return false;
            }
            // Native /system_ext/bin/horae BBinder::onTransact writes a raw int32 status
            // (1 = ok, -1 = error) without an AIDL exception header; do not call readException().
            int status = reply.readInt();
            if (status != 1) {
                Log.w(TAG, "horae register returned status=" + status);
                return false;
            }
            Log.i(TAG, "horae thermal listener registered");
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "horae register failed: " + e);
            return false;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private final class Listener extends Binder {
        Listener() {
            attachInterface(null, LISTENER);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code == INTERFACE_TRANSACTION) {
                reply.writeString(LISTENER);
                return true;
            }
            if (code < 1 || code > 8) {
                return super.onTransact(code, data, reply, flags);
            }
            data.enforceInterface(LISTENER);
            switch (code) {
                case 3:
                case 5:
                case 7:
                    data.readInt();
                    break;
                case 4:
                    data.readInt();
                    data.readInt();
                    break;
                case 6: {
                    int level = data.readInt();
                    data.readInt();
                    data.readString();
                    mHandler.post(() -> mCallback.onThermalLevel(level));
                    break;
                }
                case 8: {
                    data.readInt();
                    int[] levels = data.createIntArray();
                    data.createIntArray();
                    if (levels != null && levels.length > 0) {
                        int level = levels[0];
                        mHandler.post(() -> mCallback.onThermalLevel(level));
                    }
                    break;
                }
                default:
                    break;
            }
            if (reply != null) {
                reply.writeNoException();
            }
            return true;
        }
    }
}

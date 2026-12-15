// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Log;

/**
 * The Battery app's side of horae (ThermalControlUtils C(), z(), d2(), t1(), l1(); spec A.13
 * and C.1 items 6-7), with stock's binder calls:
 * <ul>
 * <li>tx 1, writeStrongBinder(listener): register the IThermalStatusListener;</li>
 * <li>tx 2, the same: unregister;</li>
 * <li>tx 12, writeInt(state): the screen state, which horae passes on to the charger HAL's
 *     notifyScreenStatus (78) and also uses itself: 1 on, 2 off during a call, 4 off during
 *     backup/restore (never on VibeOS), 0 off.</li>
 * </ul>
 * horae calls the listener back with the thermal level (code 6, and code 8's level array).
 * If horae is missing or dies, the connection is retried every 3 s five times, then every
 * 60 s, as stock's l1().
 */
final class Horae {
    private static final String TAG = Charging.TAG;
    static final String SERVICE = "horae";
    static final String DESCRIPTOR = "com.oplus.horae.IHoraeService";
    static final String LISTENER = "com.oplus.thermalcontrol.IThermalStatusListener";
    static final int TX_REGISTER = 1;
    static final int TX_UNREGISTER = 2;
    static final int TX_SCREEN = 12;
    static final int TX_TORCH = 19;

    static final int SCREEN_OFF = 0;
    static final int SCREEN_ON = 1;
    static final int SCREEN_OFF_CALL = 2;

    private static final long RETRY_FAST_MS = 3_000L;
    private static final int RETRY_FAST_TIMES = 5;
    private static final long RETRY_SLOW_MS = 60_000L;

    private final Charging mC;
    private IBinder mService;
    private int mRetries;
    private boolean mTorchOn;
    private final Listener mListener = new Listener();
    private final Runnable mConnect = this::connect;

    Horae(Charging c) {
        mC = c;
    }

    void start() {
        // connect() sends the screen state after every successful registration, at start and
        // after a retry or a horae restart. Stock's Battery app starts at boot with the screen
        // on, so horae and the HAL (smart_mode_init on its first call) get a state early [I].
        connect();
    }

    private void connect() {
        if (mService != null && mService.isBinderAlive()) {
            return;
        }
        IBinder b = null;
        try {
            b = ServiceManager.checkService(SERVICE);
        } catch (RuntimeException e) {
            Log.w(TAG, "horae: " + e);
        }
        if (b == null || !register(b)) {
            mRetries++;
            long delay = mRetries <= RETRY_FAST_TIMES ? RETRY_FAST_MS : RETRY_SLOW_MS;
            Log.w(TAG, "horae: not available, retry " + mRetries + " in " + delay + " ms");
            mC.handler.removeCallbacks(mConnect);
            mC.handler.postDelayed(mConnect, delay);
            return;
        }
        mRetries = 0;
        mService = b;
        screen(mC.interactive);
        if (mTorchOn) {
            torch(true);
        }
        try {
            final IBinder dead = b;
            b.linkToDeath(() -> mC.post(() -> {
                if (mService == dead) {
                    Log.w(TAG, "horae: died, reconnecting");
                    mService = null;
                    connect();
                }
            }), 0);
        } catch (RemoteException e) {
            mService = null;
            mC.handler.postDelayed(mConnect, RETRY_FAST_MS);
        }
    }

    /** ThermalControlUtils.z(): tx 1, synchronous, the reply is not read. */
    private boolean register(IBinder b) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeStrongBinder(mListener);
            b.transact(TX_REGISTER, data, reply, 0);
            Log.i(TAG, "horae: thermal listener registered");
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "horae: register: " + e);
            return false;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /** SCREEN_ON / SCREEN_OFF: ThermalControlUtils.t1(). */
    void screen(boolean on) {
        int state = on ? SCREEN_ON : (mC.inCall() ? SCREEN_OFF_CALL : SCREEN_OFF);
        IBinder b = mService;
        if (b == null) {
            Log.w(TAG, "horae: screen " + state + " not sent, not connected");
            return;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(state);
            b.transact(TX_SCREEN, data, reply, 0);
            Log.i(TAG, "horae: screen " + state);
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "horae: screen " + state + ": " + e);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /** Torch on/off to horae: ThermalControlUtils.q1() (tx 19). */
    void torch(boolean on) {
        mTorchOn = on;
        IBinder b = mService;
        if (b == null) {
            return;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(on ? 1 : 0);
            b.transact(TX_TORCH, data, reply, 0);
            Log.i(TAG, "horae: torch " + (on ? 1 : 0));
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "horae: torch " + (on ? 1 : 0) + ": " + e);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /**
     * IThermalStatusListener (s7/a.java): every code enforces the interface and writes no
     * exception. VibeOS acts on the level (codes 6 and 8); the rest are acknowledged only.
     */
    private final class Listener extends Binder {
        Listener() {
            attachInterface(null, LISTENER);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == INTERFACE_TRANSACTION) {
                reply.writeString(LISTENER);
                return true;
            }
            if (code < 1 || code > 8) {
                return super.onTransact(code, data, reply, flags);
            }
            data.enforceInterface(LISTENER);
            switch (code) {
                case 3:  // n(int): status
                case 5:  // S(int): ambient temperature
                case 7:  // U(int): sensor temperature
                    data.readInt();
                    break;
                case 4:  // y(int, int)
                    data.readInt();
                    data.readInt();
                    break;
                case 6: { // G(level, shell temperature in m°C, String)
                    int level = data.readInt();
                    int temp = data.readInt();
                    data.readString();
                    mC.post(() -> mC.thermal.onLevel(level, temp));
                    break;
                }
                case 8: { // e(size, levels[], temps[])
                    data.readInt();
                    int[] levels = data.createIntArray();
                    int[] temps = data.createIntArray();
                    if (levels != null && levels.length > 0) {
                        int level = levels[0];
                        int temp = temps != null && temps.length > 0 ? temps[0] : 0;
                        mC.post(() -> mC.thermal.onLevel(level, temp));
                    }
                    break;
                }
                default: // 1 L(), 2 w()
                    break;
            }
            if (reply != null) {
                reply.writeNoException();
            }
            return true;
        }
    }
}

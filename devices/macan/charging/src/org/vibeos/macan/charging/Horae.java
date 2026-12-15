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
 * <li>tx 1, writeStrongBinder(listener): register the IThermalStatusListener (returns raw int32 1);</li>
 * <li>tx 2, the same: unregister;</li>
 * <li>tx 4, getThermalStatus(): reply readException() + readInt() (current gear -1..19);</li>
 * <li>tx 12, writeInt(state): the screen state, which horae passes on to the charger HAL's
 *     notifyScreenStatus (78) and also uses itself: 1 on, 2 off during a call, 4 off during
 *     backup/restore (never on VibeOS), 0 off;</li>
 * <li>tx 17, getCurrentThermal(): reply raw float (shell temperature in °C);</li>
 * <li>tx 19, writeInt(on): torch on/off.</li>
 * </ul>
 * horae calls the listener back with the thermal level (code 6 with heatInfo JSON, code 8's
 * level array, and code 3 as a 1 s delayed fallback matching stock lb/y0.java).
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
    static final int TX_GET_STATUS = 4;
    static final int TX_SCREEN = 12;
    static final int TX_GET_TEMP = 17;
    static final int TX_TORCH = 19;

    static final int SCREEN_OFF = 0;
    static final int SCREEN_ON = 1;
    static final int SCREEN_OFF_CALL = 2;

    private static final long RETRY_FAST_MS = 3_000L;
    private static final int RETRY_FAST_TIMES = 5;
    private static final long RETRY_SLOW_MS = 60_000L;
    /** Stock lb/y0.java:232: code 3 fallback delay so code 6/8 takes priority when both arrive. */
    private static final long STATUS_FALLBACK_DELAY_MS = 1_000L;

    private final Charging mC;
    private IBinder mService;
    private int mRetries;
    private boolean mTorchOn;
    private int mPendingFallbackLevel;
    private final Listener mListener = new Listener();
    private final Runnable mConnect = this::connect;
    private final Runnable mStatusFallback = this::onStatusFallback;

    Horae(Charging c) {
        mC = c;
    }

    private void onStatusFallback() {
        int level = mPendingFallbackLevel;
        if (!mC.thermal.isAtLevel(level)) {
            int tempMilliC = queryCurrentTempMilliC();
            mC.thermal.onLevel(level, tempMilliC, null);
        }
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
        seedInitialState();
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

    /**
     * ThermalControlUtils.z() / OplusHoraeThermalHelper: tx 1, synchronous; native horae
     * writes a raw int32 status (1 = ok, -1 = error) with no AIDL exception header.
     */
    private boolean register(IBinder b) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeStrongBinder(mListener);
            if (!b.transact(TX_REGISTER, data, reply, 0)) {
                Log.w(TAG, "horae: register transact returned false");
                return false;
            }
            int status = reply.readInt();
            if (status != 1) {
                Log.w(TAG, "horae: register returned status=" + status);
                return false;
            }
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

    /** Seed initial thermal gear and shell temperature immediately after connect (lb/y0.java:95). */
    private void seedInitialState() {
        int level = queryThermalStatus();
        if (level < -1) {
            return;
        }
        int tempMilliC = queryCurrentTempMilliC();
        mC.thermal.onLevel(level, tempMilliC, null);
    }

    /** ThermalControlUtils.Q() / OplusHoraeThermalHelper.getThermalStatus(): tx 4. */
    private int queryThermalStatus() {
        IBinder b = mService;
        if (b == null) {
            return -2;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            if (!b.transact(TX_GET_STATUS, data, reply, 0)) {
                return -2;
            }
            reply.readException();
            return reply.readInt();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "horae: getThermalStatus: " + e);
            return -2;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /** ThermalControlUtils.l0() / OplusHoraeThermalHelper.getCurrentThermal(): tx 17 (raw float °C). */
    private int queryCurrentTempMilliC() {
        IBinder b = mService;
        if (b == null) {
            return 0;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            if (!b.transact(TX_GET_TEMP, data, reply, 0)) {
                return 0;
            }
            float tempC = reply.readFloat();
            if (Float.isNaN(tempC) || tempC < 0f) {
                return 0;
            }
            return Math.round(tempC * 1000f);
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "horae: getCurrentThermal: " + e);
            return 0;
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
                case 3: { // n(int): status (1 s delayed fallback as stock lb/y0.java:226-233)
                    int level = data.readInt();
                    mC.post(() -> {
                        mPendingFallbackLevel = level;
                        mC.handler.removeCallbacks(mStatusFallback);
                        mC.handler.postDelayed(mStatusFallback, STATUS_FALLBACK_DELAY_MS);
                    });
                    break;
                }
                case 5:  // S(int): ambient temperature
                case 7:  // U(int): sensor temperature
                    data.readInt();
                    break;
                case 4:  // y(int, int)
                    data.readInt();
                    data.readInt();
                    break;
                case 6: { // G(level, shell temperature in m°C, heatInfo JSON)
                    int level = data.readInt();
                    int temp = data.readInt();
                    String heatInfo = data.readString();
                    mC.post(() -> {
                        mC.handler.removeCallbacks(mStatusFallback);
                        mC.thermal.onLevel(level, temp, heatInfo);
                    });
                    break;
                }
                case 8: { // e(size, levels[], temps[])
                    data.readInt();
                    int[] levels = data.createIntArray();
                    int[] temps = data.createIntArray();
                    if (levels != null && levels.length > 0) {
                        int level = levels[0];
                        int temp = temps != null && temps.length > 0 ? temps[0] : 0;
                        mC.post(() -> {
                            mC.handler.removeCallbacks(mStatusFallback);
                            mC.thermal.onLevel(level, temp, null);
                        });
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

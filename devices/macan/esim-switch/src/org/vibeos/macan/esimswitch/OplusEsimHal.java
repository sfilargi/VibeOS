// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.esimswitch;

import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Hand-written AIDL client for stock vendor.oplus.hardware.esim.IOplusEsim/default (V1)
 * and best-effort oneway modem status notification via
 * vendor.oplus.hardware.subsys_interface.subsys_radio.ISubsysRadio/slot1 (V2).
 */
final class OplusEsimHal {
    private static final String TAG = HalBinder.TAG;
    private static final AtomicInteger sSerial = new AtomicInteger(0x45530000);

    private final HalBinder mEsimHal = new HalBinder(
            EsimSwitchContract.IOplusEsim.DESCRIPTOR,
            EsimSwitchContract.IOplusEsim.INSTANCE,
            EsimSwitchContract.IOplusEsim.VERSION,
            EsimSwitchContract.IOplusEsim.HASH);

    private final HalBinder mSubsysRadio = new HalBinder(
            EsimSwitchContract.ISubsysRadio.DESCRIPTOR,
            EsimSwitchContract.ISubsysRadio.INSTANCE,
            EsimSwitchContract.ISubsysRadio.VERSION,
            EsimSwitchContract.ISubsysRadio.HASH);

    /** Returns live slot-1 GPIO state: 0 (SIM 2), 1 (eSIM), or -1 on error. */
    int getEsimGpio() {
        IBinder b = mEsimHal.get();
        if (b == null) {
            return EsimSwitchContract.GPIO_UNKNOWN;
        }
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(EsimSwitchContract.IOplusEsim.DESCRIPTOR);
            if (!b.transact(EsimSwitchContract.IOplusEsim.TX_GET_ESIM_GPIO, data, reply, 0)) {
                Log.w(TAG, "getEsimGpio: unimplemented");
                return EsimSwitchContract.GPIO_UNKNOWN;
            }
            reply.readException();
            int val = reply.readInt();
            Log.d(TAG, "getEsimGpio -> " + val);
            return val;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "getEsimGpio failed: " + e);
            return EsimSwitchContract.GPIO_UNKNOWN;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /** Drives slot-1 GPIO mux (0 = SIM 2, 1 = eSIM). Returns target on success, -1 on error. */
    int setEsimGpio(int value) {
        if (value != EsimSwitchContract.GPIO_PSIM2 && value != EsimSwitchContract.GPIO_ESIM) {
            Log.w(TAG, "setEsimGpio: invalid value " + value);
            return -1;
        }
        IBinder b = mEsimHal.get();
        if (b == null) {
            return -1;
        }
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(EsimSwitchContract.IOplusEsim.DESCRIPTOR);
            data.writeInt(value);
            if (!b.transact(EsimSwitchContract.IOplusEsim.TX_SET_ESIM_GPIO, data, reply, 0)) {
                Log.w(TAG, "setEsimGpio: unimplemented");
                return -1;
            }
            reply.readException();
            int ret = reply.readInt();
            Log.i(TAG, "setEsimGpio(" + value + ") -> " + ret);
            return ret;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "setEsimGpio(" + value + ") failed: " + e);
            return -1;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /** QMI UIM power control fallback (0 = power down, 1 = power up). */
    int setUimPower(int value) {
        IBinder b = mEsimHal.get();
        if (b == null) {
            return -1;
        }
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(EsimSwitchContract.IOplusEsim.DESCRIPTOR);
            data.writeInt(value);
            if (!b.transact(EsimSwitchContract.IOplusEsim.TX_SET_UIM_POWER, data, reply, 0)) {
                Log.w(TAG, "setUimPower: unimplemented");
                return -1;
            }
            reply.readException();
            int ret = reply.readInt();
            Log.i(TAG, "setUimPower(" + value + ") -> " + ret);
            return ret;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "setUimPower(" + value + ") failed: " + e);
            return -1;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /**
     * Best-effort oneway ISubsysRadio/slot1.setEsimStatus(serial, status) matching
     * stock OplusEsimController.updateModemFeature(). Does not call setCallback() so any
     * existing subsystem callback owner is undisturbed.
     */
    void notifyModemEsimStatus(int status) {
        IBinder b = mSubsysRadio.get();
        if (b == null) {
            return;
        }
        Parcel data = Parcel.obtain(b);
        try {
            data.writeInterfaceToken(EsimSwitchContract.ISubsysRadio.DESCRIPTOR);
            data.writeInt(sSerial.incrementAndGet());
            data.writeInt(status);
            boolean ok = b.transact(EsimSwitchContract.ISubsysRadio.TX_SET_ESIM_STATUS,
                    data, null, IBinder.FLAG_ONEWAY);
            Log.i(TAG, "ISubsysRadio.setEsimStatus(" + status + ") -> " + ok);
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "ISubsysRadio.setEsimStatus(" + status + ") failed: " + e);
        } finally {
            data.recycle();
        }
    }
}

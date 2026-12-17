// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.esimswitch;

import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Hand-written AIDL client for stock {@code vendor.oplus.hardware.esim.IOplusEsim/default} (V1)
 * and stock two-stage modem eSIM status notification:
 * {@code vendor.oplus.hardware.subsys_interface.subsys_radio.ISubsysRadio/slot1} (V2, tx 262)
 * with fallback to {@code vendor.oplus.hardware.radio.IRadioStable/OplusRadio0}
 * ({@code IOplusRadio} V4, tx 16, QMI OEM 0x73), matching stock
 * {@code OplusEsimController.updateModemFeature()} and {@code EventHandler case 1000}.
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

    private final HalBinder mOplusRadio = HalBinder.forService(
            EsimSwitchContract.IOplusRadio.SERVICE_NAME,
            EsimSwitchContract.IOplusRadio.DESCRIPTOR,
            EsimSwitchContract.IOplusRadio.VERSION,
            EsimSwitchContract.IOplusRadio.HASH);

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
                Log.e(TAG, "getEsimGpio: unimplemented");
                return EsimSwitchContract.GPIO_UNKNOWN;
            }
            reply.readException();
            int val = reply.readInt();
            Log.d(TAG, "getEsimGpio -> " + val);
            return val;
        } catch (RemoteException | RuntimeException e) {
            Log.e(TAG, "getEsimGpio failed", e);
            return EsimSwitchContract.GPIO_UNKNOWN;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /** Drives slot-1 GPIO mux (0 = SIM 2, 1 = eSIM). Returns target on success, -1 on error. */
    int setEsimGpio(int value) {
        if (value != EsimSwitchContract.GPIO_PSIM2 && value != EsimSwitchContract.GPIO_ESIM) {
            Log.e(TAG, "setEsimGpio: invalid value " + value);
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
                Log.e(TAG, "setEsimGpio: unimplemented");
                return -1;
            }
            reply.readException();
            int ret = reply.readInt();
            Log.i(TAG, "setEsimGpio(" + value + ") -> " + ret);
            return ret;
        } catch (RemoteException | RuntimeException e) {
            Log.e(TAG, "setEsimGpio(" + value + ") failed", e);
            return -1;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /**
     * Notifies the modem of slot-1 eSIM status matching stock
     * {@code OplusEsimController.updateModemFeature()} + {@code EventHandler case 1000}:
     * tries {@code ISubsysRadio/slot1.setEsimStatus(serial, status)} first and falls back to
     * {@code IOplusRadio/OplusRadio0.setModemEsimStatus(serial, enabled)} (QMI OEM 0x73) if
     * {@code ISubsysRadio} fails. Neither path calls {@code setCallback()}, leaving existing
     * callback owners undisturbed.
     *
     * @return {@code true} if either modem HAL accepted the notification, {@code false} if both failed.
     */
    boolean notifyModemEsimStatus(int status) {
        if (notifyViaSubsysRadio(status)) {
            return true;
        }
        Log.w(TAG, "ISubsysRadio/slot1.setEsimStatus(" + status
                + ") unavailable/failed; falling back to IOplusRadio.setModemEsimStatus");
        if (notifyViaOplusRadio(status == EsimSwitchContract.GPIO_ESIM)) {
            return true;
        }
        Log.e(TAG, "Modem eSIM status notification failed on both ISubsysRadio/slot1 and "
                + "IOplusRadio/OplusRadio0 for status=" + status);
        return false;
    }

    private boolean notifyViaSubsysRadio(int status) {
        IBinder b = mSubsysRadio.get();
        if (b == null) {
            return false;
        }
        Parcel data = Parcel.obtain(b);
        try {
            data.writeInterfaceToken(EsimSwitchContract.ISubsysRadio.DESCRIPTOR);
            data.writeInt(sSerial.incrementAndGet());
            data.writeInt(status);
            boolean ok = b.transact(EsimSwitchContract.ISubsysRadio.TX_SET_ESIM_STATUS,
                    data, null, IBinder.FLAG_ONEWAY);
            Log.i(TAG, "ISubsysRadio.setEsimStatus(" + status + ") -> " + ok);
            return ok;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "ISubsysRadio.setEsimStatus(" + status + ") failed", e);
            return false;
        } finally {
            data.recycle();
        }
    }

    private boolean notifyViaOplusRadio(boolean enabled) {
        IBinder b = mOplusRadio.get();
        if (b == null) {
            return false;
        }
        Parcel data = Parcel.obtain(b);
        try {
            data.writeInterfaceToken(EsimSwitchContract.IOplusRadio.DESCRIPTOR);
            data.writeInt(sSerial.incrementAndGet());
            data.writeBoolean(enabled);
            boolean ok = b.transact(EsimSwitchContract.IOplusRadio.TX_SET_MODEM_ESIM_STATUS,
                    data, null, IBinder.FLAG_ONEWAY);
            Log.i(TAG, "IOplusRadio.setModemEsimStatus(" + enabled + ") -> " + ok);
            return ok;
        } catch (RemoteException | RuntimeException e) {
            Log.e(TAG, "IOplusRadio.setModemEsimStatus(" + enabled + ") failed", e);
            return false;
        } finally {
            data.recycle();
        }
    }
}

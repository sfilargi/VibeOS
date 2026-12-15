// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

import static org.vibeos.macan.nrdualsim.NrDualSimContract.OPLUS_RADIO_DESCRIPTOR;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.OPLUS_RADIO_HASH;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.OPLUS_RADIO_INDICATION_DESCRIPTOR;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.OPLUS_RADIO_RESPONSE_DESCRIPTOR;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.OPLUS_RADIO_RESP_GET_NR_MODE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.OPLUS_RADIO_RESP_GET_VONR_ENABLED;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.OPLUS_RADIO_RESP_SET_NR_MODE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.OPLUS_RADIO_RESP_SET_VONR_ENABLED;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.OPLUS_RADIO_TX_GET_NR_MODE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.OPLUS_RADIO_TX_GET_VONR_ENABLED;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.OPLUS_RADIO_TX_SET_CALLBACK;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.OPLUS_RADIO_TX_SET_NR_MODE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.OPLUS_RADIO_TX_SET_VONR_ENABLED;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.OPLUS_RADIO_VERSION;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Direct stable-AIDL client for {@code vendor.oplus.hardware.radio.IRadioStable/OplusRadio<slot>}
 * (descriptor {@code vendor.oplus.hardware.radio.IOplusRadio}, V4).
 *
 * <p>Handles SA/NSA mode ({@code setNrMode}/{@code getNrMode}) and VoNR
 * ({@code setVoNrEnabled}/{@code getVoNrEnabled}) on macan's {@code qcrilNrd}.
 */
final class OplusRadioHal {
    private static final String TAG = HalBinder.TAG;

    interface Listener {
        void onNrModeResponse(int slotId, int error, int mode);
        void onVoNrEnabledResponse(int slotId, int error, boolean enabled);
        void onHalDied(int slotId);
    }

    private final int mSlotId;
    private final Listener mListener;
    private final HalBinder mBinder;
    private final AtomicInteger mSerial = new AtomicInteger(100);
    private final ResponseStub mResponseStub = new ResponseStub();
    private final IndicationStub mIndicationStub = new IndicationStub();
    private volatile boolean mCallbacksRegistered;

    OplusRadioHal(int slotId, Listener listener) {
        mSlotId = slotId;
        mListener = listener;
        mBinder = new HalBinder(
                NrDualSimContract.oplusRadioService(slotId),
                OPLUS_RADIO_DESCRIPTOR,
                OPLUS_RADIO_VERSION,
                OPLUS_RADIO_HASH,
                () -> {
                    mCallbacksRegistered = false;
                    if (mListener != null) {
                        mListener.onHalDied(mSlotId);
                    }
                });
    }

    String statusSummary() {
        return "OplusRadio" + mSlotId + ":" + mBinder.statusSummary()
                + (mCallbacksRegistered ? "+cb" : "");
    }

    synchronized boolean ensureConnected() {
        IBinder b = mBinder.get();
        if (b == null) {
            mCallbacksRegistered = false;
            return false;
        }
        if (mCallbacksRegistered) {
            return true;
        }
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(OPLUS_RADIO_DESCRIPTOR);
            data.writeStrongBinder(mResponseStub);
            data.writeStrongBinder(mIndicationStub);
            // setCallback is two-way (flags = 0) on IOplusRadio.
            b.transact(OPLUS_RADIO_TX_SET_CALLBACK, data, reply, 0);
            reply.readException();
            mCallbacksRegistered = true;
            Log.i(TAG, "OplusRadio" + mSlotId + ": callbacks registered");
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "OplusRadio" + mSlotId + " setCallback failed: " + e);
            return false;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    boolean setNrMode(int halMode) {
        if (!ensureConnected()) {
            return false;
        }
        IBinder b = mBinder.get();
        if (b == null) {
            return false;
        }
        int serial = mSerial.incrementAndGet();
        Parcel data = Parcel.obtain(b);
        try {
            data.writeInterfaceToken(OPLUS_RADIO_DESCRIPTOR);
            data.writeInt(serial);
            data.writeInt(halMode);
            b.transact(OPLUS_RADIO_TX_SET_NR_MODE, data, null, IBinder.FLAG_ONEWAY);
            Log.i(TAG, "OplusRadio" + mSlotId + " setNrMode(serial=" + serial
                    + ", halMode=" + halMode + ")");
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "OplusRadio" + mSlotId + " setNrMode failed: " + e);
            return false;
        } finally {
            data.recycle();
        }
    }

    boolean getNrMode() {
        if (!ensureConnected()) {
            return false;
        }
        IBinder b = mBinder.get();
        if (b == null) {
            return false;
        }
        int serial = mSerial.incrementAndGet();
        Parcel data = Parcel.obtain(b);
        try {
            data.writeInterfaceToken(OPLUS_RADIO_DESCRIPTOR);
            data.writeInt(serial);
            b.transact(OPLUS_RADIO_TX_GET_NR_MODE, data, null, IBinder.FLAG_ONEWAY);
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "OplusRadio" + mSlotId + " getNrMode failed: " + e);
            return false;
        } finally {
            data.recycle();
        }
    }

    boolean setVoNrEnabled(boolean enabled) {
        if (!ensureConnected()) {
            return false;
        }
        IBinder b = mBinder.get();
        if (b == null) {
            return false;
        }
        int serial = mSerial.incrementAndGet();
        Parcel data = Parcel.obtain(b);
        try {
            data.writeInterfaceToken(OPLUS_RADIO_DESCRIPTOR);
            data.writeInt(serial);
            data.writeBoolean(enabled);
            b.transact(OPLUS_RADIO_TX_SET_VONR_ENABLED, data, null, IBinder.FLAG_ONEWAY);
            Log.i(TAG, "OplusRadio" + mSlotId + " setVoNrEnabled(serial=" + serial
                    + ", enabled=" + enabled + ")");
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "OplusRadio" + mSlotId + " setVoNrEnabled failed: " + e);
            return false;
        } finally {
            data.recycle();
        }
    }

    boolean getVoNrEnabled() {
        if (!ensureConnected()) {
            return false;
        }
        IBinder b = mBinder.get();
        if (b == null) {
            return false;
        }
        int serial = mSerial.incrementAndGet();
        Parcel data = Parcel.obtain(b);
        try {
            data.writeInterfaceToken(OPLUS_RADIO_DESCRIPTOR);
            data.writeInt(serial);
            b.transact(OPLUS_RADIO_TX_GET_VONR_ENABLED, data, null, IBinder.FLAG_ONEWAY);
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "OplusRadio" + mSlotId + " getVoNrEnabled failed: " + e);
            return false;
        } finally {
            data.recycle();
        }
    }

    private final class ResponseStub extends Binder {
        ResponseStub() {
            markVintfStability();
            attachInterface(null, OPLUS_RADIO_RESPONSE_DESCRIPTOR);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code < FIRST_CALL_TRANSACTION || code > LAST_CALL_TRANSACTION) {
                return super.onTransact(code, data, reply, flags);
            }
            data.enforceInterface(OPLUS_RADIO_RESPONSE_DESCRIPTOR);
            if (code == HalBinder.TX_GET_INTERFACE_VERSION) {
                reply.writeNoException();
                reply.writeInt(OPLUS_RADIO_VERSION);
                return true;
            }
            if (code == HalBinder.TX_GET_INTERFACE_HASH) {
                reply.writeNoException();
                reply.writeString(OPLUS_RADIO_HASH);
                return true;
            }
            try {
                switch (code) {
                    case OPLUS_RADIO_RESP_SET_NR_MODE: {
                        int[] info = HalBinder.readTypedIntParcelable(data, 3);
                        int result = data.readInt();
                        int err = (info != null) ? info[2] : -1;
                        Log.i(TAG, "OplusRadio" + mSlotId + " setNrModeResponse err=" + err
                                + " result=" + result);
                        return true;
                    }
                    case OPLUS_RADIO_RESP_GET_NR_MODE: {
                        int[] info = HalBinder.readTypedIntParcelable(data, 3);
                        int mode = data.readInt();
                        int err = (info != null) ? info[2] : -1;
                        if (mListener != null) {
                            mListener.onNrModeResponse(mSlotId, err, mode);
                        }
                        return true;
                    }
                    case OPLUS_RADIO_RESP_SET_VONR_ENABLED: {
                        int[] info = HalBinder.readTypedIntParcelable(data, 3);
                        int err = (info != null) ? info[2] : -1;
                        Log.i(TAG, "OplusRadio" + mSlotId + " setVoNrEnabledResponse err=" + err);
                        return true;
                    }
                    case OPLUS_RADIO_RESP_GET_VONR_ENABLED: {
                        int[] info = HalBinder.readTypedIntParcelable(data, 3);
                        boolean enabled = data.readBoolean();
                        int err = (info != null) ? info[2] : -1;
                        if (mListener != null) {
                            mListener.onVoNrEnabledResponse(mSlotId, err, enabled);
                        }
                        return true;
                    }
                    default:
                        // Ignore other IOplusRadioResponse methods cleanly.
                        return true;
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "OplusRadio" + mSlotId + " response callback " + code + ": " + e);
                return true;
            }
        }
    }

    private static final class IndicationStub extends Binder {
        IndicationStub() {
            markVintfStability();
            attachInterface(null, OPLUS_RADIO_INDICATION_DESCRIPTOR);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code < FIRST_CALL_TRANSACTION || code > LAST_CALL_TRANSACTION) {
                return super.onTransact(code, data, reply, flags);
            }
            data.enforceInterface(OPLUS_RADIO_INDICATION_DESCRIPTOR);
            if (code == HalBinder.TX_GET_INTERFACE_VERSION) {
                reply.writeNoException();
                reply.writeInt(OPLUS_RADIO_VERSION);
                return true;
            }
            if (code == HalBinder.TX_GET_INTERFACE_HASH) {
                reply.writeNoException();
                reply.writeString(OPLUS_RADIO_HASH);
                return true;
            }
            return true;
        }
    }
}

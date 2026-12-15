// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_DESCRIPTOR;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_HASH;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_INDICATION_DESCRIPTOR;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_IND_ON_DDS_SWITCH_CRITERIA;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_IND_ON_DDS_SWITCH_REC;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_IND_ON_NR_ICON_CHANGE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_IND_ON_NR_ICON_TYPE_CHANGE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_RESPONSE_DESCRIPTOR;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_RESP_GET_DDS_SWITCH_CAP;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_RESP_ON_ENABLE_ENDC;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_RESP_ON_ENDC_STATUS;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_RESP_ON_NR_ICON;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_RESP_ON_NR_ICON_TYPE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_RESP_SEND_DATA_DURING_CALL;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_TX_ENABLE_ENDC;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_TX_GET_DDS_SWITCH_CAP;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_TX_QUERY_ENDC_STATUS;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_TX_QUERY_NR_ICON_TYPE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_TX_SEND_DATA_DURING_CALL;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_TX_SET_CALLBACKS;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_VERSION;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Direct stable-AIDL client for {@code vendor.qti.hardware.radio.qtiradio.IQtiRadioStable/slot{1,2}}
 * (descriptor {@code vendor.qti.hardware.radio.qtiradio.IQtiRadio}, V16).
 *
 * <p>Provides real-time modem NR icon type indications ({@code 0=NONE, 1=BASIC, 2=UWB}),
 * EN-DC power control ({@code enableEndc}/{@code queryEndcStatus}), and legacy per-slot
 * DDS switch fallback.
 */
final class QtiRadioHal {
    private static final String TAG = HalBinder.TAG;

    interface Listener {
        void onNrIconTypeChanged(int slotId, int iconType);
        void onEndcStatusResponse(int slotId, int errorCode, int endcStatus);
        void onDdsSwitchCapability(int slotId, boolean supported);
        void onDdsSwitchRecommendation(int slotId, int recommendedSlotId);
        void onHalDied(int slotId);
    }

    private final int mSlotId;
    private final Listener mListener;
    private final HalBinder mBinder;
    private final AtomicInteger mSerial = new AtomicInteger(1000);
    private final ResponseStub mResponseStub = new ResponseStub();
    private final IndicationStub mIndicationStub = new IndicationStub();
    private volatile boolean mCallbacksRegistered;

    QtiRadioHal(int slotId, Listener listener) {
        mSlotId = slotId;
        mListener = listener;
        mBinder = new HalBinder(
                NrDualSimContract.qtiRadioService(slotId),
                QTI_RADIO_DESCRIPTOR,
                QTI_RADIO_VERSION,
                QTI_RADIO_HASH,
                () -> {
                    mCallbacksRegistered = false;
                    if (mListener != null) {
                        mListener.onHalDied(mSlotId);
                    }
                });
    }

    String statusSummary() {
        return "QtiRadioSlot" + (mSlotId + 1) + ":" + mBinder.statusSummary()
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
        try {
            data.writeInterfaceToken(QTI_RADIO_DESCRIPTOR);
            data.writeStrongBinder(mResponseStub);
            data.writeStrongBinder(mIndicationStub);
            b.transact(QTI_RADIO_TX_SET_CALLBACKS, data, null, IBinder.FLAG_ONEWAY);
            mCallbacksRegistered = true;
            Log.i(TAG, "QtiRadio slot" + (mSlotId + 1) + ": callbacks registered");
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "QtiRadio slot" + (mSlotId + 1) + " setCallbacks failed: " + e);
            return false;
        } finally {
            data.recycle();
        }
    }

    boolean queryNrIconType() {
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
            data.writeInterfaceToken(QTI_RADIO_DESCRIPTOR);
            data.writeInt(serial);
            b.transact(QTI_RADIO_TX_QUERY_NR_ICON_TYPE, data, null, IBinder.FLAG_ONEWAY);
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "QtiRadio slot" + (mSlotId + 1) + " queryNrIconType failed: " + e);
            return false;
        } finally {
            data.recycle();
        }
    }

    boolean enableEndc(boolean enable) {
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
            data.writeInterfaceToken(QTI_RADIO_DESCRIPTOR);
            data.writeInt(serial);
            data.writeBoolean(enable);
            b.transact(QTI_RADIO_TX_ENABLE_ENDC, data, null, IBinder.FLAG_ONEWAY);
            Log.i(TAG, "QtiRadio slot" + (mSlotId + 1) + " enableEndc(serial=" + serial
                    + ", enable=" + enable + ")");
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "QtiRadio slot" + (mSlotId + 1) + " enableEndc failed: " + e);
            return false;
        } finally {
            data.recycle();
        }
    }

    boolean queryEndcStatus() {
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
            data.writeInterfaceToken(QTI_RADIO_DESCRIPTOR);
            data.writeInt(serial);
            b.transact(QTI_RADIO_TX_QUERY_ENDC_STATUS, data, null, IBinder.FLAG_ONEWAY);
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "QtiRadio slot" + (mSlotId + 1) + " queryEndcStatus failed: " + e);
            return false;
        } finally {
            data.recycle();
        }
    }

    boolean getDdsSwitchCapability() {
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
            data.writeInterfaceToken(QTI_RADIO_DESCRIPTOR);
            data.writeInt(serial);
            b.transact(QTI_RADIO_TX_GET_DDS_SWITCH_CAP, data, null, IBinder.FLAG_ONEWAY);
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "QtiRadio slot" + (mSlotId + 1) + " getDdsSwitchCapability failed: " + e);
            return false;
        } finally {
            data.recycle();
        }
    }

    boolean sendUserPreferenceForDataDuringVoiceCall(boolean allowed) {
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
            data.writeInterfaceToken(QTI_RADIO_DESCRIPTOR);
            data.writeInt(serial);
            data.writeBoolean(allowed);
            b.transact(QTI_RADIO_TX_SEND_DATA_DURING_CALL, data, null, IBinder.FLAG_ONEWAY);
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "QtiRadio slot" + (mSlotId + 1)
                    + " sendUserPreferenceForDataDuringVoiceCall failed: " + e);
            return false;
        } finally {
            data.recycle();
        }
    }

    private final class ResponseStub extends Binder {
        ResponseStub() {
            markVintfStability();
            attachInterface(null, QTI_RADIO_RESPONSE_DESCRIPTOR);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code < FIRST_CALL_TRANSACTION || code > LAST_CALL_TRANSACTION) {
                return super.onTransact(code, data, reply, flags);
            }
            data.enforceInterface(QTI_RADIO_RESPONSE_DESCRIPTOR);
            if (code == HalBinder.TX_GET_INTERFACE_VERSION) {
                reply.writeNoException();
                reply.writeInt(QTI_RADIO_VERSION);
                return true;
            }
            if (code == HalBinder.TX_GET_INTERFACE_HASH) {
                reply.writeNoException();
                reply.writeString(QTI_RADIO_HASH);
                return true;
            }
            try {
                switch (code) {
                    case QTI_RADIO_RESP_ON_NR_ICON_TYPE: {
                        int serial = data.readInt();
                        int errorCode = data.readInt();
                        int iconType = data.readInt();
                        if (errorCode == 0 && mListener != null) {
                            mListener.onNrIconTypeChanged(mSlotId, iconType);
                        }
                        return true;
                    }
                    case QTI_RADIO_RESP_ON_NR_ICON: {
                        int serial = data.readInt();
                        int errorCode = data.readInt();
                        int[] nrIcon = HalBinder.readTypedIntParcelable(data, 2);
                        if (errorCode == 0 && nrIcon != null && mListener != null) {
                            mListener.onNrIconTypeChanged(mSlotId, nrIcon[0]);
                        }
                        return true;
                    }
                    case QTI_RADIO_RESP_ON_ENABLE_ENDC: {
                        int serial = data.readInt();
                        int errorCode = data.readInt();
                        int status = data.readInt();
                        Log.i(TAG, "QtiRadio slot" + (mSlotId + 1) + " onEnableEndcResponse err="
                                + errorCode + " status=" + status);
                        return true;
                    }
                    case QTI_RADIO_RESP_ON_ENDC_STATUS: {
                        int serial = data.readInt();
                        int errorCode = data.readInt();
                        int endcStatus = data.readInt();
                        if (mListener != null) {
                            mListener.onEndcStatusResponse(mSlotId, errorCode, endcStatus);
                        }
                        return true;
                    }
                    case QTI_RADIO_RESP_GET_DDS_SWITCH_CAP: {
                        int serial = data.readInt();
                        int errorCode = data.readInt();
                        boolean support = data.readBoolean();
                        if (errorCode == 0 && mListener != null) {
                            mListener.onDdsSwitchCapability(mSlotId, support);
                        }
                        return true;
                    }
                    case QTI_RADIO_RESP_SEND_DATA_DURING_CALL: {
                        int serial = data.readInt();
                        int errorCode = data.readInt();
                        Log.i(TAG, "QtiRadio slot" + (mSlotId + 1)
                                + " sendUserPreferenceForDataDuringVoiceCall err=" + errorCode);
                        return true;
                    }
                    default:
                        return true;
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "QtiRadio slot" + (mSlotId + 1) + " response callback " + code
                        + ": " + e);
                return true;
            }
        }
    }

    private final class IndicationStub extends Binder {
        IndicationStub() {
            markVintfStability();
            attachInterface(null, QTI_RADIO_INDICATION_DESCRIPTOR);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code < FIRST_CALL_TRANSACTION || code > LAST_CALL_TRANSACTION) {
                return super.onTransact(code, data, reply, flags);
            }
            data.enforceInterface(QTI_RADIO_INDICATION_DESCRIPTOR);
            if (code == HalBinder.TX_GET_INTERFACE_VERSION) {
                reply.writeNoException();
                reply.writeInt(QTI_RADIO_VERSION);
                return true;
            }
            if (code == HalBinder.TX_GET_INTERFACE_HASH) {
                reply.writeNoException();
                reply.writeString(QTI_RADIO_HASH);
                return true;
            }
            try {
                switch (code) {
                    case QTI_RADIO_IND_ON_NR_ICON_TYPE_CHANGE: {
                        int iconType = data.readInt();
                        if (mListener != null) {
                            mListener.onNrIconTypeChanged(mSlotId, iconType);
                        }
                        return true;
                    }
                    case QTI_RADIO_IND_ON_NR_ICON_CHANGE: {
                        int[] nrIcon = HalBinder.readTypedIntParcelable(data, 2);
                        if (nrIcon != null && mListener != null) {
                            mListener.onNrIconTypeChanged(mSlotId, nrIcon[0]);
                        }
                        return true;
                    }
                    case QTI_RADIO_IND_ON_DDS_SWITCH_CRITERIA: {
                        boolean telephonyUse = data.readBoolean();
                        Log.d(TAG, "QtiRadio slot" + (mSlotId + 1)
                                + " onDdsSwitchCriteriaChange=" + telephonyUse);
                        return true;
                    }
                    case QTI_RADIO_IND_ON_DDS_SWITCH_REC: {
                        int recSlot = data.readInt();
                        if (mListener != null) {
                            mListener.onDdsSwitchRecommendation(mSlotId, recSlot);
                        }
                        return true;
                    }
                    default:
                        return true;
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "QtiRadio slot" + (mSlotId + 1) + " indication callback " + code
                        + ": " + e);
                return true;
            }
        }
    }
}

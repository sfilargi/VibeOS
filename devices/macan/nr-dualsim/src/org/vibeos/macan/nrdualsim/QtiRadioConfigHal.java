// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_CFG_IND_ON_DDS_SWITCH_CAP_CHANGED;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_CFG_IND_ON_DDS_SWITCH_CRITERIA;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_CFG_IND_ON_DDS_SWITCH_REC;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_CFG_IND_ON_DUAL_DATA_CAP_CHANGED;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_CFG_IND_ON_DUAL_DATA_REC;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_CFG_RESP_GET_DDS_SWITCH_CAP;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_CFG_RESP_GET_DUAL_DATA_CAP;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_CFG_RESP_SEND_DATA_DURING_CALL;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_CFG_RESP_SET_DUAL_DATA_PREF;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_CFG_TX_GET_DDS_SWITCH_CAP;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_CFG_TX_GET_DUAL_DATA_CAP;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_CFG_TX_SEND_DATA_DURING_CALL;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_CFG_TX_SET_CALLBACKS;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_CFG_TX_SET_DUAL_DATA_PREF;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_CONFIG_DESCRIPTOR;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_CONFIG_HASH;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_CONFIG_INDICATION_DESCRIPTOR;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_CONFIG_RESPONSE_DESCRIPTOR;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_CONFIG_SERVICE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.QTI_RADIO_CONFIG_VERSION;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Direct stable-AIDL client for
 * {@code vendor.qti.hardware.radio.qtiradioconfig.IQtiRadioConfig/default} (V6).
 *
 * <p>Safe to register callbacks here on VibeOS: ported {@code ims.apk}
 * ({@code org.codeaurora.ims.QtiRadioConfigAidl}) only calls synchronous {@code isFeatureSupported}
 * and never calls {@code setCallbacks}.
 */
final class QtiRadioConfigHal {
    private static final String TAG = HalBinder.TAG;

    interface Listener {
        void onDualDataCapabilityChanged(boolean supported);
        void onDualDataRecommendation(int sub, int action);
        void onDdsSwitchCapabilityChanged(boolean supported);
        void onDdsSwitchRecommendation(int recommendedSlotId);
        void onHalDied();
    }

    private final Listener mListener;
    private final HalBinder mBinder;
    private final AtomicInteger mSerial = new AtomicInteger(2000);
    private final ResponseStub mResponseStub = new ResponseStub();
    private final IndicationStub mIndicationStub = new IndicationStub();
    private volatile boolean mCallbacksRegistered;

    QtiRadioConfigHal(Listener listener) {
        mListener = listener;
        mBinder = new HalBinder(
                QTI_RADIO_CONFIG_SERVICE,
                QTI_RADIO_CONFIG_DESCRIPTOR,
                QTI_RADIO_CONFIG_VERSION,
                QTI_RADIO_CONFIG_HASH,
                () -> {
                    mCallbacksRegistered = false;
                    if (mListener != null) {
                        mListener.onHalDied();
                    }
                });
    }

    String statusSummary() {
        return "QtiRadioConfig:" + mBinder.statusSummary()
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
            data.writeInterfaceToken(QTI_RADIO_CONFIG_DESCRIPTOR);
            data.writeStrongBinder(mResponseStub);
            data.writeStrongBinder(mIndicationStub);
            b.transact(QTI_CFG_TX_SET_CALLBACKS, data, null, IBinder.FLAG_ONEWAY);
            mCallbacksRegistered = true;
            Log.i(TAG, "QtiRadioConfig: callbacks registered");
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "QtiRadioConfig setCallbacks failed: " + e);
            return false;
        } finally {
            data.recycle();
        }
    }

    boolean getDualDataCapability() {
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
            data.writeInterfaceToken(QTI_RADIO_CONFIG_DESCRIPTOR);
            data.writeInt(serial);
            b.transact(QTI_CFG_TX_GET_DUAL_DATA_CAP, data, null, IBinder.FLAG_ONEWAY);
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "QtiRadioConfig getDualDataCapability failed: " + e);
            return false;
        } finally {
            data.recycle();
        }
    }

    boolean setDualDataUserPreference(boolean enable) {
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
            data.writeInterfaceToken(QTI_RADIO_CONFIG_DESCRIPTOR);
            data.writeInt(serial);
            data.writeBoolean(enable);
            b.transact(QTI_CFG_TX_SET_DUAL_DATA_PREF, data, null, IBinder.FLAG_ONEWAY);
            Log.i(TAG, "QtiRadioConfig setDualDataUserPreference(serial=" + serial
                    + ", enable=" + enable + ")");
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "QtiRadioConfig setDualDataUserPreference failed: " + e);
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
            data.writeInterfaceToken(QTI_RADIO_CONFIG_DESCRIPTOR);
            data.writeInt(serial);
            b.transact(QTI_CFG_TX_GET_DDS_SWITCH_CAP, data, null, IBinder.FLAG_ONEWAY);
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "QtiRadioConfig getDdsSwitchCapability failed: " + e);
            return false;
        } finally {
            data.recycle();
        }
    }

    boolean sendUserPreferenceForDataDuringVoiceCall(boolean[] isAllowedOnSlot) {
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
            data.writeInterfaceToken(QTI_RADIO_CONFIG_DESCRIPTOR);
            data.writeInt(serial);
            data.writeBooleanArray(isAllowedOnSlot);
            b.transact(QTI_CFG_TX_SEND_DATA_DURING_CALL, data, null, IBinder.FLAG_ONEWAY);
            Log.i(TAG, "QtiRadioConfig sendUserPreferenceForDataDuringVoiceCall(serial="
                    + serial + ", allowed=" + Arrays.toString(isAllowedOnSlot) + ")");
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "QtiRadioConfig sendUserPreferenceForDataDuringVoiceCall failed: " + e);
            return false;
        } finally {
            data.recycle();
        }
    }

    private final class ResponseStub extends Binder {
        ResponseStub() {
            markVintfStability();
            attachInterface(null, QTI_RADIO_CONFIG_RESPONSE_DESCRIPTOR);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code < FIRST_CALL_TRANSACTION || code > LAST_CALL_TRANSACTION) {
                return super.onTransact(code, data, reply, flags);
            }
            data.enforceInterface(QTI_RADIO_CONFIG_RESPONSE_DESCRIPTOR);
            if (code == HalBinder.TX_GET_INTERFACE_VERSION) {
                reply.writeNoException();
                reply.writeInt(QTI_RADIO_CONFIG_VERSION);
                return true;
            }
            if (code == HalBinder.TX_GET_INTERFACE_HASH) {
                reply.writeNoException();
                reply.writeString(QTI_RADIO_CONFIG_HASH);
                return true;
            }
            try {
                switch (code) {
                    case QTI_CFG_RESP_GET_DUAL_DATA_CAP: {
                        int[] info = HalBinder.readTypedIntParcelable(data, 2);
                        boolean support = data.readBoolean();
                        int err = (info != null) ? info[1] : -1;
                        Log.i(TAG, "QtiRadioConfig getDualDataCapabilityResponse err=" + err
                                + " support=" + support);
                        if (err == 0 && mListener != null) {
                            mListener.onDualDataCapabilityChanged(support);
                        }
                        return true;
                    }
                    case QTI_CFG_RESP_SET_DUAL_DATA_PREF: {
                        int[] info = HalBinder.readTypedIntParcelable(data, 2);
                        int err = (info != null) ? info[1] : -1;
                        Log.i(TAG, "QtiRadioConfig setDualDataUserPreferenceResponse err=" + err);
                        return true;
                    }
                    case QTI_CFG_RESP_GET_DDS_SWITCH_CAP: {
                        int[] info = HalBinder.readTypedIntParcelable(data, 2);
                        boolean support = data.readBoolean();
                        int err = (info != null) ? info[1] : -1;
                        Log.i(TAG, "QtiRadioConfig getDdsSwitchCapabilityResponse err=" + err
                                + " support=" + support);
                        if (err == 0 && mListener != null) {
                            mListener.onDdsSwitchCapabilityChanged(support);
                        }
                        return true;
                    }
                    case QTI_CFG_RESP_SEND_DATA_DURING_CALL: {
                        int[] info = HalBinder.readTypedIntParcelable(data, 2);
                        int err = (info != null) ? info[1] : -1;
                        Log.i(TAG, "QtiRadioConfig sendUserPreferenceForDataDuringVoiceCallResponse"
                                + " err=" + err);
                        return true;
                    }
                    default:
                        return true;
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "QtiRadioConfig response callback " + code + ": " + e);
                return true;
            }
        }
    }

    private final class IndicationStub extends Binder {
        IndicationStub() {
            markVintfStability();
            attachInterface(null, QTI_RADIO_CONFIG_INDICATION_DESCRIPTOR);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code < FIRST_CALL_TRANSACTION || code > LAST_CALL_TRANSACTION) {
                return super.onTransact(code, data, reply, flags);
            }
            data.enforceInterface(QTI_RADIO_CONFIG_INDICATION_DESCRIPTOR);
            if (code == HalBinder.TX_GET_INTERFACE_VERSION) {
                reply.writeNoException();
                reply.writeInt(QTI_RADIO_CONFIG_VERSION);
                return true;
            }
            if (code == HalBinder.TX_GET_INTERFACE_HASH) {
                reply.writeNoException();
                reply.writeString(QTI_RADIO_CONFIG_HASH);
                return true;
            }
            try {
                switch (code) {
                    case QTI_CFG_IND_ON_DUAL_DATA_CAP_CHANGED: {
                        boolean support = data.readBoolean();
                        if (mListener != null) {
                            mListener.onDualDataCapabilityChanged(support);
                        }
                        return true;
                    }
                    case QTI_CFG_IND_ON_DUAL_DATA_REC: {
                        int[] rec = HalBinder.readTypedIntParcelable(data, 2);
                        if (rec != null && mListener != null) {
                            mListener.onDualDataRecommendation(rec[0], rec[1]);
                        }
                        return true;
                    }
                    case QTI_CFG_IND_ON_DDS_SWITCH_CAP_CHANGED: {
                        boolean support = data.readBoolean();
                        if (mListener != null) {
                            mListener.onDdsSwitchCapabilityChanged(support);
                        }
                        return true;
                    }
                    case QTI_CFG_IND_ON_DDS_SWITCH_CRITERIA: {
                        boolean telephonyUse = data.readBoolean();
                        Log.d(TAG, "QtiRadioConfig onDdsSwitchCriteriaChanged=" + telephonyUse);
                        return true;
                    }
                    case QTI_CFG_IND_ON_DDS_SWITCH_REC: {
                        int recSlot = data.readInt();
                        if (mListener != null) {
                            mListener.onDdsSwitchRecommendation(recSlot);
                        }
                        return true;
                    }
                    default:
                        return true;
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "QtiRadioConfig indication callback " + code + ": " + e);
                return true;
            }
        }
    }
}

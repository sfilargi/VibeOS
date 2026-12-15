// SPDX-License-Identifier: Apache-2.0
package org.vibeos.rfexposure;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Log;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Hand-written binder plumbing for the stock OnePlus subsystem HALs (stable AIDL,
 * NDK backend on the vendor side). Descriptors, versions, hashes and transaction
 * codes come from {@link SubsysContract}, generated from the stock stubs; the
 * parcel layouts below are the ones the generator checked.
 */
final class SubsysHal {
    static final String TAG = "RfExposure";

    /** AIDL meta transactions (IBinder.LAST_CALL_TRANSACTION - 1 and - 0). */
    private static final int TX_GET_INTERFACE_HASH = 16777214;
    private static final int TX_GET_INTERFACE_VERSION = 16777215;

    /** Stock SubsysServiceState values. */
    static final int SERVICE_STATE_UNAVAILABLE = 0;
    static final int SERVICE_STATE_AVAILABLE = 1;

    private static final AtomicInteger sSerial = new AtomicInteger(0x52460000);

    private SubsysHal() {}

    static int nextSerial() {
        return sSerial.incrementAndGet();
    }

    /** Non-blocking check for a declared HAL instance; returns null if not declared or not up yet. */
    static IBinder checkService(String descriptor, String instance) {
        String name = descriptor + "/" + instance;
        if (!ServiceManager.isDeclared(name)) {
            Log.w(TAG, name + ": not declared");
            return null;
        }
        return ServiceManager.checkService(name);
    }

    /** The server's frozen interface version, or -1. */
    static int remoteVersion(IBinder b, String descriptor) {
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(descriptor);
            if (!b.transact(TX_GET_INTERFACE_VERSION, data, reply, 0)) {
                return -1;
            }
            reply.readException();
            return reply.readInt();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, descriptor + ": getInterfaceVersion: " + e);
            return -1;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /** The server's interface hash, or null. */
    static String remoteHash(IBinder b, String descriptor) {
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(descriptor);
            if (!b.transact(TX_GET_INTERFACE_HASH, data, reply, 0)) {
                return null;
            }
            reply.readException();
            return reply.readString();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, descriptor + ": getInterfaceHash: " + e);
            return null;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /** setCallback(response, indication): synchronous, no return value. */
    static boolean setCallback(IBinder b, String descriptor, int code, IBinder response,
            IBinder indication) {
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(descriptor);
            data.writeStrongBinder(response);
            data.writeStrongBinder(indication);
            if (!b.transact(code, data, reply, 0)) {
                Log.w(TAG, descriptor + ": setCallback: not implemented");
                return false;
            }
            reply.readException();
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, descriptor + ": setCallback: " + e);
            return false;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /** A oneway request whose only argument is the serial: (I)V. */
    static boolean request(IBinder b, String descriptor, int code, int serial) {
        Parcel data = Parcel.obtain(b);
        try {
            data.writeInterfaceToken(descriptor);
            data.writeInt(serial);
            return b.transact(code, data, null, IBinder.FLAG_ONEWAY);
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, descriptor + ": request " + code + ": " + e);
            return false;
        } finally {
            data.recycle();
        }
    }

    /** A oneway request with (serial, arg1): (II)V (setSarControlState, setRtSarMode). */
    static boolean requestInt(IBinder b, String descriptor, int code, int serial, int arg1) {
        Parcel data = Parcel.obtain(b);
        try {
            data.writeInterfaceToken(descriptor);
            data.writeInt(serial);
            data.writeInt(arg1);
            return b.transact(code, data, null, IBinder.FLAG_ONEWAY);
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, descriptor + ": requestInt " + code + ": " + e);
            return false;
        } finally {
            data.recycle();
        }
    }

    /** A oneway request with (serial, arg1, arg2): (III)V (setSarState). */
    static boolean requestTwoInts(IBinder b, String descriptor, int code, int serial, int arg1,
            int arg2) {
        Parcel data = Parcel.obtain(b);
        try {
            data.writeInterfaceToken(descriptor);
            data.writeInt(serial);
            data.writeInt(arg1);
            data.writeInt(arg2);
            return b.transact(code, data, null, IBinder.FLAG_ONEWAY);
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, descriptor + ": requestTwoInts " + code + ": " + e);
            return false;
        } finally {
            data.recycle();
        }
    }

    /** SubsysResponseInfo as the stock stub reads it: presence flag, size, type, serial, error. */
    static final class Info {
        int type;
        int serial;
        int error;

        static Info read(Parcel p) {
            if (p.readInt() == 0) {
                return null;
            }
            int start = p.dataPosition();
            int size = p.readInt();
            if (size < 4 || start + size > p.dataSize()) {
                return null;
            }
            Info i = new Info();
            if (size >= 8) i.type = p.readInt();
            if (size >= 12) i.serial = p.readInt();
            if (size >= 16) i.error = p.readInt();
            p.setDataPosition(start + size);
            return i;
        }

        @Override
        public String toString() {
            return "serial=0x" + Integer.toHexString(serial) + " type=" + type + " error=" + error;
        }
    }

    /** MccChangeIndInfo as the stock stub reads it: presence flag, size, mcc, roaming. */
    static final class MccInfo {
        int mcc;
        int roaming;

        static MccInfo read(Parcel p) {
            if (p.readInt() == 0) {
                return null;
            }
            int start = p.dataPosition();
            int size = p.readInt();
            if (size < 4 || start + size > p.dataSize()) {
                return null;
            }
            MccInfo m = new MccInfo();
            if (size >= 8) m.mcc = p.readInt();
            if (size >= 12) m.roaming = p.readInt();
            p.setDataPosition(start + size);
            return m;
        }

        @Override
        public String toString() {
            return "mcc=" + mcc + " roaming=" + roaming;
        }
    }

    /** Receives one interface's calls from the vendor side. */
    interface Handler {
        void onTransact(int code, Parcel data);
    }

    /**
     * A callback object the vendor HAL may call: VINTF stability (a vendor process
     * may not transact on a system-stability binder), and the meta transactions an
     * AIDL client may issue. The handler sees the data after the interface token.
     */
    static final class Callback extends Binder {
        private final String mDescriptor;
        private final int mVersion;
        private final String mHash;
        private final Handler mHandler;

        Callback(String descriptor, int version, String hash, Handler handler) {
            mDescriptor = descriptor;
            mVersion = version;
            mHash = hash;
            mHandler = handler;
            attachInterface(null, descriptor);
            markVintfStability();
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code < FIRST_CALL_TRANSACTION || code > LAST_CALL_TRANSACTION) {
                return super.onTransact(code, data, reply, flags);
            }
            data.enforceInterface(mDescriptor);
            if (code == TX_GET_INTERFACE_VERSION) {
                reply.writeNoException();
                reply.writeInt(mVersion);
                return true;
            }
            if (code == TX_GET_INTERFACE_HASH) {
                reply.writeNoException();
                reply.writeString(mHash);
                return true;
            }
            try {
                mHandler.onTransact(code, data);
            } catch (RuntimeException e) {
                Log.w(TAG, mDescriptor + ": callback " + code + ": " + e);
            }
            if (reply != null && (flags & FLAG_ONEWAY) == 0) {
                reply.writeNoException();
            }
            return true;
        }
    }
}

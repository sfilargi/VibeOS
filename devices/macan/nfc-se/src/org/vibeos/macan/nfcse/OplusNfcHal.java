// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nfcse;

import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemProperties;
import android.util.Log;

import org.vibeos.macan.nfcse.core.NfcChipTable;

/**
 * Client for stock {@code odm/bin/hw/vendor.oplus.hardware.nfc_aidl-service}
 * ({@code vendor.oplus.hardware.nfc.IOplusNfc/default}, AIDL V3).
 * Queries chip version (tx 1) and persists {@code persist.sys.nfc.chip_name}.
 * Returns {@code -1} ({@code "unknown"}) on HAL failure without substituting a
 * hardcoded chip model.
 */
final class OplusNfcHal {
    static final String DESCRIPTOR = "vendor.oplus.hardware.nfc.IOplusNfc";
    static final int VERSION = 3;
    static final String HASH = "fa68fb84c45376427b58e6a6e8bfd98c5b6dee5a";

    private static final int TX_GET_CHIP_VERSION = 1;
    private static final String PROP_CHIP_NAME = "persist.sys.nfc.chip_name";

    private final HalBinder mHal = new HalBinder(DESCRIPTOR, VERSION, HASH, false);
    private volatile byte mCachedChip = -1;

    /**
     * Waits for the declared {@code IOplusNfc/default} HAL on a background thread and queries
     * the controller chip version. Returns {@code -1} ({@code "unknown"}) on failure.
     */
    byte probeChipVersionBlocking() {
        return queryAndCacheChipVersion(true);
    }

    /**
     * Returns the cached chip version byte, or performs a non-blocking HAL query if not yet
     * probed. Returns {@code -1} ({@code "unknown"}) if the HAL is unavailable.
     */
    byte getChipVersion() {
        byte cached = mCachedChip;
        if (cached != -1) {
            return cached;
        }
        return queryAndCacheChipVersion(false);
    }

    private byte queryAndCacheChipVersion(boolean waitForDeclared) {
        synchronized (this) {
            if (mCachedChip != -1) {
                return mCachedChip;
            }
            byte version = queryChipVersionLocked(waitForDeclared);
            if (version != -1) {
                mCachedChip = version;
                String name = NfcChipTable.chipVersionByteToName(version);
                try {
                    if (!name.equals(SystemProperties.get(PROP_CHIP_NAME, ""))) {
                        SystemProperties.set(PROP_CHIP_NAME, name);
                    }
                } catch (RuntimeException e) {
                    Log.e(HalBinder.TAG, "Cannot set " + PROP_CHIP_NAME + "=" + name, e);
                }
                return version;
            }
            Log.e(HalBinder.TAG,
                    "IOplusNfc/default chip version query failed (waitForDeclared="
                            + waitForDeclared + "); reporting unknown");
            return -1;
        }
    }

    String getChipVersionName() {
        return NfcChipTable.chipVersionByteToName(getChipVersion());
    }

    boolean isHalReachable() {
        return mHal.get() != null;
    }

    private byte queryChipVersionLocked(boolean waitForDeclared) {
        IBinder b = waitForDeclared ? mHal.waitForService() : mHal.get();
        if (b == null) {
            return -1;
        }
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            if (!b.transact(TX_GET_CHIP_VERSION, data, reply, 0)) {
                Log.e(HalBinder.TAG, "IOplusNfc.getChipVersion unimplemented");
                return -1;
            }
            reply.readException();
            byte version = reply.readByte();
            Log.i(HalBinder.TAG, "IOplusNfc.getChipVersion -> " + version
                    + " (" + NfcChipTable.chipVersionByteToName(version) + ")");
            return version;
        } catch (RemoteException | RuntimeException e) {
            Log.e(HalBinder.TAG, "IOplusNfc.getChipVersion failed", e);
            return -1;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }
}

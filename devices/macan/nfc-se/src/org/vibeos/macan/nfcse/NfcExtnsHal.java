// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nfcse;

import android.os.IBinder;

/**
 * Non-blocking probe for stock {@code vendor.oplus.hardware.nfcExtns.INfcExtns/default}
 * (AIDL V1, hash {@code 7315cc2a1bd9a2d5ad60fc9763adc46e0734a15d}).
 *
 * On stock macan, {@code odm/etc/init/vendor.oplus.hardware.nfcExtns-service.rc} marks
 * {@code nfcExtnsService} as {@code disabled} because it only serves factory/engineering
 * PNSCR RF calibration tests (tx 1=Current, 2=Freq, 3=Ese_3, 4=Spc). We never start it
 * automatically; this helper only checks availability for diagnostics.
 */
final class NfcExtnsHal {
    static final String DESCRIPTOR = "vendor.oplus.hardware.nfcExtns.INfcExtns";
    static final int VERSION = 1;
    static final String HASH = "7315cc2a1bd9a2d5ad60fc9763adc46e0734a15d";

    static final int TX_PNSCR_CURRENT = 1;
    static final int TX_PNSCR_FREQ = 2;
    static final int TX_PNSCR_ESE3 = 3;
    static final int TX_PNSCR_SPC = 4;

    private final HalBinder mHal = new HalBinder(DESCRIPTOR, VERSION, HASH, false);

    boolean isRunning() {
        IBinder b = mHal.get();
        return b != null && b.isBinderAlive();
    }
}

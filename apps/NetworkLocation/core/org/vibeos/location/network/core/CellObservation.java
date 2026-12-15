// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network.core;

/** Single cellular tower observation (GSM, WCDMA, LTE, or 5G NR). */
public final class CellObservation {
    public static final String RADIO_GSM = "gsm";
    public static final String RADIO_WCDMA = "wcdma";
    public static final String RADIO_LTE = "lte";
    public static final String RADIO_NR = "nr";

    public final String radioType;
    public final int mcc;
    public final int mnc;
    public final int locationAreaCode;
    public final long cellId;
    public final Integer signalStrengthDbm;
    public final boolean registered;

    public CellObservation(
            String radioType,
            int mcc,
            int mnc,
            int locationAreaCode,
            long cellId,
            Integer signalStrengthDbm,
            boolean registered) {
        this.radioType = radioType;
        this.mcc = mcc;
        this.mnc = mnc;
        this.locationAreaCode = locationAreaCode;
        this.cellId = cellId;
        this.signalStrengthDbm = signalStrengthDbm;
        this.registered = registered;
    }

    /** Canonical identifier for deduplication and cell-only cache matching. */
    public String key() {
        return radioType + ":" + mcc + ":" + mnc + ":" + locationAreaCode + ":" + cellId;
    }
}

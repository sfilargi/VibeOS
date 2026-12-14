/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.carrierconfig.stock;

/**
 * What stock's carrier-config app knows about a SIM: the fields of stock's
 * {@code CarrierIdentifier} (AOSP's, plus the ICCID) and the AOSP carrier id of its MCC-MNC
 * ({@code TelephonyManager.getCarrierIdFromMccMnc}, -1 when unknown).
 */
public final class SimIdentity {
    public final String mcc;
    public final String mnc;
    public final String spn;
    public final String imsi;
    public final String gid1;
    public final String gid2;
    public final String iccid;
    public final int carrierId;
    public final int specificCarrierId;
    public final int mccmncCarrierId;

    public SimIdentity(String mcc, String mnc, String spn, String imsi, String gid1, String gid2,
            String iccid, int carrierId, int specificCarrierId, int mccmncCarrierId) {
        this.mcc = mcc;
        this.mnc = mnc;
        this.spn = spn;
        this.imsi = imsi;
        this.gid1 = gid1;
        this.gid2 = gid2;
        this.iccid = iccid;
        this.carrierId = carrierId;
        this.specificCarrierId = specificCarrierId;
        this.mccmncCarrierId = mccmncCarrierId;
    }

    /** As stock writes it: {@code getMcc() + getMnc()}. */
    public String mccmnc() {
        return mcc + mnc;
    }
}

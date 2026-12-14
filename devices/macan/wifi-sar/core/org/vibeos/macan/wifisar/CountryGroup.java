// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.macan.wifisar;

/**
 * Stock OxygenOS SAR v2 country groups and their 3-bit encoding
 * ({@code COUNTRY2}, {@code COUNTRY1}, {@code COUNTRY0}).
 *
 * <p>Matches {@code com.oplus.server.wifi.sar.v2.CountryState} exactly.
 */
public enum CountryGroup {
    INDIA("INDIA", false, false, false), // 000
    INDE("INDE",   false, false, true),  // 001
    EU("EU",       false, true,  false), // 010
    CE("CE",       false, true,  true),  // 011
    FCC("FCC",     true,  false, false), // 100
    CN("CN",       true,  false, true);  // 101

    private final String mRegionName;
    private final boolean mBit2;
    private final boolean mBit1;
    private final boolean mBit0;

    CountryGroup(String regionName, boolean bit2, boolean bit1, boolean bit0) {
        mRegionName = regionName;
        mBit2 = bit2;
        mBit1 = bit1;
        mBit0 = bit0;
    }

    public String regionName() {
        return mRegionName;
    }

    public boolean bit2() {
        return mBit2;
    }

    public boolean bit1() {
        return mBit1;
    }

    public boolean bit0() {
        return mBit0;
    }

    public String bitsString() {
        return "" + (mBit2 ? '1' : '0') + (mBit1 ? '1' : '0') + (mBit0 ? '1' : '0');
    }
}

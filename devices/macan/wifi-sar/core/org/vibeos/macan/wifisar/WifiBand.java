// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.macan.wifisar;

/**
 * Stock OxygenOS {@code WifiState.WifiBand} enum and frequency classification.
 *
 * <p>Ordinals 0..8 match {@code com.oplus.server.wifi.sar.v2.WifiState$WifiBand}
 * exactly so the {@code :5g_band} and {@code :6g_band} suffixes in
 * {@code sys.oplus.wlan.sar_idx} and the {@code wifi.5g.band} broadcast extra
 * stay byte-compatible with stock.
 */
public enum WifiBand {
    WIFI_5G_DISABLE(0),
    WIFI_5G_BAND1(1),
    WIFI_5G_BAND2(2),
    WIFI_5G_BAND3(3),
    WIFI_5G_BAND4(4),
    WIFI_6G_BAND1(5),
    WIFI_6G_BAND2(6),
    WIFI_6G_BAND3(7),
    WIFI_6G_BAND4(8);

    public static final int FREQ_2G_MIN = 2412;
    public static final int FREQ_2G_MAX = 2484;

    public static final int FREQ_5G_BAND1_MIN = 5180;
    public static final int FREQ_5G_BAND1_MAX = 5240;
    public static final int FREQ_5G_BAND2_MIN = 5260;
    public static final int FREQ_5G_BAND2_MAX = 5320;
    public static final int FREQ_5G_BAND3_MIN = 5500;
    public static final int FREQ_5G_BAND3_MAX = 5700;
    public static final int FREQ_5G_BAND4_MIN = 5745;
    public static final int FREQ_5G_BAND4_MAX = 5825;

    public static final int FREQ_6G_BAND1_MIN = 5955;
    public static final int FREQ_6G_BAND1_MAX = 6415;
    public static final int FREQ_6G_BAND2_MIN = 6435;
    public static final int FREQ_6G_BAND2_MAX = 6515;
    public static final int FREQ_6G_BAND3_MIN = 6535;
    public static final int FREQ_6G_BAND3_MAX = 6855;
    public static final int FREQ_6G_BAND4_MIN = 6875;
    public static final int FREQ_6G_BAND4_MAX = 7115;

    private final int mCode;

    WifiBand(int code) {
        mCode = code;
    }

    public int code() {
        return mCode;
    }

    public static boolean is2g(int freqMHz) {
        return freqMHz >= FREQ_2G_MIN && freqMHz <= FREQ_2G_MAX;
    }

    public static boolean is5g(int freqMHz) {
        return freqMHz >= FREQ_5G_BAND1_MIN && freqMHz <= FREQ_5G_BAND4_MAX;
    }

    public static boolean is6g(int freqMHz) {
        return freqMHz >= FREQ_6G_BAND1_MIN && freqMHz <= FREQ_6G_BAND4_MAX;
    }

    public static WifiBand classify5g(int freqMHz) {
        if (freqMHz >= FREQ_5G_BAND1_MIN && freqMHz <= FREQ_5G_BAND1_MAX) {
            return WIFI_5G_BAND1;
        }
        if (freqMHz >= FREQ_5G_BAND2_MIN && freqMHz <= FREQ_5G_BAND2_MAX) {
            return WIFI_5G_BAND2;
        }
        if (freqMHz >= FREQ_5G_BAND3_MIN && freqMHz <= FREQ_5G_BAND3_MAX) {
            return WIFI_5G_BAND3;
        }
        if (freqMHz >= FREQ_5G_BAND4_MIN && freqMHz <= FREQ_5G_BAND4_MAX) {
            return WIFI_5G_BAND4;
        }
        return WIFI_5G_DISABLE;
    }

    public static WifiBand classify6g(int freqMHz) {
        if (freqMHz >= FREQ_6G_BAND1_MIN && freqMHz <= FREQ_6G_BAND1_MAX) {
            return WIFI_6G_BAND1;
        }
        if (freqMHz >= FREQ_6G_BAND2_MIN && freqMHz <= FREQ_6G_BAND2_MAX) {
            return WIFI_6G_BAND2;
        }
        if (freqMHz >= FREQ_6G_BAND3_MIN && freqMHz <= FREQ_6G_BAND3_MAX) {
            return WIFI_6G_BAND3;
        }
        if (freqMHz >= FREQ_6G_BAND4_MIN && freqMHz <= FREQ_6G_BAND4_MAX) {
            return WIFI_6G_BAND4;
        }
        return WIFI_5G_DISABLE;
    }
}

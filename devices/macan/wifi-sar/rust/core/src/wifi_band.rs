// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Stock OxygenOS `WifiState.WifiBand` enum and frequency classification.

/// Minimum 2.4 GHz channel frequency in MHz (inclusive).
pub const FREQ_2G_MIN: i32 = 2412;
/// Maximum 2.4 GHz channel frequency in MHz (inclusive).
pub const FREQ_2G_MAX: i32 = 2484;

/// Minimum 5 GHz Band 1 frequency in MHz (inclusive).
pub const FREQ_5G_BAND1_MIN: i32 = 5180;
/// Maximum 5 GHz Band 1 frequency in MHz (inclusive).
pub const FREQ_5G_BAND1_MAX: i32 = 5240;
/// Minimum 5 GHz Band 2 frequency in MHz (inclusive).
pub const FREQ_5G_BAND2_MIN: i32 = 5260;
/// Maximum 5 GHz Band 2 frequency in MHz (inclusive).
pub const FREQ_5G_BAND2_MAX: i32 = 5320;
/// Minimum 5 GHz Band 3 frequency in MHz (inclusive).
pub const FREQ_5G_BAND3_MIN: i32 = 5500;
/// Maximum 5 GHz Band 3 frequency in MHz (inclusive).
pub const FREQ_5G_BAND3_MAX: i32 = 5700;
/// Minimum 5 GHz Band 4 frequency in MHz (inclusive).
pub const FREQ_5G_BAND4_MIN: i32 = 5745;
/// Maximum 5 GHz Band 4 frequency in MHz (inclusive).
pub const FREQ_5G_BAND4_MAX: i32 = 5825;

/// Minimum 6 GHz Band 1 frequency in MHz (inclusive).
pub const FREQ_6G_BAND1_MIN: i32 = 5955;
/// Maximum 6 GHz Band 1 frequency in MHz (inclusive).
pub const FREQ_6G_BAND1_MAX: i32 = 6415;
/// Minimum 6 GHz Band 2 frequency in MHz (inclusive).
pub const FREQ_6G_BAND2_MIN: i32 = 6435;
/// Maximum 6 GHz Band 2 frequency in MHz (inclusive).
pub const FREQ_6G_BAND2_MAX: i32 = 6515;
/// Minimum 6 GHz Band 3 frequency in MHz (inclusive).
pub const FREQ_6G_BAND3_MIN: i32 = 6535;
/// Maximum 6 GHz Band 3 frequency in MHz (inclusive).
pub const FREQ_6G_BAND3_MAX: i32 = 6855;
/// Minimum 6 GHz Band 4 frequency in MHz (inclusive).
pub const FREQ_6G_BAND4_MIN: i32 = 6875;
/// Maximum 6 GHz Band 4 frequency in MHz (inclusive).
pub const FREQ_6G_BAND4_MAX: i32 = 7115;

/// Stock OxygenOS `WifiState.WifiBand` enum and frequency classification.
///
/// Ordinals `0..=8` match `com.oplus.server.wifi.sar.v2.WifiState$WifiBand`
/// exactly so the `:5g_band` and `:6g_band` suffixes in
/// `sys.oplus.wlan.sar_idx` and the `wifi.5g.band` broadcast extra stay
/// byte-compatible with stock.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub enum WifiBand {
    /// 5 GHz / 6 GHz inactive (`0`).
    Wifi5gDisable,
    /// 5 GHz Band 1: 5180–5240 MHz (`1`).
    Wifi5gBand1,
    /// 5 GHz Band 2: 5260–5320 MHz (`2`).
    Wifi5gBand2,
    /// 5 GHz Band 3: 5500–5700 MHz (`3`).
    Wifi5gBand3,
    /// 5 GHz Band 4: 5745–5825 MHz (`4`).
    Wifi5gBand4,
    /// 6 GHz Band 1: 5955–6415 MHz (`5`).
    Wifi6gBand1,
    /// 6 GHz Band 2: 6435–6515 MHz (`6`).
    Wifi6gBand2,
    /// 6 GHz Band 3: 6535–6855 MHz (`7`).
    Wifi6gBand3,
    /// 6 GHz Band 4: 6875–7115 MHz (`8`).
    Wifi6gBand4,
}

impl WifiBand {
    /// All band variants in stock Java enum declaration order.
    pub const ALL: [Self; 9] = [
        Self::Wifi5gDisable,
        Self::Wifi5gBand1,
        Self::Wifi5gBand2,
        Self::Wifi5gBand3,
        Self::Wifi5gBand4,
        Self::Wifi6gBand1,
        Self::Wifi6gBand2,
        Self::Wifi6gBand3,
        Self::Wifi6gBand4,
    ];

    /// Returns the stock integer band code (`0..=8`).
    pub const fn code(self) -> i32 {
        match self {
            Self::Wifi5gDisable => 0,
            Self::Wifi5gBand1 => 1,
            Self::Wifi5gBand2 => 2,
            Self::Wifi5gBand3 => 3,
            Self::Wifi5gBand4 => 4,
            Self::Wifi6gBand1 => 5,
            Self::Wifi6gBand2 => 6,
            Self::Wifi6gBand3 => 7,
            Self::Wifi6gBand4 => 8,
        }
    }

    /// Returns `true` if `freq_mhz` is in the 2.4 GHz range (`2412..=2484`).
    pub const fn is_2g(freq_mhz: i32) -> bool {
        freq_mhz >= FREQ_2G_MIN && freq_mhz <= FREQ_2G_MAX
    }

    /// Returns `true` if `freq_mhz` is in the outer 5 GHz span (`5180..=5825`).
    pub const fn is_5g(freq_mhz: i32) -> bool {
        freq_mhz >= FREQ_5G_BAND1_MIN && freq_mhz <= FREQ_5G_BAND4_MAX
    }

    /// Returns `true` if `freq_mhz` is in the outer 6 GHz span (`5955..=7115`).
    pub const fn is_6g(freq_mhz: i32) -> bool {
        freq_mhz >= FREQ_6G_BAND1_MIN && freq_mhz <= FREQ_6G_BAND4_MAX
    }

    /// Classifies a 5 GHz channel frequency into its stock band, or
    /// [`Self::Wifi5gDisable`] if outside the four sub-bands.
    pub const fn classify_5g(freq_mhz: i32) -> Self {
        if freq_mhz >= FREQ_5G_BAND1_MIN && freq_mhz <= FREQ_5G_BAND1_MAX {
            return Self::Wifi5gBand1;
        }
        if freq_mhz >= FREQ_5G_BAND2_MIN && freq_mhz <= FREQ_5G_BAND2_MAX {
            return Self::Wifi5gBand2;
        }
        if freq_mhz >= FREQ_5G_BAND3_MIN && freq_mhz <= FREQ_5G_BAND3_MAX {
            return Self::Wifi5gBand3;
        }
        if freq_mhz >= FREQ_5G_BAND4_MIN && freq_mhz <= FREQ_5G_BAND4_MAX {
            return Self::Wifi5gBand4;
        }
        Self::Wifi5gDisable
    }

    /// Classifies a 6 GHz channel frequency into its stock band, or
    /// [`Self::Wifi5gDisable`] if outside the four sub-bands.
    pub const fn classify_6g(freq_mhz: i32) -> Self {
        if freq_mhz >= FREQ_6G_BAND1_MIN && freq_mhz <= FREQ_6G_BAND1_MAX {
            return Self::Wifi6gBand1;
        }
        if freq_mhz >= FREQ_6G_BAND2_MIN && freq_mhz <= FREQ_6G_BAND2_MAX {
            return Self::Wifi6gBand2;
        }
        if freq_mhz >= FREQ_6G_BAND3_MIN && freq_mhz <= FREQ_6G_BAND3_MAX {
            return Self::Wifi6gBand3;
        }
        if freq_mhz >= FREQ_6G_BAND4_MIN && freq_mhz <= FREQ_6G_BAND4_MAX {
            return Self::Wifi6gBand4;
        }
        Self::Wifi5gDisable
    }
}

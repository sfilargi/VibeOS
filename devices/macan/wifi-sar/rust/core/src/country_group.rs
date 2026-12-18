// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Stock OxygenOS SAR v2 country groups and their 3-bit encoding.

/// Stock OxygenOS SAR v2 country groups and their 3-bit encoding
/// (`COUNTRY2`, `COUNTRY1`, `COUNTRY0`).
///
/// Matches `com.oplus.server.wifi.sar.v2.CountryState` and the original
/// `CountryGroup.java` exactly.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub enum CountryGroup {
    /// India (`000`).
    India,
    /// India-DE (`001`).
    Inde,
    /// European Union + AU/NZ (`010`).
    Eu,
    /// CE / APAC / MEA / JP / BR (`011`).
    Ce,
    /// FCC / Americas (`100`).
    Fcc,
    /// China (`101`).
    Cn,
}

impl CountryGroup {
    /// All country groups in stock Java enum declaration order.
    pub const ALL: [Self; 6] = [
        Self::India,
        Self::Inde,
        Self::Eu,
        Self::Ce,
        Self::Fcc,
        Self::Cn,
    ];

    /// Returns the stock region name string (e.g. `"INDIA"`, `"EU"`).
    pub const fn region_name(self) -> &'static str {
        match self {
            Self::India => "INDIA",
            Self::Inde => "INDE",
            Self::Eu => "EU",
            Self::Ce => "CE",
            Self::Fcc => "FCC",
            Self::Cn => "CN",
        }
    }

    /// Returns the Java enum constant name (identical to [`Self::region_name`]).
    pub const fn name(self) -> &'static str {
        self.region_name()
    }

    /// Returns `COUNTRY2` (MSB of the 3-bit country code).
    pub const fn bit2(self) -> bool {
        matches!(self, Self::Fcc | Self::Cn)
    }

    /// Returns `COUNTRY1` (middle bit of the 3-bit country code).
    pub const fn bit1(self) -> bool {
        matches!(self, Self::Eu | Self::Ce)
    }

    /// Returns `COUNTRY0` (LSB of the 3-bit country code).
    pub const fn bit0(self) -> bool {
        matches!(self, Self::Inde | Self::Ce | Self::Cn)
    }

    /// Returns the 3-character binary string (`bit2`, `bit1`, `bit0`).
    pub const fn bits_string(self) -> &'static str {
        match self {
            Self::India => "000",
            Self::Inde => "001",
            Self::Eu => "010",
            Self::Ce => "011",
            Self::Fcc => "100",
            Self::Cn => "101",
        }
    }
}

// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Pure-Rust Wi-Fi SAR v2 core for OnePlus 15R (CPH2771 / macan).
//!
//! Ported 1:1 from `CountryGroup.java`, `WifiBand.java`, `WifiSarConfig.java`,
//! `DcSarTracker.java`, and `WifiSarEngine.java` with exact regulatory parity
//! and no Android runtime dependencies so host tests verify this crate directly.

#![forbid(unsafe_code)]

mod config;
mod country_group;
mod dc_tracker;
mod engine;
mod wifi_band;

pub use config::{ConfigParseError, WifiSarConfig};
pub use country_group::CountryGroup;
pub use dc_tracker::{DcSarTracker, RadioCounter};
pub use engine::{
    CALL_STATE_IDLE, CALL_STATE_OFFHOOK, CALL_STATE_RINGING, DATA_ACTIVITY_DORMANT,
    DATA_ACTIVITY_IN, DATA_ACTIVITY_INOUT, DATA_ACTIVITY_NONE, DATA_ACTIVITY_OUT,
    NR_STATE_CONNECTED, NR_STATE_NONE, NR_STATE_NOT_RESTRICTED, NR_STATE_RESTRICTED, WifiSarEngine,
};
pub use wifi_band::{
    FREQ_2G_MAX, FREQ_2G_MIN, FREQ_5G_BAND1_MAX, FREQ_5G_BAND1_MIN, FREQ_5G_BAND2_MAX,
    FREQ_5G_BAND2_MIN, FREQ_5G_BAND3_MAX, FREQ_5G_BAND3_MIN, FREQ_5G_BAND4_MAX, FREQ_5G_BAND4_MIN,
    FREQ_6G_BAND1_MAX, FREQ_6G_BAND1_MIN, FREQ_6G_BAND2_MAX, FREQ_6G_BAND2_MIN, FREQ_6G_BAND3_MAX,
    FREQ_6G_BAND3_MIN, FREQ_6G_BAND4_MAX, FREQ_6G_BAND4_MIN, WifiBand,
};

#[cfg(test)]
mod tests {
    use std::collections::HashSet;

    use super::*;

    // =========================================================================
    // 1:1 ports of WifiSarEngineTest.java (7 test methods)
    // =========================================================================

    // 1:1 port of WifiSarEngineTest.wifiBandClassificationMatchesStockRanges
    #[test]
    fn wifi_band_classification_matches_stock_ranges() {
        assert!(!WifiBand::is_2g(2411));
        assert!(WifiBand::is_2g(2412));
        assert!(WifiBand::is_2g(2437));
        assert!(WifiBand::is_2g(2484));
        assert!(!WifiBand::is_2g(2485));

        assert_eq!(WifiBand::Wifi5gDisable, WifiBand::classify_5g(5179));
        assert_eq!(WifiBand::Wifi5gBand1, WifiBand::classify_5g(5180));
        assert_eq!(WifiBand::Wifi5gBand1, WifiBand::classify_5g(5240));
        assert_eq!(WifiBand::Wifi5gDisable, WifiBand::classify_5g(5250));
        assert_eq!(WifiBand::Wifi5gBand2, WifiBand::classify_5g(5260));
        assert_eq!(WifiBand::Wifi5gBand2, WifiBand::classify_5g(5320));
        assert_eq!(WifiBand::Wifi5gBand3, WifiBand::classify_5g(5500));
        assert_eq!(WifiBand::Wifi5gBand3, WifiBand::classify_5g(5700));
        assert_eq!(WifiBand::Wifi5gBand4, WifiBand::classify_5g(5745));
        assert_eq!(WifiBand::Wifi5gBand4, WifiBand::classify_5g(5825));
        assert_eq!(WifiBand::Wifi5gDisable, WifiBand::classify_5g(5826));

        assert_eq!(WifiBand::Wifi5gDisable, WifiBand::classify_6g(5954));
        assert_eq!(WifiBand::Wifi6gBand1, WifiBand::classify_6g(5955));
        assert_eq!(WifiBand::Wifi6gBand1, WifiBand::classify_6g(6415));
        assert_eq!(WifiBand::Wifi6gBand2, WifiBand::classify_6g(6435));
        assert_eq!(WifiBand::Wifi6gBand2, WifiBand::classify_6g(6515));
        assert_eq!(WifiBand::Wifi6gBand3, WifiBand::classify_6g(6535));
        assert_eq!(WifiBand::Wifi6gBand3, WifiBand::classify_6g(6855));
        assert_eq!(WifiBand::Wifi6gBand4, WifiBand::classify_6g(6875));
        assert_eq!(WifiBand::Wifi6gBand4, WifiBand::classify_6g(7115));
        assert_eq!(WifiBand::Wifi5gDisable, WifiBand::classify_6g(7116));

        assert_eq!(0, WifiBand::Wifi5gDisable.code());
        assert_eq!(1, WifiBand::Wifi5gBand1.code());
        assert_eq!(4, WifiBand::Wifi5gBand4.code());
        assert_eq!(5, WifiBand::Wifi6gBand1.code());
        assert_eq!(8, WifiBand::Wifi6gBand4.code());
    }

    // 1:1 port of WifiSarEngineTest.countryMappingMatchesStockXml
    #[test]
    fn country_mapping_matches_stock_xml() {
        let cfg = WifiSarConfig::macan_default();
        assert_eq!(45, cfg.eu_countries().len());
        assert_eq!(41, cfg.ce_countries().len());
        assert_eq!(19, cfg.fcc_countries().len());
        assert_eq!(0, cfg.inde_countries().len());
        assert!(cfg.is_dc_sar_enabled());
        assert_eq!(&[20, 40, 60], cfg.dc_duty_thresholds());
        assert_eq!(10, cfg.dc_duty_threshold_offset());

        assert_eq!(Some(CountryGroup::India), cfg.map_country(Some("IN")));
        assert_eq!(Some(CountryGroup::India), cfg.map_country(Some("in")));
        assert_eq!(Some(CountryGroup::Eu), cfg.map_country(Some("DE")));
        assert_eq!(Some(CountryGroup::Eu), cfg.map_country(Some("GB")));
        assert_eq!(Some(CountryGroup::Eu), cfg.map_country(Some("AU")));
        assert_eq!(Some(CountryGroup::Eu), cfg.map_country(Some("NZ")));
        assert_eq!(Some(CountryGroup::Ce), cfg.map_country(Some("JP")));
        assert_eq!(Some(CountryGroup::Ce), cfg.map_country(Some("BR")));
        assert_eq!(Some(CountryGroup::Ce), cfg.map_country(Some("NP")));
        assert_eq!(Some(CountryGroup::Fcc), cfg.map_country(Some("US")));
        assert_eq!(Some(CountryGroup::Fcc), cfg.map_country(Some("CA")));
        assert_eq!(Some(CountryGroup::Fcc), cfg.map_country(Some("VE")));
        assert_eq!(Some(CountryGroup::Cn), cfg.map_country(Some("CN")));
        assert_eq!(None, cfg.map_country(Some("ZZ")));
        assert_eq!(None, cfg.map_country(Some("")));
        assert_eq!(None, cfg.map_country(None));
    }

    // 1:1 port of WifiSarEngineTest.xmlParserMatchesMacanDefaultSchema
    #[test]
    fn xml_parser_matches_macan_default_schema() {
        let xml = concat!(
            "<configs>",
            "<SarVersion>2.0</SarVersion>",
            "<regions>",
            "  <version>V2.18</version>",
            "  <region list=\"Region CE\">JP,BR</region>",
            "  <region list=\"Region EU\">DE,AU</region>",
            "  <region list=\"Region FCC\">US,CA</region>",
            "</regions>",
            "<modules>",
            "  <module hardware=\"Oplus_DC_SAR_Enable\">enable</module>",
            "  <module hardware=\"Oplus_DC_SAR_Region\">CE,EU,FCC,INDIA</module>",
            "  <module hardware=\"Oplus_DC_SAR_Duty_Thresholds\">20,40,60</module>",
            "  <module hardware=\"Oplus_DC_SAR_Duty_Threshold_Offset\">10</module>",
            "</modules>",
            "</configs>",
        );
        let parsed = WifiSarConfig::parse_xml(xml.as_bytes()).expect("valid xml");
        assert_eq!(Some(CountryGroup::Eu), parsed.map_country(Some("DE")));
        assert_eq!(Some(CountryGroup::Eu), parsed.map_country(Some("AU")));
        assert_eq!(Some(CountryGroup::Ce), parsed.map_country(Some("BR")));
        assert_eq!(Some(CountryGroup::Fcc), parsed.map_country(Some("US")));
        assert!(parsed.is_dc_sar_region(Some("EU")));
        assert!(parsed.is_dc_sar_region(Some("INDIA")));
        assert!(!parsed.is_dc_sar_region(Some("CN")));
        assert_eq!(&[20, 40, 60], parsed.dc_duty_thresholds());
        assert_eq!(10, parsed.dc_duty_threshold_offset());
    }

    // 1:1 port of WifiSarEngineTest.dcSarHysteresisMatchesStockOplusWifiTxStats
    #[test]
    fn dc_sar_hysteresis_matches_stock_oplus_wifi_tx_stats() {
        let mut dc = DcSarTracker::new(WifiSarConfig::macan_default());
        assert_eq!(3, dc.raw_duty_state());

        // Ascending below T[0]+offset (30): stays 3
        assert!(!dc.update_from_duty(29));
        assert_eq!(3, dc.raw_duty_state());

        // Cross 30 -> state 2
        assert!(dc.update_from_duty(30));
        assert_eq!(2, dc.raw_duty_state());

        // Drop to 25 (inside hysteresis band 21..29): stays 2
        assert!(!dc.update_from_duty(25));
        assert_eq!(2, dc.raw_duty_state());

        // Drop to 20 (<= T[0]): recovers to state 3
        assert!(dc.update_from_duty(20));
        assert_eq!(3, dc.raw_duty_state());

        // Jump straight to 75 (>= T[2]+10=70): state 0
        assert!(dc.update_from_duty(75));
        assert_eq!(0, dc.raw_duty_state());

        // Drop to 65 (inside 61..69 hysteresis band): stays 0
        assert!(!dc.update_from_duty(65));
        assert_eq!(0, dc.raw_duty_state());

        // Drop to 60 (<= T[2]): state 1
        assert!(dc.update_from_duty(60));
        assert_eq!(1, dc.raw_duty_state());

        // Drop to 40 (<= T[1]): state 2
        assert!(dc.update_from_duty(40));
        assert_eq!(2, dc.raw_duty_state());

        // Rise to 50 (>= T[1]+10): state 1
        assert!(dc.update_from_duty(50));
        assert_eq!(1, dc.raw_duty_state());

        // Rise to 69 (< T[2]+10=70): stays 1
        assert!(!dc.update_from_duty(69));
        assert_eq!(1, dc.raw_duty_state());

        // Rise to 70 (>= T[2]+10): state 0
        assert!(dc.update_from_duty(70));
        assert_eq!(0, dc.raw_duty_state());
    }

    // 1:1 port of WifiSarEngineTest.dcSarRadioDeltaComputationAndGating
    #[test]
    fn dc_sar_radio_delta_computation_and_gating() {
        let mut dc = DcSarTracker::new(WifiSarConfig::macan_default());

        // First sample establishes baseline only
        assert!(!dc.on_radio_stats_sample(&[
            RadioCounter::new(0, 1000, 100),
            RadioCounter::new(1, 1000, 100),
        ]));
        assert_eq!(3, dc.raw_duty_state());

        // Radio 0: 10% duty; Radio 1: 75% duty -> max is 75% -> state 0
        assert!(dc.on_radio_stats_sample(&[
            RadioCounter::new(0, 2000, 200),
            RadioCounter::new(1, 2000, 850),
        ]));
        assert_eq!(0, dc.raw_duty_state());

        // Gating checks
        assert_eq!(0, dc.effective_duty_state(true, true, false, Some("EU")));
        assert!(dc.update_from_duty(10)); // back to state 3
        assert_eq!(3, dc.effective_duty_state(true, true, false, Some("EU")));
        assert_eq!(0, dc.effective_duty_state(false, true, false, Some("EU")));
        assert_eq!(0, dc.effective_duty_state(true, false, false, Some("EU")));
        assert_eq!(0, dc.effective_duty_state(true, true, true, Some("EU"))); // P2P active -> 0
        assert_eq!(0, dc.effective_duty_state(true, true, false, Some("CN"))); // not DC region -> 0
        assert_eq!(0, dc.effective_duty_state(true, true, false, Some("")));

        // Stats unavailable -> safe fallback 00
        dc.set_stats_available(false);
        assert_eq!(0, dc.effective_duty_state(true, true, false, Some("EU")));

        // Test config overrides everything
        dc.set_test_config(true, 2);
        assert_eq!(2, dc.effective_duty_state(false, false, true, Some("CN")));
    }

    // 1:1 port of WifiSarEngineTest.individualBitPositionsMatchStockWifisarCfg
    #[test]
    fn individual_bit_positions_match_stock_wifisar_cfg() {
        let mut engine = WifiSarEngine::new(WifiSarConfig::macan_default());

        // Inactive Wi-Fi -> "0:0:0"
        assert_eq!("0", engine.compute_index_bits());
        assert_eq!("0:0:0", engine.compute_property_value());

        // Base active case: EU (010), 2.4G STA, no head/modem/BT, DC stats unavailable (00)
        engine.dc_tracker_mut().set_stats_available(false);
        engine.set_country_code(Some("DE"));
        engine.set_wifi_enabled(true);
        engine.set_sta_state(true, 2412);
        // Bits: 1 | DC=00 | BT=0 | 6G=0 5G=0 2G=1 | 5GM=0 4GM=0 | HEAD=0 | CC=010
        assert_eq!("1000001000010", engine.compute_index_bits());
        assert_eq!("1000001000010:1:0", engine.compute_property_value());

        // Bit 3: ISHEADSAR via AudioManager earpiece
        engine.set_audio_manager_head_sar(true);
        assert_eq!("1000001001010", engine.compute_index_bits());
        engine.set_audio_manager_head_sar(false);

        // Bit 3: ISHEADSAR via Settings.Global audio_device_route
        engine.set_settings_head_sar(true);
        assert_eq!("1000001001010", engine.compute_index_bits());
        engine.set_settings_head_sar(false);

        // Bit 4: ISMODEM4G via data activity, suppressed from clearing during call
        engine.set_data_activity(DATA_ACTIVITY_INOUT);
        assert_eq!("1000001010010", engine.compute_index_bits());
        engine.set_call_state(CALL_STATE_OFFHOOK);
        engine.set_data_activity(DATA_ACTIVITY_NONE); // ignored while in call
        assert_eq!("1000001010010", engine.compute_index_bits());
        engine.set_call_state(CALL_STATE_IDLE);
        assert_eq!("1000001010010", engine.compute_index_bits()); // mDataOn stayed true
        engine.set_data_activity(DATA_ACTIVITY_NONE);
        assert_eq!("1000001000010", engine.compute_index_bits());

        // Bit 5: ISMODEM5G via NR_STATE_CONNECTED
        engine.set_nr_state(NR_STATE_CONNECTED);
        assert_eq!("1000001100010", engine.compute_index_bits());
        engine.set_nr_state(NR_STATE_RESTRICTED);
        assert_eq!("1000001000010", engine.compute_index_bits());

        // Bit 7: ISWIFI5G (Band 3: 5500 MHz) + SoftAP 2G -> DBS enabled
        engine.set_sta_state(true, 5500);
        engine.set_soft_ap_frequencies(Some(&[2437]));
        assert!(engine.is_dbs_enabled());
        assert_eq!("1000011000010", engine.compute_index_bits());
        assert_eq!("1000011000010:1:3", engine.compute_property_value());

        // Bit 8: ISWIFI6G (Band 2: 6435 MHz) -> 4-field QCOM format
        engine.set_sta_state(true, 6435);
        engine.set_soft_ap_frequencies(Some(&[]));
        assert!(!engine.is_dbs_enabled());
        assert_eq!("1000100000010", engine.compute_index_bits());
        assert_eq!("1000100000010:0:0:6", engine.compute_property_value());

        // Bit 9: ISBTTXING adapter fallback and broadcast override
        engine.set_bluetooth_adapter_on(true);
        assert_eq!("1001100000010", engine.compute_index_bits());
        engine.set_bluetooth_tx_broadcast(false);
        assert_eq!("1000100000010", engine.compute_index_bits());
        engine.set_bluetooth_tx_broadcast(true);
        assert_eq!("1001100000010", engine.compute_index_bits());
        engine.set_bluetooth_adapter_on(false);
        assert_eq!("1000100000010", engine.compute_index_bits());

        // Bits 10..11: DCSAR (state 3 = 11, state 1 = 01, state 2 = 10)
        assert!(!engine.dc_tracker().is_stats_available());
        assert!(engine.describe_state().contains("statsOk=false"));
        engine.dc_tracker_mut().set_stats_available(true);
        assert!(engine.dc_tracker().is_stats_available());
        assert!(engine.describe_state().contains("statsOk=true"));
        assert_eq!("1110100000010", engine.compute_index_bits());
        engine.dc_tracker_mut().update_from_duty(55); // state 1 -> 01
        assert_eq!("1010100000010", engine.compute_index_bits());
        engine.dc_tracker_mut().update_from_duty(35); // state 2 -> 10
        assert_eq!("1100100000010", engine.compute_index_bits());

        // Unlisted country keeps previous country bits (010) but clears DC region -> DC=00
        engine.set_country_code(Some("ZZ"));
        assert_eq!("1000100000010", engine.compute_index_bits());

        // FCC country (US -> 100) + DC active again (state 2 -> 10)
        engine.set_country_code(Some("US"));
        assert_eq!("1100100000100", engine.compute_index_bits());

        // Kill switch oplus_wifi_disable_sar == 1 -> index "0"
        engine.set_test_mode_sar_disabled(true);
        assert_eq!("0", engine.compute_index_bits());
    }

    // 1:1 port of WifiSarEngineTest.exhaustiveActiveBitStringsCoverAll960StockWifisarCombinations
    #[test]
    fn exhaustive_active_bit_strings_cover_all_960_stock_wifisar_combinations() {
        let countries = ["IN", "DE", "JP"]; // 000, 010, 011
        let wifi_band_cases = [
            [2412, 0],    // 2G only (001)
            [5180, 0],    // 5G only (010)
            [2412, 5180], // 2G + 5G (011)
            [5955, 0],    // 6G only (100)
            [2412, 5955], // 2G + 6G (101)
        ];

        let mut generated = HashSet::new();
        for cc in countries {
            for dc in 0..4 {
                for bt in 0..2 {
                    for bands in wifi_band_cases {
                        for m5 in 0..2 {
                            for m4 in 0..2 {
                                for head in 0..2 {
                                    let mut e = WifiSarEngine::new(WifiSarConfig::macan_default());
                                    e.set_country_code(Some(cc));
                                    e.set_wifi_enabled(true);
                                    e.set_sta_state(true, bands[0]);
                                    if bands[1] != 0 {
                                        e.set_soft_ap_frequencies(Some(&[bands[1]]));
                                    } else {
                                        e.set_soft_ap_frequencies(Some(&[]));
                                    }
                                    e.dc_tracker_mut().set_test_config(true, dc);
                                    e.set_bluetooth_adapter_on(bt == 1);
                                    e.set_nr_state(if m5 == 1 {
                                        NR_STATE_CONNECTED
                                    } else {
                                        NR_STATE_NONE
                                    });
                                    e.set_call_state(if m4 == 1 {
                                        CALL_STATE_OFFHOOK
                                    } else {
                                        CALL_STATE_IDLE
                                    });
                                    e.set_audio_manager_head_sar(head == 1);

                                    let bits = e.compute_index_bits();
                                    assert_eq!(13, bits.len());
                                    assert!(bits.starts_with('1'));
                                    generated.insert(bits);
                                }
                            }
                        }
                    }
                }
            }
        }
        assert_eq!(960, generated.len());
    }

    // =========================================================================
    // Pinned-output parity tests (expected values captured by running the
    // original Java core classes on the host via PinJavaOutputs before deletion)
    // =========================================================================

    #[test]
    fn country_group_pinned_java_outputs() {
        let expected = [
            (CountryGroup::India, "INDIA", "000", false, false, false),
            (CountryGroup::Inde, "INDE", "001", false, false, true),
            (CountryGroup::Eu, "EU", "010", false, true, false),
            (CountryGroup::Ce, "CE", "011", false, true, true),
            (CountryGroup::Fcc, "FCC", "100", true, false, false),
            (CountryGroup::Cn, "CN", "101", true, false, true),
        ];
        assert_eq!(CountryGroup::ALL.len(), expected.len());
        for (idx, (group, name, bits, b2, b1, b0)) in expected.into_iter().enumerate() {
            assert_eq!(CountryGroup::ALL[idx], group);
            assert_eq!(name, group.name());
            assert_eq!(name, group.region_name());
            assert_eq!(bits, group.bits_string());
            assert_eq!(b2, group.bit2());
            assert_eq!(b1, group.bit1());
            assert_eq!(b0, group.bit0());
        }
    }

    #[test]
    fn wifi_band_pinned_java_outputs() {
        let expected_codes = [
            (WifiBand::Wifi5gDisable, 0),
            (WifiBand::Wifi5gBand1, 1),
            (WifiBand::Wifi5gBand2, 2),
            (WifiBand::Wifi5gBand3, 3),
            (WifiBand::Wifi5gBand4, 4),
            (WifiBand::Wifi6gBand1, 5),
            (WifiBand::Wifi6gBand2, 6),
            (WifiBand::Wifi6gBand3, 7),
            (WifiBand::Wifi6gBand4, 8),
        ];
        for (idx, (band, code)) in expected_codes.into_iter().enumerate() {
            assert_eq!(WifiBand::ALL[idx], band);
            assert_eq!(code, band.code());
        }

        // Exact boundary sweep pinned from Java WifiBand.{is2g,is5g,is6g,classify5g,classify6g},
        // including intra-band gaps where is5g/is6g return true while classify5g/classify6g return 0.
        let cases: &[(i32, bool, bool, bool, WifiBand, WifiBand)] = &[
            (
                -1,
                false,
                false,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                0,
                false,
                false,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                2411,
                false,
                false,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                2412,
                true,
                false,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                2437,
                true,
                false,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                2484,
                true,
                false,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                2485,
                false,
                false,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                5179,
                false,
                false,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                5180,
                false,
                true,
                false,
                WifiBand::Wifi5gBand1,
                WifiBand::Wifi5gDisable,
            ),
            (
                5240,
                false,
                true,
                false,
                WifiBand::Wifi5gBand1,
                WifiBand::Wifi5gDisable,
            ),
            (
                5241,
                false,
                true,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                5250,
                false,
                true,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                5259,
                false,
                true,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                5260,
                false,
                true,
                false,
                WifiBand::Wifi5gBand2,
                WifiBand::Wifi5gDisable,
            ),
            (
                5320,
                false,
                true,
                false,
                WifiBand::Wifi5gBand2,
                WifiBand::Wifi5gDisable,
            ),
            (
                5321,
                false,
                true,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                5499,
                false,
                true,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                5500,
                false,
                true,
                false,
                WifiBand::Wifi5gBand3,
                WifiBand::Wifi5gDisable,
            ),
            (
                5700,
                false,
                true,
                false,
                WifiBand::Wifi5gBand3,
                WifiBand::Wifi5gDisable,
            ),
            (
                5701,
                false,
                true,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                5744,
                false,
                true,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                5745,
                false,
                true,
                false,
                WifiBand::Wifi5gBand4,
                WifiBand::Wifi5gDisable,
            ),
            (
                5825,
                false,
                true,
                false,
                WifiBand::Wifi5gBand4,
                WifiBand::Wifi5gDisable,
            ),
            (
                5826,
                false,
                false,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                5954,
                false,
                false,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                5955,
                false,
                false,
                true,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi6gBand1,
            ),
            (
                6415,
                false,
                false,
                true,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi6gBand1,
            ),
            (
                6416,
                false,
                false,
                true,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                6434,
                false,
                false,
                true,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                6435,
                false,
                false,
                true,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi6gBand2,
            ),
            (
                6515,
                false,
                false,
                true,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi6gBand2,
            ),
            (
                6516,
                false,
                false,
                true,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                6534,
                false,
                false,
                true,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                6535,
                false,
                false,
                true,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi6gBand3,
            ),
            (
                6855,
                false,
                false,
                true,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi6gBand3,
            ),
            (
                6856,
                false,
                false,
                true,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                6874,
                false,
                false,
                true,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                6875,
                false,
                false,
                true,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi6gBand4,
            ),
            (
                7115,
                false,
                false,
                true,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi6gBand4,
            ),
            (
                7116,
                false,
                false,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
            (
                i32::MAX,
                false,
                false,
                false,
                WifiBand::Wifi5gDisable,
                WifiBand::Wifi5gDisable,
            ),
        ];
        for &(freq, is2g, is5g, is6g, c5g, c6g) in cases {
            assert_eq!(is2g, WifiBand::is_2g(freq), "is_2g({freq})");
            assert_eq!(is5g, WifiBand::is_5g(freq), "is_5g({freq})");
            assert_eq!(is6g, WifiBand::is_6g(freq), "is_6g({freq})");
            assert_eq!(c5g, WifiBand::classify_5g(freq), "classify_5g({freq})");
            assert_eq!(c6g, WifiBand::classify_6g(freq), "classify_6g({freq})");
        }
    }

    #[test]
    fn wifi_sar_config_pinned_java_outputs() {
        let def = WifiSarConfig::macan_default();

        // Full stock XML from /my_product/etc/wifisarconfig.xml must parse to exact equality with macan_default().
        let stock_xml = concat!(
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n",
            "<configs>\n",
            "\t<SarVersion>2.0</SarVersion>\n",
            "\t<regions>\n",
            "\t\t<version>V2.18</version>\n",
            "\t\t<region list=\"Region CE\">TW,ID,VN,TH,SG,LK,PK,BD,MM,NP,LA,HK,KH,PH,MY,AE,OM,BH,QA,KW,SA,EG,DZ,TZ,GH,KE,MA,ZA,NG,TN,ZM,YE,AF,PS,LB,SY,IQ,JO,IL,JP,BR</region>\n",
            "\t\t<region list=\"Region EU\">TR,RU,KZ,UZ,UA,LI,BG,EE,HR,CY,LV,LT,MT,GR,CZ,SK,PL,RO,HU,MD,CH,RS,BA,KV,MK,ME,GB,NO,IS,DE,IE,IT,ES,PT,NL,DK,SE,FI,LU,BE,AT,SI,FR,AU,NZ</region>\n",
            "\t\t<region list=\"Region FCC\">CA,US,DM,DO,CR,CO,HN,SV,GT,VE,EC,BO,PA,PY,UY,AR,PE,MX,CL</region>\n",
            "\t</regions>\n",
            "\t<modules>\n",
            "\t\t<module hardware=\"Oplus_DC_SAR_Enable\">enable</module>\n",
            "\t\t<module hardware=\"Oplus_DC_SAR_Region\">CE,EU,FCC,INDIA</module>\n",
            "\t\t<module hardware=\"Oplus_DC_SAR_Duty_Thresholds\">20,40,60</module>\n",
            "\t\t<module hardware=\"Oplus_DC_SAR_Duty_Threshold_Offset\">10</module>\n",
            "\t</modules>\n",
            "</configs>\n",
        );
        let parsed_stock = WifiSarConfig::parse_xml(stock_xml.as_bytes()).expect("stock xml");
        assert_eq!(def, parsed_stock);

        // Trim / case / NBSP behavior pinned from Java String.trim() + toUpperCase(Locale.ROOT).
        assert_eq!(None, def.map_country(None));
        assert_eq!(None, def.map_country(Some("")));
        assert_eq!(None, def.map_country(Some("   ")));
        assert_eq!(Some(CountryGroup::India), def.map_country(Some("\t\nin\r")));
        assert_eq!(Some(CountryGroup::Fcc), def.map_country(Some(" US ")));
        // U+00A0 is not stripped by Java String.trim() (only <= 0x20).
        assert_eq!(None, def.map_country(Some("\u{00A0}US")));

        // Priority order pinned from Java: IN > INDE > EU > CE > FCC > CN.
        let set = |items: &[&str]| items.iter().map(|&s| s.to_owned()).collect::<HashSet<_>>();
        let custom = WifiSarConfig::new(
            set(&["IN", "XX", "CN"]),
            set(&["XX", "YY"]),
            set(&["YY", "ZZ"]),
            set(&["IN", "AA", "XX"]),
            true,
            set(&["EU"]),
            vec![10, 50],
            5,
        );
        assert_eq!(Some(CountryGroup::India), custom.map_country(Some("IN")));
        assert_eq!(Some(CountryGroup::Inde), custom.map_country(Some("AA")));
        assert_eq!(Some(CountryGroup::Inde), custom.map_country(Some("XX")));
        assert_eq!(Some(CountryGroup::Ce), custom.map_country(Some("YY")));
        assert_eq!(Some(CountryGroup::Fcc), custom.map_country(Some("ZZ")));
        assert_eq!(Some(CountryGroup::Eu), custom.map_country(Some("CN")));

        // isDcSarRegion edge cases (no trimming, case-insensitive, dcSarEnabled gate).
        assert!(!def.is_dc_sar_region(None));
        assert!(!def.is_dc_sar_region(Some("")));
        assert!(def.is_dc_sar_region(Some("EU")));
        assert!(def.is_dc_sar_region(Some("eu")));
        assert!(!def.is_dc_sar_region(Some(" EU ")));
        assert!(def.is_dc_sar_region(Some("INDIA")));
        assert!(def.is_dc_sar_region(Some("india")));
        assert!(!def.is_dc_sar_region(Some("CN")));
        assert!(!def.is_dc_sar_region(Some("INDE")));

        let disabled_dc = WifiSarConfig::new(
            HashSet::new(),
            HashSet::new(),
            HashSet::new(),
            HashSet::new(),
            false,
            set(&["EU"]),
            vec![20, 40, 60],
            10,
        );
        assert!(!disabled_dc.is_dc_sar_region(Some("EU")));

        // parseXml defaults on minimal XML and custom INDE/thresholds/offset.
        let min_cfg = WifiSarConfig::parse_xml(b"<configs></configs>" as &[u8]).expect("minimal");
        assert!(!min_cfg.is_dc_sar_enabled());
        assert_eq!(&[20, 40, 60], min_cfg.dc_duty_thresholds());
        assert_eq!(10, min_cfg.dc_duty_threshold_offset());
        assert!(min_cfg.dc_sar_regions().is_empty());

        let inde_xml = concat!(
            "<configs><regions><region list=\"Region INDE\">aa, bb ,</region></regions>",
            "<modules><module hardware=\"Oplus_DC_SAR_Enable\">ENABLE</module>",
            "<module hardware=\"Oplus_DC_SAR_Duty_Thresholds\"> 15 , 35 </module>",
            "<module hardware=\"Oplus_DC_SAR_Duty_Threshold_Offset\"> 7 </module></modules></configs>",
        );
        let inde_cfg = WifiSarConfig::parse_xml(inde_xml.as_bytes()).expect("inde xml");
        assert_eq!(Some(CountryGroup::Inde), inde_cfg.map_country(Some("AA")));
        assert_eq!(Some(CountryGroup::Inde), inde_cfg.map_country(Some("BB")));
        assert!(inde_cfg.is_dc_sar_enabled());
        assert_eq!(&[15, 35], inde_cfg.dc_duty_thresholds());
        assert_eq!(7, inde_cfg.dc_duty_threshold_offset());

        // Malformed XML and bad integer return Err (matching Java throwing Exception).
        assert!(WifiSarConfig::parse_xml(b"<configs><unclosed>" as &[u8]).is_err());
        let bad_int = "<configs><modules><module hardware=\"Oplus_DC_SAR_Duty_Threshold_Offset\">abc</module></modules></configs>";
        assert!(WifiSarConfig::parse_xml(bad_int.as_bytes()).is_err());
    }

    #[test]
    fn dc_sar_tracker_pinned_java_outputs() {
        let def = WifiSarConfig::macan_default();
        let mut dc = DcSarTracker::new(def.clone());

        // Exact duty sequence pinned from Java PinJavaOutputs.
        let seq: &[(i64, bool, i32, i64)] = &[
            (0, false, 3, 0),
            (29, false, 3, 29),
            (30, true, 2, 30),
            (30, false, 2, 30),
            (35, false, 2, 35),
            (49, false, 2, 49),
            (50, true, 1, 50),
            (41, false, 1, 41),
            (40, true, 2, 40),
            (21, false, 2, 21),
            (20, true, 3, 20),
            (70, true, 0, 70),
            (61, false, 0, 61),
            (60, true, 1, 60),
            (19, true, 3, 19),
            (100, true, 0, 100),
            (0, true, 3, 0),
            (-5, false, 3, -5),
            (50, true, 1, 50),
        ];
        for &(duty, changed, state, last) in seq {
            assert_eq!(changed, dc.update_from_duty(duty), "duty={duty}");
            assert_eq!(state, dc.raw_duty_state(), "state after duty={duty}");
            assert_eq!(last, dc.last_tx_duty(), "last after duty={duty}");
        }

        // Empty thresholds edge case.
        let empty_cfg = WifiSarConfig::new(
            HashSet::new(),
            HashSet::new(),
            HashSet::new(),
            HashSet::new(),
            true,
            ["EU".to_owned()].into_iter().collect(),
            Vec::new(),
            10,
        );
        let mut empty_dc = DcSarTracker::new(empty_cfg);
        assert_eq!(0, empty_dc.raw_duty_state());
        assert!(!empty_dc.update_from_duty(50));
        assert_eq!(0, empty_dc.raw_duty_state());
        assert_eq!(50, empty_dc.last_tx_duty());

        // Radio counter delta edge cases (empty, baseline, zero/neg deltas, integer truncation, duplicate radioId).
        let mut dc_radio = DcSarTracker::new(def);
        assert!(!dc_radio.on_radio_stats_sample(&[]));
        assert!(!dc_radio.on_radio_stats_sample(&[
            RadioCounter::new(0, 1000, 100),
            RadioCounter::new(1, 500, 50),
        ]));
        assert_eq!(3, dc_radio.raw_duty_state());
        assert_eq!(0, dc_radio.last_tx_duty());

        // onDelta == 0 and negative txDelta ignored, while prev counters update.
        assert!(!dc_radio.on_radio_stats_sample(&[
            RadioCounter::new(0, 1000, 200),
            RadioCounter::new(1, 600, 40),
        ]));
        assert_eq!(3, dc_radio.raw_duty_state());
        assert_eq!(0, dc_radio.last_tx_duty());

        // Integer truncation: (299 * 100) / 1000 == 29 (stays state 3).
        assert!(!dc_radio.on_radio_stats_sample(&[RadioCounter::new(0, 2000, 499)]));
        assert_eq!(3, dc_radio.raw_duty_state());
        assert_eq!(29, dc_radio.last_tx_duty());

        // Duplicate radioId in same sample updates prev inline: 10% then 75% -> max 75% -> state 0.
        assert!(dc_radio.on_radio_stats_sample(&[
            RadioCounter::new(0, 3000, 599),
            RadioCounter::new(0, 4000, 1349),
        ]));
        assert_eq!(0, dc_radio.raw_duty_state());
        assert_eq!(75, dc_radio.last_tx_duty());

        // Test config clamping to 0..=3.
        for (input, expected) in [
            (-10, 0),
            (-1, 0),
            (0, 0),
            (1, 1),
            (2, 2),
            (3, 3),
            (4, 3),
            (99, 3),
        ] {
            dc_radio.set_test_config(true, input);
            assert_eq!(
                expected,
                dc_radio.effective_duty_state(false, false, true, Some("CN")),
                "testConfig({input})"
            );
        }
    }

    #[test]
    fn wifi_sar_engine_describe_state_and_priority_pinned_java_outputs() {
        let def = WifiSarConfig::macan_default();
        let mut eng = WifiSarEngine::new(def.clone());
        assert_eq!(
            "prop=0:0:0 cc= group=INDIA(000) region= head=false(settings=false,audio=false) \
             modem4g=false(cell=false,data=false) modem5g=false \
             wifi(en=false,sta=false@0,sap=[],p2p=false@0) \
             bt=false(bcast=false:false,on=false) \
             dc=0(raw=3,duty=0%,statsOk=true) disabled=false",
            eng.describe_state()
        );

        eng.set_country_code(Some(" de "));
        eng.set_wifi_enabled(true);
        eng.set_sta_state(true, 5500);
        eng.set_soft_ap_frequencies(Some(&[2437, 6435]));
        eng.set_p2p_state(true, 5180);
        eng.set_settings_head_sar(true);
        eng.set_call_state(CALL_STATE_RINGING);
        eng.set_nr_state(NR_STATE_NOT_RESTRICTED);
        eng.set_bluetooth_adapter_on(true);
        eng.set_bluetooth_tx_broadcast(false);
        assert_eq!(
            "prop=1000111111010:1:3:6 cc=de group=EU(010) region=EU \
             head=true(settings=true,audio=false) modem4g=true(cell=true,data=false) modem5g=true \
             wifi(en=true,sta=true@5500,sap=[2437, 6435],p2p=true@5180) \
             bt=false(bcast=true:false,on=true) \
             dc=0(raw=3,duty=0%,statsOk=true) disabled=false",
            eng.describe_state()
        );

        eng.set_test_mode_sar_disabled(true);
        assert_eq!(
            "prop=0:1:3:6 cc=de group=EU(010) region=EU \
             head=true(settings=true,audio=false) modem4g=true(cell=true,data=false) modem5g=true \
             wifi(en=true,sta=true@5500,sap=[2437, 6435],p2p=true@5180) \
             bt=false(bcast=true:false,on=true) \
             dc=0(raw=3,duty=0%,statsOk=true) disabled=true",
            eng.describe_state()
        );

        eng.set_test_mode_sar_disabled(false);
        eng.set_sta_state(false, 0);
        eng.set_soft_ap_frequencies(None);
        eng.set_p2p_state(false, 0);
        eng.set_wifi_enabled(false);
        assert_eq!(
            "prop=0:0:0 cc=de group=EU(010) region=EU \
             head=true(settings=true,audio=false) modem4g=true(cell=true,data=false) modem5g=true \
             wifi(en=false,sta=false@0,sap=[],p2p=false@0) \
             bt=false(bcast=true:false,on=true) \
             dc=0(raw=3,duty=0%,statsOk=true) disabled=false",
            eng.describe_state()
        );

        // Band priority: STA > SoftAP[0] > SoftAP[1] > P2P.
        let mut prio = WifiSarEngine::new(def);
        prio.set_wifi_enabled(true);
        prio.set_p2p_state(true, 5180);
        assert_eq!(WifiBand::Wifi5gBand1, prio.active_5g_band());
        assert_eq!("1000010000000:0:1", prio.compute_property_value());

        prio.set_soft_ap_frequencies(Some(&[5260, 5500]));
        assert_eq!(WifiBand::Wifi5gBand2, prio.active_5g_band());
        assert_eq!("1000010000000:0:2", prio.compute_property_value());

        prio.set_sta_state(true, 5745);
        assert_eq!(WifiBand::Wifi5gBand4, prio.active_5g_band());
        assert_eq!("1000010000000:0:4", prio.compute_property_value());
    }
}

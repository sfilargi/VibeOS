// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Pure-Rust state machine implementing stock OxygenOS Wi-Fi SAR v2
//! (`OplusWifiSarManagerV2` + `EventManager` + `SarCommand`) for OnePlus 15R
//! (CPH2771 / macan).

use std::fmt::Write as _;

use crate::config::trim_java;
use crate::{CountryGroup, DcSarTracker, WifiBand, WifiSarConfig};

/// `TelephonyManager.CALL_STATE_IDLE`.
pub const CALL_STATE_IDLE: i32 = 0;
/// `TelephonyManager.CALL_STATE_RINGING`.
pub const CALL_STATE_RINGING: i32 = 1;
/// `TelephonyManager.CALL_STATE_OFFHOOK`.
pub const CALL_STATE_OFFHOOK: i32 = 2;

/// `TelephonyManager.DATA_ACTIVITY_NONE`.
pub const DATA_ACTIVITY_NONE: i32 = 0;
/// `TelephonyManager.DATA_ACTIVITY_IN`.
pub const DATA_ACTIVITY_IN: i32 = 1;
/// `TelephonyManager.DATA_ACTIVITY_OUT`.
pub const DATA_ACTIVITY_OUT: i32 = 2;
/// `TelephonyManager.DATA_ACTIVITY_INOUT`.
pub const DATA_ACTIVITY_INOUT: i32 = 3;
/// `TelephonyManager.DATA_ACTIVITY_DORMANT`.
pub const DATA_ACTIVITY_DORMANT: i32 = 4;

/// `NetworkRegistrationInfo.NR_STATE_NONE`.
pub const NR_STATE_NONE: i32 = 0;
/// `NetworkRegistrationInfo.NR_STATE_RESTRICTED`.
pub const NR_STATE_RESTRICTED: i32 = 1;
/// `NetworkRegistrationInfo.NR_STATE_NOT_RESTRICTED`.
pub const NR_STATE_NOT_RESTRICTED: i32 = 2;
/// `NetworkRegistrationInfo.NR_STATE_CONNECTED`.
pub const NR_STATE_CONNECTED: i32 = 3;

/// Pure-Rust state machine implementing stock OxygenOS Wi-Fi SAR v2
/// (`OplusWifiSarManagerV2` + `EventManager` + `SarCommand`) for OnePlus 15R
/// (CPH2771 / macan).
///
/// Bit order in the 13-character `sys.oplus.wlan.sar_idx` prefix
/// (leftmost = index 0 = MSB bit 12, rightmost = index 12 = LSB bit 0):
///
/// ```text
///   [0]  bit 12: always '1' when active
///   [1]  bit 11: DCSAR1
///   [2]  bit 10: DCSAR0
///   [3]  bit  9: ISBTTXING
///   [4]  bit  8: ISWIFI6G
///   [5]  bit  7: ISWIFI5G
///   [6]  bit  6: ISWIFI2G
///   [7]  bit  5: ISMODEM5G
///   [8]  bit  4: ISMODEM4G
///   [9]  bit  3: ISHEADSAR
///   [10] bit  2: COUNTRY2
///   [11] bit  1: COUNTRY1
///   [12] bit  0: COUNTRY0
/// ```
#[derive(Clone, Debug)]
pub struct WifiSarEngine {
    config: WifiSarConfig,
    dc_tracker: DcSarTracker,

    // CountryState
    country_group: CountryGroup,
    current_region: String,
    last_country_code: String,

    // HeadState
    settings_head_sar: bool,
    audio_manager_head_sar: bool,

    // ModemState
    cell_on: bool,
    data_on: bool,
    modem_5g_on: bool,

    // WifiState
    wifi_enabled: bool,
    sta_connected: bool,
    sta_freq_mhz: i32,
    soft_ap_freqs_mhz: Vec<i32>,
    p2p_connected: bool,
    p2p_freq_mhz: i32,

    // BluetoothState
    has_bt_tx_broadcast: bool,
    bt_tx_broadcast_value: bool,
    bt_adapter_on: bool,

    // Global kill switch: Settings.Global "oplus_wifi_disable_sar" == 1
    test_mode_sar_disabled: bool,
}

impl WifiSarEngine {
    /// Creates a new Wi-Fi SAR v2 state machine using the given configuration.
    pub fn new(config: WifiSarConfig) -> Self {
        let dc_tracker = DcSarTracker::new(config.clone());
        Self {
            config,
            dc_tracker,
            country_group: CountryGroup::India, // default bits 000
            current_region: String::new(),
            last_country_code: String::new(),
            settings_head_sar: false,
            audio_manager_head_sar: false,
            cell_on: false,
            data_on: false,
            modem_5g_on: false,
            wifi_enabled: false,
            sta_connected: false,
            sta_freq_mhz: 0,
            soft_ap_freqs_mhz: Vec::new(),
            p2p_connected: false,
            p2p_freq_mhz: 0,
            has_bt_tx_broadcast: false,
            bt_tx_broadcast_value: false,
            bt_adapter_on: false,
            test_mode_sar_disabled: false,
        }
    }

    /// Returns a shared reference to the embedded [`DcSarTracker`].
    pub fn dc_tracker(&self) -> &DcSarTracker {
        &self.dc_tracker
    }

    /// Returns a mutable reference to the embedded [`DcSarTracker`].
    pub fn dc_tracker_mut(&mut self) -> &mut DcSarTracker {
        &mut self.dc_tracker
    }

    /// Updates country bits per stock `CountryState`.
    pub fn set_country_code(&mut self, country_code: Option<&str>) -> bool {
        let normalized = country_code.map(trim_java).unwrap_or("");
        let mapped = self.config.map_country(Some(normalized));
        let prev_group = self.country_group;
        let prev_region = self.current_region.clone();
        self.last_country_code = normalized.to_owned();
        if let Some(group) = mapped {
            self.country_group = group;
            self.current_region = group.region_name().to_owned();
        } else {
            // Stock leaves the 3 country bits untouched when unlisted and clears mCurRegion.
            self.current_region.clear();
        }
        prev_group != self.country_group || prev_region != self.current_region
    }

    /// Updates stock `Settings.Global "audio_device_route" == 1`.
    pub fn set_settings_head_sar(&mut self, active: bool) -> bool {
        let prev = self.is_head_sar();
        self.settings_head_sar = active;
        prev != self.is_head_sar()
    }

    /// Updates AOSP `AudioManager` earpiece communication routing state.
    pub fn set_audio_manager_head_sar(&mut self, active: bool) -> bool {
        let prev = self.is_head_sar();
        self.audio_manager_head_sar = active;
        prev != self.is_head_sar()
    }

    /// Returns `true` if head SAR (`ISHEADSAR`) is active.
    pub fn is_head_sar(&self) -> bool {
        self.settings_head_sar || self.audio_manager_head_sar
    }

    /// Updates voice call state per stock `ModemState`.
    pub fn set_call_state(&mut self, call_state: i32) -> bool {
        let prev = self.is_modem_4g();
        self.cell_on = call_state == CALL_STATE_RINGING || call_state == CALL_STATE_OFFHOOK;
        prev != self.is_modem_4g()
    }

    /// Updates cellular data activity per stock `ModemState`.
    ///
    /// Stock only updates `mDataOn` when `!mCellOn`.
    pub fn set_data_activity(&mut self, direction: i32) -> bool {
        if self.cell_on {
            return false;
        }
        let prev = self.is_modem_4g();
        if direction == DATA_ACTIVITY_IN
            || direction == DATA_ACTIVITY_OUT
            || direction == DATA_ACTIVITY_INOUT
        {
            self.data_on = true;
        } else if direction == DATA_ACTIVITY_NONE || direction == DATA_ACTIVITY_DORMANT {
            self.data_on = false;
        }
        prev != self.is_modem_4g()
    }

    /// Updates 5G NR state per stock `ModemState`.
    pub fn set_nr_state(&mut self, nr_state: i32) -> bool {
        let prev = self.modem_5g_on;
        self.modem_5g_on = nr_state == NR_STATE_CONNECTED || nr_state == NR_STATE_NOT_RESTRICTED;
        prev != self.modem_5g_on
    }

    /// Returns `true` if `ISMODEM4G` is active.
    pub fn is_modem_4g(&self) -> bool {
        self.cell_on || self.data_on
    }

    /// Returns `true` if `ISMODEM5G` is active.
    pub fn is_modem_5g(&self) -> bool {
        self.modem_5g_on
    }

    /// Updates Wi-Fi enabled state; disabling clears STA state and DC radio history.
    pub fn set_wifi_enabled(&mut self, enabled: bool) -> bool {
        let prev = self.wifi_enabled;
        self.wifi_enabled = enabled;
        if !enabled {
            self.sta_connected = false;
            self.sta_freq_mhz = 0;
            self.dc_tracker.reset_radio_history();
        }
        prev != self.wifi_enabled
    }

    /// Updates STA connection state and frequency; disconnecting resets DC radio history.
    pub fn set_sta_state(&mut self, connected: bool, freq_mhz: i32) -> bool {
        let prev_conn = self.sta_connected;
        let prev_freq = self.sta_freq_mhz;
        self.sta_connected = connected;
        self.sta_freq_mhz = if connected { freq_mhz } else { 0 };
        if !connected {
            self.dc_tracker.reset_radio_history();
        }
        prev_conn != self.sta_connected || prev_freq != self.sta_freq_mhz
    }

    /// Updates SoftAP operating frequencies (single or bridged dual-band).
    pub fn set_soft_ap_frequencies(&mut self, freqs_mhz: Option<&[i32]>) -> bool {
        let next = freqs_mhz.unwrap_or(&[]);
        if self.soft_ap_freqs_mhz.as_slice() == next {
            return false;
        }
        self.soft_ap_freqs_mhz = next.to_vec();
        true
    }

    /// Updates Wi-Fi P2P group connection state and frequency.
    pub fn set_p2p_state(&mut self, connected: bool, freq_mhz: i32) -> bool {
        let prev_conn = self.p2p_connected;
        let prev_freq = self.p2p_freq_mhz;
        self.p2p_connected = connected;
        self.p2p_freq_mhz = if connected { freq_mhz } else { 0 };
        prev_conn != self.p2p_connected || prev_freq != self.p2p_freq_mhz
    }

    /// Updates from stock broadcast `oplus.bluetooth.sar.TX_STATUS`.
    pub fn set_bluetooth_tx_broadcast(&mut self, transmitting: bool) -> bool {
        let prev = self.is_bluetooth_txing();
        self.has_bt_tx_broadcast = true;
        self.bt_tx_broadcast_value = transmitting;
        prev != self.is_bluetooth_txing()
    }

    /// Updates from AOSP `BluetoothAdapter` ON/OFF state (fallback when no BT SAR broadcast).
    pub fn set_bluetooth_adapter_on(&mut self, on: bool) -> bool {
        let prev = self.is_bluetooth_txing();
        self.bt_adapter_on = on;
        if !on {
            // If Bluetooth is turned off, clear any stale TX broadcast.
            self.has_bt_tx_broadcast = false;
            self.bt_tx_broadcast_value = false;
        }
        prev != self.is_bluetooth_txing()
    }

    /// Returns `true` if `ISBTTXING` is active.
    pub fn is_bluetooth_txing(&self) -> bool {
        if self.has_bt_tx_broadcast {
            self.bt_tx_broadcast_value
        } else {
            self.bt_adapter_on
        }
    }

    /// Updates the global SAR kill switch (`Settings.Global "oplus_wifi_disable_sar" == 1`).
    pub fn set_test_mode_sar_disabled(&mut self, disabled: bool) -> bool {
        let prev = self.test_mode_sar_disabled;
        self.test_mode_sar_disabled = disabled;
        prev != self.test_mode_sar_disabled
    }

    /// Returns `true` if any active Wi-Fi interface (STA, SoftAP, P2P) is on 2.4 GHz.
    pub fn is_wifi_2g(&self) -> bool {
        if WifiBand::is_2g(self.sta_freq_mhz) || WifiBand::is_2g(self.p2p_freq_mhz) {
            return true;
        }
        self.soft_ap_freqs_mhz.iter().any(|&f| WifiBand::is_2g(f))
    }

    /// Returns the active 5 GHz band in STA -> SoftAP -> P2P priority order.
    pub fn active_5g_band(&self) -> WifiBand {
        let b = WifiBand::classify_5g(self.sta_freq_mhz);
        if b != WifiBand::Wifi5gDisable {
            return b;
        }
        for &f in &self.soft_ap_freqs_mhz {
            let b = WifiBand::classify_5g(f);
            if b != WifiBand::Wifi5gDisable {
                return b;
            }
        }
        WifiBand::classify_5g(self.p2p_freq_mhz)
    }

    /// Returns the active 6 GHz band in STA -> SoftAP -> P2P priority order.
    pub fn active_6g_band(&self) -> WifiBand {
        let b = WifiBand::classify_6g(self.sta_freq_mhz);
        if b != WifiBand::Wifi5gDisable {
            return b;
        }
        for &f in &self.soft_ap_freqs_mhz {
            let b = WifiBand::classify_6g(f);
            if b != WifiBand::Wifi5gDisable {
                return b;
            }
        }
        WifiBand::classify_6g(self.p2p_freq_mhz)
    }

    /// Returns `true` if any active Wi-Fi interface is on 5 GHz.
    pub fn is_wifi_5g(&self) -> bool {
        self.active_5g_band() != WifiBand::Wifi5gDisable
    }

    /// Returns `true` if any active Wi-Fi interface is on 6 GHz.
    pub fn is_wifi_6g(&self) -> bool {
        self.active_6g_band() != WifiBand::Wifi5gDisable
    }

    /// Returns `true` if any Wi-Fi band (2.4, 5, or 6 GHz) is active.
    pub fn is_wifi_sar_active(&self) -> bool {
        self.is_wifi_2g() || self.is_wifi_5g() || self.is_wifi_6g()
    }

    /// Returns `true` if dual-band simultaneous (`2G && (5G || 6G)`) is active.
    pub fn is_dbs_enabled(&self) -> bool {
        self.is_wifi_2g() && (self.is_wifi_5g() || self.is_wifi_6g())
    }

    /// Returns the effective 2-bit DC SAR state (`0..=3`).
    pub fn effective_dc_state(&self) -> i32 {
        self.dc_tracker.effective_duty_state(
            self.wifi_enabled,
            self.sta_connected,
            self.p2p_connected,
            Some(&self.current_region),
        )
    }

    /// Returns the active [`CountryGroup`].
    pub fn country_group(&self) -> CountryGroup {
        self.country_group
    }

    /// Returns the active region name (empty when the last country was unlisted).
    pub fn current_region(&self) -> &str {
        &self.current_region
    }

    /// Computes the 13-bit SAR index string (or `"0"` when disabled/inactive),
    /// matching `OplusWifiSarManagerV2.getSarIndexString`.
    pub fn compute_index_bits(&self) -> String {
        if self.test_mode_sar_disabled || !self.is_wifi_sar_active() {
            return String::from("0");
        }
        let dc = self.effective_dc_state();
        let bit = |b: bool| if b { '1' } else { '0' };
        let mut out = String::with_capacity(13);
        out.push('1'); // bit 12: active prefix
        out.push(bit((dc & 2) != 0)); // bit 11: DCSAR1
        out.push(bit((dc & 1) != 0)); // bit 10: DCSAR0
        out.push(bit(self.is_bluetooth_txing())); // bit  9: ISBTTXING
        out.push(bit(self.is_wifi_6g())); // bit  8: ISWIFI6G
        out.push(bit(self.is_wifi_5g())); // bit  7: ISWIFI5G
        out.push(bit(self.is_wifi_2g())); // bit  6: ISWIFI2G
        out.push(bit(self.is_modem_5g())); // bit  5: ISMODEM5G
        out.push(bit(self.is_modem_4g())); // bit  4: ISMODEM4G
        out.push(bit(self.is_head_sar())); // bit  3: ISHEADSAR
        out.push(bit(self.country_group.bit2())); // bit  2: COUNTRY2
        out.push(bit(self.country_group.bit1())); // bit  1: COUNTRY1
        out.push(bit(self.country_group.bit0())); // bit  0: COUNTRY0
        out
    }

    /// Formats the Qualcomm `sys.oplus.wlan.sar_idx` property string matching
    /// `SarCommand.setSarIndex`:
    /// `<bits>:<2g_0_or_1>:<5g_band>[:<6g_band>]`.
    pub fn compute_property_value(&self) -> String {
        let idx = self.compute_index_bits();
        let is2g = i32::from(self.is_wifi_2g());
        let b5 = self.active_5g_band();
        let b6 = self.active_6g_band();
        if b6 == WifiBand::Wifi5gDisable {
            format!("{idx}:{is2g}:{}", b5.code())
        } else {
            format!("{idx}:{is2g}:{}:{}", b5.code(), b6.code())
        }
    }

    /// Formats the diagnostic dump string matching `WifiSarEngine.describeState()`
    /// character-for-character.
    pub fn describe_state(&self) -> String {
        let mut sap = String::from("[");
        for (i, &freq) in self.soft_ap_freqs_mhz.iter().enumerate() {
            if i > 0 {
                sap.push_str(", ");
            }
            let _ = write!(sap, "{freq}");
        }
        sap.push(']');

        format!(
            "prop={} cc={} group={}({}) region={} head={}(settings={},audio={}) \
             modem4g={}(cell={},data={}) modem5g={} \
             wifi(en={},sta={}@{},sap={},p2p={}@{}) \
             bt={}(bcast={}:{},on={}) \
             dc={}(raw={},duty={}%,statsOk={}) disabled={}",
            self.compute_property_value(),
            self.last_country_code,
            self.country_group.name(),
            self.country_group.bits_string(),
            self.current_region,
            self.is_head_sar(),
            self.settings_head_sar,
            self.audio_manager_head_sar,
            self.is_modem_4g(),
            self.cell_on,
            self.data_on,
            self.modem_5g_on,
            self.wifi_enabled,
            self.sta_connected,
            self.sta_freq_mhz,
            sap,
            self.p2p_connected,
            self.p2p_freq_mhz,
            self.is_bluetooth_txing(),
            self.has_bt_tx_broadcast,
            self.bt_tx_broadcast_value,
            self.bt_adapter_on,
            self.effective_dc_state(),
            self.dc_tracker.raw_duty_state(),
            self.dc_tracker.last_tx_duty(),
            self.dc_tracker.is_stats_available(),
            self.test_mode_sar_disabled,
        )
    }
}

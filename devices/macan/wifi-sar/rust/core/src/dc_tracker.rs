// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Stock OxygenOS Duty-Cycle SAR (DC SAR v2) hysteresis tracker.

use std::collections::HashMap;

use crate::WifiSarConfig;

/// Per-radio cumulative link-layer counter snapshot from
/// `WifiUsabilityStatsEntry.getWifiLinkLayerRadioStats()`.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct RadioCounter {
    /// Radio identifier (`RadioStats.getRadioId()`).
    pub radio_id: i64,
    /// Cumulative radio-on time in milliseconds.
    pub radio_on_time_ms: i64,
    /// Cumulative radio-TX time in milliseconds.
    pub radio_tx_time_ms: i64,
}

impl RadioCounter {
    /// Creates a new radio counter snapshot.
    pub const fn new(radio_id: i64, radio_on_time_ms: i64, radio_tx_time_ms: i64) -> Self {
        Self {
            radio_id,
            radio_on_time_ms,
            radio_tx_time_ms,
        }
    }
}

/// Stock OxygenOS Duty-Cycle SAR (DC SAR v2) hysteresis tracker.
///
/// Reproduces `com.oplus.server.wifi.sar.v2.DcState`, the v2 duty computation
/// in `com.oplus.server.wifi.sar.OplusWifiTxStats`, and the original
/// `DcSarTracker.java` verbatim:
/// - Thresholds on macan: `[20, 40, 60]` (%) with hysteresis offset `10` (%).
/// - State `3` (`11`) = lowest TX duty (`<= 20%`, highest allowed power limit);
///   state `0` (`00`) = highest TX duty (`>= 70%`, strictest power backoff).
/// - If usability stats cannot be registered, falls back to state `0` (`00`),
///   which is proven monotonically `<=` all other DC states across all rows of
///   `bdwlan.b0e` and `bdwlan.b0i`.
#[derive(Clone, Debug)]
pub struct DcSarTracker {
    config: WifiSarConfig,
    thresholds: Vec<i64>,
    offset: i32,

    prev_counters: HashMap<i64, RadioCounter>,
    cur_tx_duty_state: i32,
    last_tx_duty: i64,
    stats_available: bool,

    // Test override (stock ACTION_WIFI_SAR_TEST_CONFIG).
    test_enabled: bool,
    test_duty_state: i32,
}

impl DcSarTracker {
    /// Creates a new DC SAR tracker initialized to the lowest-duty state
    /// (`thresholds.len()`) with `stats_available = true`.
    pub fn new(config: WifiSarConfig) -> Self {
        let thresholds = config.dc_duty_thresholds().to_vec();
        let offset = config.dc_duty_threshold_offset();
        let cur_tx_duty_state = i32::try_from(thresholds.len()).unwrap_or(i32::MAX);
        Self {
            config,
            thresholds,
            offset,
            prev_counters: HashMap::new(),
            cur_tx_duty_state,
            last_tx_duty: 0,
            stats_available: true,
            test_enabled: false,
            test_duty_state: 0,
        }
    }

    /// Records whether `WifiManager.addOnWifiUsabilityStatsListener` succeeded.
    pub fn set_stats_available(&mut self, available: bool) {
        self.stats_available = available;
    }

    /// Returns whether usability stats collection is active.
    pub fn is_stats_available(&self) -> bool {
        self.stats_available
    }

    /// Applies or clears the stock `ACTION_WIFI_SAR_TEST_CONFIG` override,
    /// clamping `duty_state` to `0..=3`.
    pub fn set_test_config(&mut self, enabled: bool, duty_state: i32) {
        self.test_enabled = enabled;
        self.test_duty_state = duty_state.clamp(0, 3);
    }

    /// Clears stored per-radio baseline counters.
    pub fn reset_radio_history(&mut self) {
        self.prev_counters.clear();
    }

    /// Ingests a snapshot of per-radio cumulative counters from
    /// `WifiUsabilityStatsEntry.getWifiLinkLayerRadioStats()`.
    ///
    /// Returns `true` if [`Self::raw_duty_state`] changed.
    pub fn on_radio_stats_sample(&mut self, counters: &[RadioCounter]) -> bool {
        if counters.is_empty() {
            return false;
        }
        let mut max_duty: i64 = -1;
        for &cur in counters {
            if let Some(prev) = self.prev_counters.get(&cur.radio_id) {
                let on_delta = cur.radio_on_time_ms.wrapping_sub(prev.radio_on_time_ms);
                let tx_delta = cur.radio_tx_time_ms.wrapping_sub(prev.radio_tx_time_ms);
                if on_delta > 0 && tx_delta >= 0 {
                    let duty = tx_delta.wrapping_mul(100) / on_delta;
                    if duty > max_duty {
                        max_duty = duty;
                    }
                }
            }
            self.prev_counters.insert(cur.radio_id, cur);
        }
        if max_duty < 0 {
            return false;
        }
        self.update_from_duty(max_duty)
    }

    /// Updates the hysteresis state machine with an instantaneous max TX duty
    /// percentage (`0..=100`).
    ///
    /// Exact equivalent of `OplusWifiTxStats` lines 13819–13928 and
    /// `DcSarTracker.updateFromDuty`.
    ///
    /// Returns `true` if [`Self::raw_duty_state`] changed.
    pub fn update_from_duty(&mut self, tx_duty: i64) -> bool {
        let prev_state = self.cur_tx_duty_state;
        let n = self.thresholds.len();
        if n == 0 {
            self.last_tx_duty = tx_duty;
            return false;
        }
        let n_i32 = i32::try_from(n).unwrap_or(i32::MAX);
        let offset_i64 = i64::from(self.offset);

        if tx_duty > self.last_tx_duty {
            let base = if self.cur_tx_duty_state != n_i32 {
                let idx = usize::try_from(n_i32 - 1 - self.cur_tx_duty_state).unwrap_or(0);
                self.thresholds[idx]
            } else {
                self.thresholds[0]
            };
            let gate = base.wrapping_add(offset_i64);
            if tx_duty >= gate {
                for i in (0..n).rev() {
                    if tx_duty >= self.thresholds[i].wrapping_add(offset_i64) {
                        self.cur_tx_duty_state = (n_i32 - 1) - i32::try_from(i).unwrap_or(0);
                        break;
                    }
                }
            }
        } else if tx_duty < self.last_tx_duty {
            let gate = if self.cur_tx_duty_state != n_i32 {
                let idx = usize::try_from(n_i32 - 1 - self.cur_tx_duty_state).unwrap_or(0);
                self.thresholds[idx]
            } else {
                self.thresholds[0]
            };
            if tx_duty <= gate {
                for (i, &threshold) in self.thresholds.iter().enumerate() {
                    if tx_duty <= threshold {
                        self.cur_tx_duty_state = n_i32 - i32::try_from(i).unwrap_or(0);
                        break;
                    }
                }
            }
        }
        self.last_tx_duty = tx_duty;
        self.cur_tx_duty_state != prev_state
    }

    /// Returns the raw hysteresis duty state (`0..=thresholds.len()`).
    pub fn raw_duty_state(&self) -> i32 {
        self.cur_tx_duty_state
    }

    /// Returns the most recently processed TX duty percentage.
    pub fn last_tx_duty(&self) -> i64 {
        self.last_tx_duty
    }

    /// Computes the effective 2-bit DC SAR state (`0..=3`) matching
    /// `DcState.SarHandler.handleMessage(EVENT_DC_SAR_STATE_CHANGE)`.
    pub fn effective_duty_state(
        &self,
        wifi_enabled: bool,
        wifi_connected: bool,
        p2p_connected: bool,
        current_region: Option<&str>,
    ) -> i32 {
        if self.test_enabled {
            return self.test_duty_state;
        }
        if !self.stats_available {
            return 0;
        }
        if !wifi_enabled || !wifi_connected || p2p_connected {
            return 0;
        }
        if !self.config.is_dc_sar_region(current_region) {
            return 0;
        }
        self.cur_tx_duty_state
    }
}

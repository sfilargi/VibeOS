// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.macan.wifisar;

import java.util.HashMap;
import java.util.Map;

/**
 * Stock OxygenOS Duty-Cycle SAR (DC SAR v2) hysteresis tracker.
 *
 * <p>Reproduces {@code com.oplus.server.wifi.sar.v2.DcState} and the v2 duty
 * computation in {@code com.oplus.server.wifi.sar.OplusWifiTxStats}:
 * <ul>
 *   <li>Thresholds on macan: {@code [20, 40, 60]} (%) with hysteresis offset
 *       {@code 10} (%).</li>
 *   <li>State {@code 3} ({@code 11}) = lowest TX duty ({@code <= 20%}, highest
 *       allowed power limit); state {@code 0} ({@code 00}) = highest TX duty
 *       ({@code >= 70%}, strictest power backoff).</li>
 *   <li>If usability stats cannot be registered, falls back to state {@code 0}
 *       ({@code 00}), which is proven monotonically {@code <=} all other DC
 *       states across all rows of {@code bdwlan.b0e} and {@code bdwlan.b0i}.</li>
 * </ul>
 */
public final class DcSarTracker {
    public static final class RadioCounter {
        public final long radioId;
        public final long radioOnTimeMs;
        public final long radioTxTimeMs;

        public RadioCounter(long radioId, long radioOnTimeMs, long radioTxTimeMs) {
            this.radioId = radioId;
            this.radioOnTimeMs = radioOnTimeMs;
            this.radioTxTimeMs = radioTxTimeMs;
        }
    }

    private final WifiSarConfig mConfig;
    private final long[] mThresholds;
    private final int mOffset;

    private final Map<Long, RadioCounter> mPrevCounters = new HashMap<>();
    private int mCurTxDutyState;
    private long mLastTxDuty;
    private boolean mStatsAvailable = true;

    // Test override (stock ACTION_WIFI_SAR_TEST_CONFIG)
    private boolean mTestEnabled;
    private int mTestDutyState;

    public DcSarTracker(WifiSarConfig config) {
        mConfig = config;
        mThresholds = config.dcDutyThresholds();
        mOffset = config.dcDutyThresholdOffset();
        mCurTxDutyState = mThresholds.length;
        mLastTxDuty = 0L;
    }

    public void setStatsAvailable(boolean available) {
        mStatsAvailable = available;
    }

    public boolean isStatsAvailable() {
        return mStatsAvailable;
    }

    public void setTestConfig(boolean enabled, int dutyState) {
        mTestEnabled = enabled;
        mTestDutyState = Math.max(0, Math.min(3, dutyState));
    }

    public void resetRadioHistory() {
        mPrevCounters.clear();
    }

    /**
     * Ingests a snapshot of per-radio cumulative counters from
     * {@code WifiUsabilityStatsEntry.getWifiLinkLayerRadioStats()}.
     *
     * @return {@code true} if {@link #getRawDutyState()} changed.
     */
    public boolean onRadioStatsSample(RadioCounter[] counters) {
        if (counters == null || counters.length == 0) {
            return false;
        }
        long maxDuty = -1L;
        for (RadioCounter cur : counters) {
            RadioCounter prev = mPrevCounters.get(cur.radioId);
            if (prev != null) {
                long onDelta = cur.radioOnTimeMs - prev.radioOnTimeMs;
                long txDelta = cur.radioTxTimeMs - prev.radioTxTimeMs;
                if (onDelta > 0L && txDelta >= 0L) {
                    long duty = (txDelta * 100L) / onDelta;
                    if (duty > maxDuty) {
                        maxDuty = duty;
                    }
                }
            }
            mPrevCounters.put(cur.radioId, cur);
        }
        if (maxDuty < 0L) {
            return false;
        }
        return updateFromDuty(maxDuty);
    }

    /**
     * Updates the hysteresis state machine with an instantaneous max TX duty
     * percentage ({@code 0..100}).
     *
     * <p>Exact bytecode equivalent of {@code OplusWifiTxStats} lines 13819–13928.
     *
     * @return {@code true} if {@link #getRawDutyState()} changed.
     */
    public boolean updateFromDuty(long txDuty) {
        int prevState = mCurTxDutyState;
        int n = mThresholds.length;
        if (n == 0) {
            mLastTxDuty = txDuty;
            return false;
        }

        if (txDuty > mLastTxDuty) {
            long gate = (mCurTxDutyState != n
                    ? mThresholds[n - 1 - mCurTxDutyState]
                    : mThresholds[0]) + mOffset;
            if (txDuty >= gate) {
                for (int i = n - 1; i >= 0; i--) {
                    if (txDuty >= mThresholds[i] + mOffset) {
                        mCurTxDutyState = (n - 1) - i;
                        break;
                    }
                }
            }
        } else if (txDuty < mLastTxDuty) {
            long gate = (mCurTxDutyState != n
                    ? mThresholds[n - 1 - mCurTxDutyState]
                    : mThresholds[0]);
            if (txDuty <= gate) {
                for (int i = 0; i < n; i++) {
                    if (txDuty <= mThresholds[i]) {
                        mCurTxDutyState = n - i;
                        break;
                    }
                }
            }
        }
        mLastTxDuty = txDuty;
        return mCurTxDutyState != prevState;
    }

    public int getRawDutyState() {
        return mCurTxDutyState;
    }

    public long getLastTxDuty() {
        return mLastTxDuty;
    }

    /**
     * Computes the effective 2-bit DC SAR state ({@code 0..3}) matching
     * {@code DcState.SarHandler.handleMessage(EVENT_DC_SAR_STATE_CHANGE)}.
     */
    public int getEffectiveDutyState(
            boolean wifiEnabled,
            boolean wifiConnected,
            boolean p2pConnected,
            String currentRegion) {
        if (mTestEnabled) {
            return mTestDutyState;
        }
        if (!mStatsAvailable) {
            return 0;
        }
        if (!wifiEnabled || !wifiConnected || p2pConnected) {
            return 0;
        }
        if (!mConfig.isDcSarRegion(currentRegion)) {
            return 0;
        }
        return mCurTxDutyState;
    }
}

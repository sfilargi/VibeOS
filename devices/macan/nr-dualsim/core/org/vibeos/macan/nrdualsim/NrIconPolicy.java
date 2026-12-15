// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure-Java NR icon rule engine reproducing stock {@code OplusNrStateUpdater} and
 * {@code OplusNetworkManagerImpl} (ConfigDefault 30s smooth delay + 50-cell 72h LTE
 * anchor memory, ConfigA connected-only, ConfigAD modem {@code IQtiRadio} nrIconType,
 * and 5G+/5G UC/5G UW/5Ge carrier mappings).
 */
public final class NrIconPolicy {
    private NrIconPolicy() {}

    // Mirrors TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_* plus pass-through sentinel.
    public static final int OVERRIDE_PASS_THROUGH = -1;
    public static final int OVERRIDE_NONE = 0;
    public static final int OVERRIDE_LTE_CA = 1;
    public static final int OVERRIDE_LTE_ADVANCED_PRO = 2; // 5Ge
    public static final int OVERRIDE_NR_NSA = 3;           // 5G
    public static final int OVERRIDE_NR_ADVANCED = 5;      // 5G+ / 5G UC / 5G UW

    // Mirrors NetworkRegistrationInfo.NR_STATE_*
    public static final int NR_STATE_NONE = 0;
    public static final int NR_STATE_RESTRICTED = 1;
    public static final int NR_STATE_NOT_RESTRICTED = 2;
    public static final int NR_STATE_CONNECTED = 3;

    // Mirrors TelephonyManager.NETWORK_TYPE_*
    public static final int NETWORK_TYPE_LTE = 13;
    public static final int NETWORK_TYPE_NR = 20;

    // Mirrors IQtiRadio nrIconType
    public static final int QTI_ICON_UNKNOWN = -1;
    public static final int QTI_ICON_NONE = 0;
    public static final int QTI_ICON_5G_BASIC = 1;
    public static final int QTI_ICON_5G_UWB = 2;

    // Stock carrier_customized_nricon_config modes
    public static final int CONFIG_DEFAULT = 0;
    public static final int CONFIG_A = 1;
    public static final int CONFIG_AOSP_2 = 2;
    public static final int CONFIG_AOSP_3 = 3;
    public static final int CONFIG_AD = 5;

    // Stock OplusNrStateUpdater timings and bounds
    public static final long SMOOTH_DELAY_MS = 30_000L;
    public static final int ANCHOR_CELL_CACHE_MAX = 50;
    public static final long ANCHOR_CELL_EXPIRY_MS = 72L * 3600L * 1000L;

    public static final class CarrierIconConfig {
        public final int customizedNrIconConfig;
        public final boolean notSupportOptimizedNrIcon;
        public final boolean smoothDelayDisabled;
        public final boolean cellMemoryDisabled;
        public final boolean iconNrAd5gUc;
        public final boolean iconNrAd5gUw;
        public final boolean iconNrAd5gPlus;
        public final boolean iconLteAd5ge;
        public final int prop5geType;

        public CarrierIconConfig(int customizedNrIconConfig, boolean notSupportOptimizedNrIcon,
                boolean smoothDelayDisabled, boolean cellMemoryDisabled,
                boolean iconNrAd5gUc, boolean iconNrAd5gUw, boolean iconNrAd5gPlus,
                boolean iconLteAd5ge, int prop5geType) {
            this.customizedNrIconConfig = customizedNrIconConfig;
            this.notSupportOptimizedNrIcon = notSupportOptimizedNrIcon;
            this.smoothDelayDisabled = smoothDelayDisabled;
            this.cellMemoryDisabled = cellMemoryDisabled;
            this.iconNrAd5gUc = iconNrAd5gUc;
            this.iconNrAd5gUw = iconNrAd5gUw;
            this.iconNrAd5gPlus = iconNrAd5gPlus;
            this.iconLteAd5ge = iconLteAd5ge;
            this.prop5geType = prop5geType;
        }

        public boolean hasAdvancedNrIconCarrierFlag() {
            return iconNrAd5gUc || iconNrAd5gUw || iconNrAd5gPlus;
        }

        public boolean supports5ge() {
            return iconLteAd5ge && prop5geType == 2;
        }
    }

    public static final class RadioInput {
        public final int dataNetworkType;
        public final int nrState;
        public final boolean isNrMmwave;
        public final boolean isLteCa;
        public final int qtiNrIconType;
        public final String cellKey;
        public final long nowMs;

        public RadioInput(int dataNetworkType, int nrState, boolean isNrMmwave, boolean isLteCa,
                int qtiNrIconType, String cellKey, long nowMs) {
            this.dataNetworkType = dataNetworkType;
            this.nrState = nrState;
            this.isNrMmwave = isNrMmwave;
            this.isLteCa = isLteCa;
            this.qtiNrIconType = qtiNrIconType;
            this.cellKey = cellKey;
            this.nowMs = nowMs;
        }
    }

    public static final class EvalResult {
        /** Value for {@code vibeos_nr_icon_override_slot<N>} (-1 = AOSP pass-through). */
        public final int displayOverride;
        /** Value for stock {@code Settings.Global nr_icon} (0, 2, 3, or 5). */
        public final int stockNrIconValue;
        /** Delay in ms before re-evaluating (for 30s smooth timer), or 0 if none needed. */
        public final long recheckAfterMs;

        public EvalResult(int displayOverride, int stockNrIconValue, long recheckAfterMs) {
            this.displayOverride = displayOverride;
            this.stockNrIconValue = stockNrIconValue;
            this.recheckAfterMs = recheckAfterMs;
        }
    }

    /** Stateful per-slot evaluator managing the 50-cell LTE anchor cache and 30s smooth timer. */
    public static final class SlotEvaluator {
        private final LinkedHashMap<String, Long> mAnchorCells =
                new LinkedHashMap<>(ANCHOR_CELL_CACHE_MAX + 1, 0.75f, true);
        private int mLastShown5gOverride = OVERRIDE_NONE;
        private String mLast5gCellKey = null;
        private long mSmoothDeadlineMs = 0L;

        public void reset() {
            mAnchorCells.clear();
            mLastShown5gOverride = OVERRIDE_NONE;
            mLast5gCellKey = null;
            mSmoothDeadlineMs = 0L;
        }

        public int anchorCellCount() {
            return mAnchorCells.size();
        }

        public EvalResult evaluate(RadioInput in, CarrierIconConfig cfg) {
            pruneExpiredCells(in.nowMs);

            boolean isLte = (in.dataNetworkType == NETWORK_TYPE_LTE);
            boolean isNrSa = (in.dataNetworkType == NETWORK_TYPE_NR);

            // Non-LTE / non-NR RATs immediately clear smooth state and defer to AOSP.
            if (!isLte && !isNrSa) {
                clearSmoothState();
                return new EvalResult(OVERRIDE_PASS_THROUGH, OVERRIDE_NONE, 0L);
            }

            // Config 2/3: AOSP pass-through (except AT&T 5Ge on LTE CA if configured).
            if (cfg.customizedNrIconConfig == CONFIG_AOSP_2
                    || cfg.customizedNrIconConfig == CONFIG_AOSP_3) {
                clearSmoothState();
                if (isLte && in.isLteCa && cfg.supports5ge()
                        && in.nrState != NR_STATE_CONNECTED
                        && in.nrState != NR_STATE_NOT_RESTRICTED) {
                    return new EvalResult(OVERRIDE_LTE_ADVANCED_PRO, OVERRIDE_LTE_ADVANCED_PRO, 0L);
                }
                return new EvalResult(OVERRIDE_PASS_THROUGH, OVERRIDE_NONE, 0L);
            }

            // ConfigAD (mode 5) or US 5G UC/UW/5G+ carriers when modem reports IQtiRadio iconType.
            if ((cfg.customizedNrIconConfig == CONFIG_AD || cfg.hasAdvancedNrIconCarrierFlag())
                    && in.qtiNrIconType != QTI_ICON_UNKNOWN) {
                return evaluateModemDriven(in, cfg, isLte, isNrSa);
            }

            // ConfigA (mode 1): strict connected-only 5G icon.
            if (cfg.customizedNrIconConfig == CONFIG_A) {
                clearSmoothState();
                if (isNrSa) {
                    int ov = (in.qtiNrIconType == QTI_ICON_5G_UWB || in.isNrMmwave)
                            ? OVERRIDE_NR_ADVANCED : OVERRIDE_NONE;
                    return new EvalResult(ov,
                            ov == OVERRIDE_NR_ADVANCED ? OVERRIDE_NR_ADVANCED : OVERRIDE_NR_NSA,
                            0L);
                }
                if (in.nrState == NR_STATE_CONNECTED) {
                    int ov = (in.qtiNrIconType == QTI_ICON_5G_UWB || in.isNrMmwave)
                            ? OVERRIDE_NR_ADVANCED : OVERRIDE_NR_NSA;
                    return new EvalResult(ov, ov, 0L);
                }
                int lteOv = (in.isLteCa && cfg.supports5ge())
                        ? OVERRIDE_LTE_ADVANCED_PRO : OVERRIDE_NONE;
                return new EvalResult(lteOv, lteOv, 0L);
            }

            // ConfigDefault (mode 0): optimized NR icon with 30s smooth delay & 50-cell anchor memory.
            return evaluateOptimizedDefault(in, cfg, isLte, isNrSa);
        }

        private EvalResult evaluateModemDriven(RadioInput in, CarrierIconConfig cfg,
                boolean isLte, boolean isNrSa) {
            clearSmoothState();
            if (in.qtiNrIconType == QTI_ICON_5G_UWB) {
                return new EvalResult(OVERRIDE_NR_ADVANCED, OVERRIDE_NR_ADVANCED, 0L);
            }
            if (in.qtiNrIconType == QTI_ICON_5G_BASIC) {
                if (isNrSa) {
                    return new EvalResult(OVERRIDE_NONE, OVERRIDE_NR_NSA, 0L);
                }
                return new EvalResult(OVERRIDE_NR_NSA, OVERRIDE_NR_NSA, 0L);
            }
            // QTI_ICON_NONE
            if (isNrSa) {
                return new EvalResult(OVERRIDE_NONE, OVERRIDE_NR_NSA, 0L);
            }
            if (isLte && in.isLteCa && cfg.supports5ge()) {
                return new EvalResult(OVERRIDE_LTE_ADVANCED_PRO, OVERRIDE_LTE_ADVANCED_PRO, 0L);
            }
            return new EvalResult(OVERRIDE_NONE, OVERRIDE_NONE, 0L);
        }

        private EvalResult evaluateOptimizedDefault(RadioInput in, CarrierIconConfig cfg,
                boolean isLte, boolean isNrSa) {
            boolean advanced = (in.qtiNrIconType == QTI_ICON_5G_UWB) || in.isNrMmwave;

            if (isNrSa) {
                int ov = advanced ? OVERRIDE_NR_ADVANCED : OVERRIDE_NONE;
                mLastShown5gOverride = advanced ? OVERRIDE_NR_ADVANCED : OVERRIDE_NR_NSA;
                mLast5gCellKey = in.cellKey;
                mSmoothDeadlineMs = 0L;
                return new EvalResult(ov, mLastShown5gOverride, 0L);
            }

            // LTE RAT: check active or available NR NSA
            boolean nrActiveOrAvailable = (in.nrState == NR_STATE_CONNECTED)
                    || (in.nrState == NR_STATE_NOT_RESTRICTED);
            if (nrActiveOrAvailable) {
                int ov = advanced ? OVERRIDE_NR_ADVANCED : OVERRIDE_NR_NSA;
                mLastShown5gOverride = ov;
                mLast5gCellKey = in.cellKey;
                mSmoothDeadlineMs = 0L;
                if (!cfg.cellMemoryDisabled && in.cellKey != null && !in.cellKey.isEmpty()) {
                    rememberAnchorCell(in.cellKey, in.nowMs);
                }
                return new EvalResult(ov, ov, 0L);
            }

            // Dropped to LTE without active/available NR: check cell memory & 30s smooth delay.
            boolean allowOptimized = !cfg.notSupportOptimizedNrIcon;
            boolean knownAnchor = allowOptimized && !cfg.cellMemoryDisabled
                    && in.cellKey != null && mAnchorCells.containsKey(in.cellKey);
            boolean sameCellAs5g = allowOptimized && mLastShown5gOverride != OVERRIDE_NONE
                    && in.cellKey != null && in.cellKey.equals(mLast5gCellKey);

            if (allowOptimized && !cfg.smoothDelayDisabled && (sameCellAs5g || knownAnchor)) {
                int heldOverride = (mLastShown5gOverride != OVERRIDE_NONE)
                        ? mLastShown5gOverride : OVERRIDE_NR_NSA;
                if (mSmoothDeadlineMs == 0L) {
                    mSmoothDeadlineMs = in.nowMs + SMOOTH_DELAY_MS;
                }
                long remaining = mSmoothDeadlineMs - in.nowMs;
                if (remaining > 0L) {
                    return new EvalResult(heldOverride, heldOverride, remaining);
                }
            }

            clearSmoothState();
            if (isLte && in.isLteCa && cfg.supports5ge()) {
                return new EvalResult(OVERRIDE_LTE_ADVANCED_PRO, OVERRIDE_LTE_ADVANCED_PRO, 0L);
            }
            return new EvalResult(OVERRIDE_NONE, OVERRIDE_NONE, 0L);
        }

        private void rememberAnchorCell(String cellKey, long nowMs) {
            mAnchorCells.put(cellKey, nowMs);
            while (mAnchorCells.size() > ANCHOR_CELL_CACHE_MAX) {
                Iterator<String> it = mAnchorCells.keySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                } else {
                    break;
                }
            }
        }

        private void pruneExpiredCells(long nowMs) {
            Iterator<Map.Entry<String, Long>> it = mAnchorCells.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, Long> e = it.next();
                if (nowMs - e.getValue() > ANCHOR_CELL_EXPIRY_MS) {
                    it.remove();
                }
            }
        }

        private void clearSmoothState() {
            mLastShown5gOverride = OVERRIDE_NONE;
            mLast5gCellKey = null;
            mSmoothDeadlineMs = 0L;
        }
    }
}

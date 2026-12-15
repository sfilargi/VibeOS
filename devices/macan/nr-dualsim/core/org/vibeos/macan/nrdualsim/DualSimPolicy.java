// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

/**
 * Pure-Java Dual-SIM policy reproducing stock {@code OplusTempDdsSwitcher},
 * {@code SmartTempDdsSwitchController}, {@code DualPsEnableManager},
 * {@code DualPsConfig}, {@code OplusPhoneSwitcherImpl}, and {@code MsimSubModeManager}.
 */
public final class DualSimPolicy {
    private DualSimPolicy() {}

    // Stock MsimSubModeManager enums (subsys-litefeature-plugin.jar)
    public static final int MSIM_SUB_MODE_DSDS = 0;
    public static final int MSIM_SUB_MODE_DSDA = 1;
    public static final int MSIM_SUB_MODE_DSDA_ONGOING = 2;
    public static final int MSIM_SUB_MODE_DSDA_MTK_DSDA = 3;
    public static final int MSIM_SUB_MODE_DSDA_MTK_DSDS = 4;
    public static final int MSIM_SUB_MODE_INVALID_STOCK = 255;
    public static final int MSIM_SUB_MODE_INVALID = -1;

    public static final int DSDA_TX_MODE_NONE = 0;
    public static final int DSDA_TX_MODE_TX_FULL = 1;
    public static final int DSDA_TX_MODE_TX_SHARING = 2;
    public static final int DSDA_TX_MODE_TX_FASTSTREAM_GAIN = 3;
    public static final int DSDA_TX_MODE_INVALID_STOCK = 255;
    public static final int DSDA_TX_MODE_INVALID = -1;

    /**
     * Computes per-slot {@code boolean[]} for
     * {@code IQtiRadioConfig.sendUserPreferenceForDataDuringVoiceCall} matching stock
     * {@code SmartTempDdsSwitchController}.
     *
     * <p>The DDS slot is always {@code false}; each non-DDS slot is {@code true} iff
     * {@code enable_temp_dds == 1}, mobile data is enabled on the DDS slot, and either
     * the non-DDS slot is not roaming or its data-roaming toggle is enabled.
     */
    public static boolean[] computeTempDdsAllowedPerSlot(
            int slotCount,
            int ddsSlot,
            boolean tempDdsEnabled,
            boolean ddsDataEnabled,
            boolean[] roamingPerSlot,
            boolean[] dataRoamingEnabledPerSlot) {
        if (slotCount <= 0) {
            return new boolean[0];
        }
        boolean[] allowed = new boolean[slotCount];
        if (!tempDdsEnabled || !ddsDataEnabled || slotCount < 2) {
            return allowed;
        }
        for (int slot = 0; slot < slotCount; slot++) {
            if (slot == ddsSlot) {
                allowed[slot] = false;
                continue;
            }
            boolean roaming = (roamingPerSlot != null && slot < roamingPerSlot.length)
                    && roamingPerSlot[slot];
            boolean dataRoamingOn = (dataRoamingEnabledPerSlot != null
                    && slot < dataRoamingEnabledPerSlot.length)
                    && dataRoamingEnabledPerSlot[slot];
            allowed[slot] = !roaming || dataRoamingOn;
        }
        return allowed;
    }

    /**
     * Computes whether AOSP {@code MOBILE_DATA_POLICY_AUTO_DATA_SWITCH} should be enabled
     * on active subscriptions (matches stock {@code OplusTempDdsSwitcher:126-132}).
     */
    public static boolean computeAutoDataSwitchEnabled(int activeSubCount,
            boolean smartDdsFeatureEnabled) {
        return activeSubCount >= 2 && smartDdsFeatureEnabled;
    }

    /**
     * Computes effective Dual-PS preference for {@code IQtiRadioConfig.setDualDataUserPreference}
     * (matches stock {@code DualPsEnableManager} + {@code DualPsConfig}).
     */
    public static boolean computeDualPsEnabled(boolean dualDataCapable, int activeSubCount,
            boolean smartDdsFeatureEnabled, String dualPsConfigProp) {
        if (!dualDataCapable || activeSubCount < 2) {
            return false;
        }
        boolean engineerOverride = (dualPsConfigProp != null && dualPsConfigProp.startsWith("1"));
        return smartDdsFeatureEnabled || engineerOverride;
    }

    /**
     * Matches stock {@code OplusPhoneSwitcherImpl.isTelephonyTempDdsSwitchEnabled()} lines 822-828:
     * when QTI smart temp-DDS is not supported by the modem ({@code !ddsSwitchCapable}) and the
     * modem reports {@code MsimSubMode:DSDA} with {@code TX_FULL} or {@code TX_FASTSTREAM_GAIN},
     * telephony must not perform a temporary DDS switch because simultaneous full/faststream DSDA
     * already handles concurrent voice + data.
     */
    public static boolean shouldSuppressTelephonyTempDdsForDsda(
            boolean ddsSwitchCapable, int msimSubMode, int dsdaTxMode) {
        if (ddsSwitchCapable) {
            return false;
        }
        boolean isDsda = (msimSubMode == MSIM_SUB_MODE_DSDA
                || msimSubMode == MSIM_SUB_MODE_DSDA_MTK_DSDA);
        boolean isFullOrFaststream = (dsdaTxMode == DSDA_TX_MODE_TX_FULL
                || dsdaTxMode == DSDA_TX_MODE_TX_FASTSTREAM_GAIN);
        return isDsda && isFullOrFaststream;
    }

    /**
     * Computes whether AOSP {@code MOBILE_DATA_POLICY_DATA_ON_NON_DEFAULT_DURING_VOICE_CALL}
     * should be enabled on a slot, combining user {@code enable_temp_dds} with stock
     * {@code OplusPhoneSwitcherImpl} DSDA {@code TX_FULL} / {@code TX_FASTSTREAM_GAIN} suppression.
     */
    public static boolean computeNonDdsCallDataPolicyEnabled(
            int activeSubCount,
            boolean tempDdsEnabled,
            boolean isDdsSlot,
            boolean ddsSwitchCapable,
            int msimSubMode,
            int dsdaTxMode) {
        if (activeSubCount < 2 || !tempDdsEnabled || isDdsSlot) {
            return false;
        }
        return !shouldSuppressTelephonyTempDdsForDsda(ddsSwitchCapable, msimSubMode, dsdaTxMode);
    }

    /**
     * Fallback estimator used only until the first exact modem DSDA/MSIM value arrives from
     * {@code VibeOSRfExposure}.
     */
    public static int deriveMsimSubMode(int activeSubCount, boolean dualDataCapable,
            boolean concurrentVoiceAndDataSupported, boolean dualDataActiveNow) {
        if (activeSubCount < 2) {
            return MSIM_SUB_MODE_INVALID_STOCK;
        }
        if (dualDataActiveNow) {
            return MSIM_SUB_MODE_DSDA_ONGOING;
        }
        if (dualDataCapable || concurrentVoiceAndDataSupported) {
            return MSIM_SUB_MODE_DSDA;
        }
        return MSIM_SUB_MODE_DSDS;
    }

    /**
     * Formats stock {@code MsimSubModeManager} status string written to
     * {@code oplus.radio.msim_sub_dsda_tx_mode} and {@code oplus.radio.global_msim_sub_dsda_tx_mode}
     * (exact match to {@code MsimSubModeManager.updateMismSubDsdaTxSetings}, lines 308-330).
     */
    public static String formatMsimSubMode(int msimSubMode, int dsdaTxMode) {
        if (msimSubMode == MSIM_SUB_MODE_DSDS || msimSubMode == MSIM_SUB_MODE_DSDA_MTK_DSDS) {
            return "MsimSubMode:DSDS;DsdaTxMode:NONE";
        }
        if (msimSubMode == MSIM_SUB_MODE_DSDA || msimSubMode == MSIM_SUB_MODE_DSDA_MTK_DSDA) {
            if (dsdaTxMode == DSDA_TX_MODE_TX_FULL) {
                return "MsimSubMode:DSDA;DsdaTxMode:TX_FULL";
            }
            if (dsdaTxMode == DSDA_TX_MODE_TX_SHARING) {
                return "MsimSubMode:DSDA;DsdaTxMode:TX_SHARING";
            }
            if (dsdaTxMode == DSDA_TX_MODE_TX_FASTSTREAM_GAIN) {
                return "MsimSubMode:DSDA;DsdaTxMode:TX_FASTSTREAM_GAIN";
            }
            return "MsimSubMode:DSDA;DsdaTxMode:INVALID";
        }
        if (msimSubMode == MSIM_SUB_MODE_DSDA_ONGOING) {
            if (dsdaTxMode == DSDA_TX_MODE_TX_FULL) {
                return "MsimSubMode:DSDA ONGOING;DsdaTxMode:TX_FULL";
            }
            if (dsdaTxMode == DSDA_TX_MODE_TX_SHARING) {
                return "MsimSubMode:DSDA ONGOING;DsdaTxMode:TX_SHARING";
            }
            return "MsimSubMode:DSDA ONGOING;DsdaTxMode:INVALID";
        }
        return "MsimSubMode:INVALID;DsdaTxMode:INVALID";
    }

    public static String msimSubModeName(int mode) {
        switch (mode) {
            case MSIM_SUB_MODE_DSDS:
            case MSIM_SUB_MODE_DSDA_MTK_DSDS:
                return "DSDS";
            case MSIM_SUB_MODE_DSDA:
            case MSIM_SUB_MODE_DSDA_MTK_DSDA:
                return "DSDA";
            case MSIM_SUB_MODE_DSDA_ONGOING:
                return "DSDA ONGOING";
            default:
                return "INVALID";
        }
    }

    public static String dsdaTxModeName(int txMode) {
        switch (txMode) {
            case DSDA_TX_MODE_NONE:
                return "NONE";
            case DSDA_TX_MODE_TX_FULL:
                return "TX_FULL";
            case DSDA_TX_MODE_TX_SHARING:
                return "TX_SHARING";
            case DSDA_TX_MODE_TX_FASTSTREAM_GAIN:
                return "TX_FASTSTREAM_GAIN";
            default:
                return "INVALID";
        }
    }

    /**
     * Parses fallback {@code vendor.oplus.radio.msim_sub_dsda_tx_mode} property value.
     * Supports both stock's raw {@code "<msimSubMode>:<dsdaTxMode>"} format
     * ({@code MsimSubModeManager.java:335}) and a pre-formatted
     * {@code "MsimSubMode:...;DsdaTxMode:..."} string. Returns {@code null} if empty or invalid.
     */
    public static int[] parseVendorPropFallback(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.startsWith("MsimSubMode:")) {
            int semi = trimmed.indexOf(";DsdaTxMode:");
            if (semi < 0) {
                return null;
            }
            String subStr = trimmed.substring("MsimSubMode:".length(), semi).trim();
            String txStr = trimmed.substring(semi + ";DsdaTxMode:".length()).trim();
            return new int[] {parseSubModeName(subStr), parseTxModeName(txStr)};
        }
        int colon = trimmed.indexOf(':');
        if (colon > 0 && colon < trimmed.length() - 1) {
            try {
                int subMode = Integer.parseInt(trimmed.substring(0, colon).trim());
                int txMode = Integer.parseInt(trimmed.substring(colon + 1).trim());
                return new int[] {subMode, txMode};
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static int parseSubModeName(String name) {
        if ("DSDS".equals(name)) return MSIM_SUB_MODE_DSDS;
        if ("DSDA".equals(name)) return MSIM_SUB_MODE_DSDA;
        if ("DSDA ONGOING".equals(name)) return MSIM_SUB_MODE_DSDA_ONGOING;
        return MSIM_SUB_MODE_INVALID_STOCK;
    }

    private static int parseTxModeName(String name) {
        if ("NONE".equals(name)) return DSDA_TX_MODE_NONE;
        if ("TX_FULL".equals(name)) return DSDA_TX_MODE_TX_FULL;
        if ("TX_SHARING".equals(name)) return DSDA_TX_MODE_TX_SHARING;
        if ("TX_FASTSTREAM_GAIN".equals(name)) return DSDA_TX_MODE_TX_FASTSTREAM_GAIN;
        return DSDA_TX_MODE_INVALID_STOCK;
    }

    /** Resolved effective MSIM sub-mode + DSDA TX mode and provenance. */
    public static final class MsimResolution {
        public final int msimSubMode;
        public final int dsdaTxMode;
        public final String formatted;
        public final boolean fromModemForward;
        public final int lastSlot;
        public final String source;

        public MsimResolution(int msimSubMode, int dsdaTxMode, String formatted,
                boolean fromModemForward, int lastSlot, String source) {
            this.msimSubMode = msimSubMode;
            this.dsdaTxMode = dsdaTxMode;
            this.formatted = formatted;
            this.fromModemForward = fromModemForward;
            this.lastSlot = lastSlot;
            this.source = source;
        }
    }

    /**
     * Stateful tracker for modem-forwarded DSDA/MSIM sub-mode in {@code VibeOSMacanNrDualSim}.
     *
     * <p>Until the first forwarded value arrives from {@code VibeOSRfExposure}, {@link #resolve}
     * falls back to {@code vendor.oplus.radio.msim_sub_dsda_tx_mode} or the capability-based
     * estimate. Once any forwarded value has arrived, the tracker always uses the exact modem
     * mode (with stock {@code MsimSubModeManager}'s invalidation on SIM removal / dual-SIM
     * service loss and automatic refresh trigger when both SIMs return to data service).
     */
    public static final class MsimSubModeTracker {
        private final int[] mSlotSubMode;
        private final int[] mSlotTxMode;
        private final boolean[] mSlotSeen;

        private boolean mHasForwarded;
        private int mCurrentSubMode = MSIM_SUB_MODE_INVALID_STOCK;
        private int mCurrentTxMode = DSDA_TX_MODE_INVALID_STOCK;
        private int mLastSlot = -1;
        private int mLastIndicationType = -1;
        private String mLastSource = "none";
        private long mLastTimestampMs = 0L;

        private boolean mFirstAction = true;
        private boolean mWasDualInService = false;
        private int mLastActiveSubCount = -1;

        public MsimSubModeTracker(int slotCount) {
            int n = Math.max(1, slotCount);
            mSlotSubMode = new int[n];
            mSlotTxMode = new int[n];
            mSlotSeen = new boolean[n];
            for (int i = 0; i < n; i++) {
                mSlotSubMode[i] = MSIM_SUB_MODE_INVALID_STOCK;
                mSlotTxMode[i] = DSDA_TX_MODE_INVALID_STOCK;
            }
        }

        public boolean hasForwarded() {
            return mHasForwarded;
        }

        /** Records an exact modem mode forwarded by {@code VibeOSRfExposure}. */
        public void onForwarded(int slot, int msimSubMode, int dsdaTxMode, int indicationType,
                String source, long timestampMs) {
            mHasForwarded = true;
            mCurrentSubMode = msimSubMode;
            mCurrentTxMode = dsdaTxMode;
            mLastSlot = slot;
            mLastIndicationType = indicationType;
            mLastSource = (source != null && !source.isEmpty()) ? source : "forwarded";
            mLastTimestampMs = timestampMs;
            if (slot >= 0 && slot < mSlotSeen.length) {
                mSlotSubMode[slot] = msimSubMode;
                mSlotTxMode[slot] = dsdaTxMode;
                mSlotSeen[slot] = true;
            }
        }

        /**
         * Tracks SIM count and dual-SIM data registration transitions matching stock
         * {@code MsimSubModeManager.onSimStateChange} and {@code onServiceStateChanged}.
         *
         * @return {@code true} if the controller should request a fresh modem query from
         *         {@code VibeOSRfExposure}.
         */
        public boolean onSimOrServiceAvailabilityChanged(int activeSubCount,
                boolean allDataInService) {
            boolean dualInService = (activeSubCount >= 2) && allDataInService;
            boolean simRemoved = (mLastActiveSubCount >= 2 && activeSubCount < 2);
            boolean lostDualService = (mWasDualInService && !dualInService);
            mLastActiveSubCount = activeSubCount;
            mWasDualInService = dualInService;

            if (dualInService) {
                if (mFirstAction
                        && (mCurrentSubMode == MSIM_SUB_MODE_INVALID_STOCK
                                || mCurrentTxMode == DSDA_TX_MODE_INVALID_STOCK)) {
                    mFirstAction = false;
                    return true;
                }
                return false;
            }

            if (simRemoved || lostDualService) {
                mFirstAction = true;
                if (mHasForwarded) {
                    mCurrentSubMode = MSIM_SUB_MODE_INVALID_STOCK;
                    mCurrentTxMode = DSDA_TX_MODE_INVALID_STOCK;
                    mLastSource = simRemoved ? "sim_absent" : "service_lost";
                }
            }
            return false;
        }

        /**
         * Resolves the effective MSIM sub-mode and DSDA TX mode. Uses the forwarded modem state
         * whenever available, falling back to the vendor property / capability estimate only until
         * the first forwarded value arrives.
         */
        public MsimResolution resolve(int activeSubCount, boolean dualDataCapable,
                boolean concurrentVoiceAndDataSupported, boolean dualDataActiveNow,
                String vendorPropFallback) {
            if (mHasForwarded) {
                String formatted = formatMsimSubMode(mCurrentSubMode, mCurrentTxMode);
                return new MsimResolution(mCurrentSubMode, mCurrentTxMode, formatted,
                        true, mLastSlot, mLastSource);
            }

            int[] parsedProp = parseVendorPropFallback(vendorPropFallback);
            if (parsedProp != null) {
                String formatted = formatMsimSubMode(parsedProp[0], parsedProp[1]);
                return new MsimResolution(parsedProp[0], parsedProp[1], formatted,
                        false, -1, "fallback_prop");
            }

            int subMode = deriveMsimSubMode(activeSubCount, dualDataCapable,
                    concurrentVoiceAndDataSupported, dualDataActiveNow);
            int txMode = (subMode == MSIM_SUB_MODE_DSDA || subMode == MSIM_SUB_MODE_DSDA_ONGOING)
                    ? DSDA_TX_MODE_TX_SHARING
                    : (subMode == MSIM_SUB_MODE_DSDS
                            ? DSDA_TX_MODE_NONE : DSDA_TX_MODE_INVALID_STOCK);
            String formatted = formatMsimSubMode(subMode, txMode);
            return new MsimResolution(subMode, txMode, formatted,
                    false, -1, "fallback_estimate");
        }

        public String describeState() {
            StringBuilder sb = new StringBuilder();
            sb.append(mHasForwarded ? "forwarded" : "fallback")
                    .append("(slot=").append(mLastSlot)
                    .append(", src=").append(mLastSource)
                    .append(", indType=").append(mLastIndicationType)
                    .append(", ts=").append(mLastTimestampMs)
                    .append(", perSlot=[");
            for (int i = 0; i < mSlotSeen.length; i++) {
                if (i > 0) sb.append(", ");
                if (mSlotSeen[i]) {
                    sb.append("slot").append(i).append(':')
                            .append(mSlotSubMode[i]).append(':').append(mSlotTxMode[i]);
                } else {
                    sb.append("slot").append(i).append(":none");
                }
            }
            sb.append("])");
            return sb.toString();
        }
    }
}

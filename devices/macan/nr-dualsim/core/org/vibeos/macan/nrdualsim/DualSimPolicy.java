// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

/**
 * Pure-Java Dual-SIM policy reproducing stock {@code OplusTempDdsSwitcher},
 * {@code SmartTempDdsSwitchController}, {@code DualPsEnableManager},
 * {@code DualPsConfig}, {@code OplusPhoneSwitcherImpl}, and {@code MsimSubModeManager}.
 */
public final class DualSimPolicy {
    private DualSimPolicy() {}

    // Stock MsimSubModeManager enums
    public static final int MSIM_SUB_MODE_DSDS = 0;
    public static final int MSIM_SUB_MODE_DSDA = 1;
    public static final int MSIM_SUB_MODE_DSDA_ONGOING = 2;
    public static final int MSIM_SUB_MODE_INVALID = -1;

    public static final int DSDA_TX_MODE_NONE = 0;
    public static final int DSDA_TX_MODE_TX_FULL = 1;
    public static final int DSDA_TX_MODE_TX_SHARING = 2;
    public static final int DSDA_TX_MODE_TX_FASTSTREAM_GAIN = 3;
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

    /** Derives MsimSubMode without calling ISubsysRadio.setCallback() (owned by VibeOSRfExposure). */
    public static int deriveMsimSubMode(int activeSubCount, boolean dualDataCapable,
            boolean concurrentVoiceAndDataSupported, boolean dualDataActiveNow) {
        if (activeSubCount < 2) {
            return MSIM_SUB_MODE_INVALID;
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
     * {@code oplus.radio.msim_sub_dsda_tx_mode} and {@code oplus.radio.global_msim_sub_dsda_tx_mode}.
     */
    public static String formatMsimSubMode(int msimSubMode, int dsdaTxMode) {
        return "MsimSubMode:" + msimSubModeName(msimSubMode)
                + ";DsdaTxMode:" + dsdaTxModeName(dsdaTxMode);
    }

    public static String msimSubModeName(int mode) {
        switch (mode) {
            case MSIM_SUB_MODE_DSDS: return "DSDS";
            case MSIM_SUB_MODE_DSDA: return "DSDA";
            case MSIM_SUB_MODE_DSDA_ONGOING: return "DSDA ONGOING";
            default: return "INVALID";
        }
    }

    public static String dsdaTxModeName(int txMode) {
        switch (txMode) {
            case DSDA_TX_MODE_NONE: return "NONE";
            case DSDA_TX_MODE_TX_FULL: return "TX_FULL";
            case DSDA_TX_MODE_TX_SHARING: return "TX_SHARING";
            case DSDA_TX_MODE_TX_FASTSTREAM_GAIN: return "TX_FASTSTREAM_GAIN";
            default: return "INVALID";
        }
    }
}

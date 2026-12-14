/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.carrierconfig.stock;

import java.util.ArrayList;
import java.util.List;

/**
 * The last step: the Oplus voice keys, as AOSP keys.
 *
 * <p>On stock, TeleService reads the Oplus keys when a SIM loads and writes the user settings
 * through ImsManager, unless the user has changed them (SIMS_BasePlatform.setImsConfig,
 * SIMS_VowifiDemand): VoLTE on to {@code volte_status==1}, Wi-Fi calling on to {@code
 * vowifi_status==1}, the Wi-Fi calling modes to {@code vowifi_preferred_mode} and {@code
 * vowifi_roaming_preferred_mode}. Its own UI shows the VoLTE switch for {@code volte_visible==1}
 * and the VoNR switch for {@code vo5g_visible==1}. AOSP has no such step: without a user
 * setting, ImsManager uses the carrier-config defaults. So each default is set to the value
 * stock's ImsManager ends up reporting after TeleService's write, and where ImsManager ignores
 * the written setting (VoLTE not editable or hidden, a Wi-Fi calling mode not editable) the
 * bundle's own value stays, as it does on stock. The Oplus keys stay in the bundle.
 */
public final class OplusVoiceKeys {
    static final String EDITABLE_ENHANCED_4G = "editable_enhanced_4g_lte_bool";
    static final String HIDE_ENHANCED_4G = "hide_enhanced_4g_lte_bool";
    static final String ENHANCED_4G_ON_BY_DEFAULT = "enhanced_4g_lte_on_by_default_bool";
    static final String WFC_ENABLED_DEFAULT = "carrier_default_wfc_ims_enabled_bool";
    static final String EDITABLE_WFC_MODE = "editable_wfc_mode_bool";
    static final String WFC_MODE_DEFAULT = "carrier_default_wfc_ims_mode_int";
    static final String EDITABLE_WFC_ROAMING_MODE = "editable_wfc_roaming_mode_bool";
    static final String USE_HOME_MODE_IN_ROAMING =
            "use_wfc_home_network_mode_in_roaming_network_bool";
    static final String WFC_ROAMING_MODE_DEFAULT = "carrier_default_wfc_ims_roaming_mode_int";
    static final String VONR_SETTING_VISIBILITY = "vonr_setting_visibility_bool";

    private OplusVoiceKeys() {}

    /** Applies the translation to a SIM's bundle; returns notes for the log. */
    public static List<String> apply(Config c) {
        List<String> notes = new ArrayList<>();
        // Read everything first: ImsManager decides with the bundle stock has.
        // (CarrierConfigManager defaults, the same on stock and AOSP.)
        boolean volteUneditable = !c.getBoolean(EDITABLE_ENHANCED_4G, true)
                || c.getBoolean(HIDE_ENHANCED_4G, false);
        boolean wfcModeEditable = c.getBoolean(EDITABLE_WFC_MODE, true);
        boolean wfcRoamingModeEditable = !c.getBoolean(USE_HOME_MODE_IN_ROAMING, false)
                && c.getBoolean(EDITABLE_WFC_ROAMING_MODE, false);
        // The defaults stock TeleService reads them with (n5.b.B).
        int volteStatus = c.getInt("volte_status", 1);
        int volteVisible = c.getInt("volte_visible", 1);
        int vowifiStatus = c.getInt("vowifi_status", 1);
        int wfcMode = c.getInt("vowifi_preferred_mode", 2);
        int wfcRoamingMode = c.getInt("vowifi_roaming_preferred_mode", 2);
        int vo5gVisible = c.getInt("vo5g_visible", 1);

        if (!volteUneditable) {
            c.putBoolean(ENHANCED_4G_ON_BY_DEFAULT, volteStatus == 1);
        }
        if (volteVisible == 0) {
            c.putBoolean(HIDE_ENHANCED_4G, true);
        }
        c.putBoolean(WFC_ENABLED_DEFAULT, vowifiStatus == 1);
        if (wfcModeEditable) {
            putWfcMode(c, WFC_MODE_DEFAULT, "vowifi_preferred_mode", wfcMode, notes);
        }
        if (wfcRoamingModeEditable) {
            putWfcMode(c, WFC_ROAMING_MODE_DEFAULT, "vowifi_roaming_preferred_mode",
                    wfcRoamingMode, notes);
        }
        if (vo5gVisible != 1) {
            c.putBoolean(VONR_SETTING_VISIBILITY, false);
        }
        return notes;
    }

    /**
     * ImsMmTelManager's modes are 0 (Wi-Fi only), 1 (cellular preferred) and 2 (Wi-Fi
     * preferred). Stock also uses 10, CAF's ImsConfig.WfcModeFeatureValueConstants.IMS_PREFERRED,
     * which AOSP's framework and Settings do not know; for it the AOSP key keeps its value.
     */
    private static void putWfcMode(Config c, String key, String oplusKey, int mode,
            List<String> notes) {
        if (mode >= 0 && mode <= 2) {
            c.putInt(key, mode);
        } else {
            notes.add(oplusKey + "=" + mode + " is not an AOSP Wi-Fi calling mode; " + key
                    + " stays " + (c.containsKey(key) ? c.getInt(key, 2) + "" : "unset (2)"));
        }
    }
}

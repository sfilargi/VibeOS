// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

/**
 * Frozen vendor/ODM AIDL HAL contracts and stock OxygenOS settings/config keys for
 * W1.13 (5G/NR) and W1.14 (Dual-SIM) on OnePlus 15R (CPH2771_17.0.1.200EX01 / macan).
 *
 * <p>Every service name, AIDL descriptor, version, SHA-1 hash, and transaction code is
 * verified against stock VINTF manifests and vendor/odm stable-AIDL NDK libraries.
 */
public final class NrDualSimContract {
    private NrDualSimContract() {}

    public static final int SLOT_COUNT = 2;

    // -------------------------------------------------------------------------
    // 1. vendor.oplus.hardware.radio.IOplusRadio (qcrilNrd / libqcrilNr.so)
    //    ServiceManager instance uses "IRadioStable", while the AIDL descriptor
    //    is "IOplusRadio".
    // -------------------------------------------------------------------------
    public static final String OPLUS_RADIO_SERVICE_PREFIX =
            "vendor.oplus.hardware.radio.IRadioStable/OplusRadio";
    public static final String OPLUS_RADIO_DESCRIPTOR =
            "vendor.oplus.hardware.radio.IOplusRadio";
    public static final String OPLUS_RADIO_RESPONSE_DESCRIPTOR =
            "vendor.oplus.hardware.radio.IOplusRadioResponse";
    public static final String OPLUS_RADIO_INDICATION_DESCRIPTOR =
            "vendor.oplus.hardware.radio.IOplusRadioIndication";
    public static final int OPLUS_RADIO_VERSION = 4;
    public static final String OPLUS_RADIO_HASH =
            "b7cf8b22189136b5b3c941619ea32666a1c1139d";

    public static final int OPLUS_RADIO_TX_SET_NR_MODE = 1;           // oneway
    public static final int OPLUS_RADIO_TX_GET_NR_MODE = 2;           // oneway
    public static final int OPLUS_RADIO_TX_SET_VONR_ENABLED = 4;      // oneway
    public static final int OPLUS_RADIO_TX_GET_VONR_ENABLED = 5;      // oneway
    public static final int OPLUS_RADIO_TX_SET_CALLBACK = 17;         // two-way

    public static final int OPLUS_RADIO_RESP_SET_NR_MODE = 2;
    public static final int OPLUS_RADIO_RESP_GET_NR_MODE = 3;
    public static final int OPLUS_RADIO_RESP_SET_VONR_ENABLED = 5;
    public static final int OPLUS_RADIO_RESP_GET_VONR_ENABLED = 6;

    // -------------------------------------------------------------------------
    // 2. vendor.qti.hardware.radio.qtiradio.IQtiRadio (qcrilNrd)
    //    ServiceManager instance uses "IQtiRadioStable/slot{1,2}", while the
    //    AIDL descriptor is "IQtiRadio".
    // -------------------------------------------------------------------------
    public static final String QTI_RADIO_SERVICE_PREFIX =
            "vendor.qti.hardware.radio.qtiradio.IQtiRadioStable/slot";
    public static final String QTI_RADIO_DESCRIPTOR =
            "vendor.qti.hardware.radio.qtiradio.IQtiRadio";
    public static final String QTI_RADIO_RESPONSE_DESCRIPTOR =
            "vendor.qti.hardware.radio.qtiradio.IQtiRadioResponse";
    public static final String QTI_RADIO_INDICATION_DESCRIPTOR =
            "vendor.qti.hardware.radio.qtiradio.IQtiRadioIndication";
    public static final int QTI_RADIO_VERSION = 16;
    public static final String QTI_RADIO_HASH =
            "c9d8c21a9b0ef8f3e599fe63f7d074564a2b5dbc";

    public static final int QTI_RADIO_TX_SET_CALLBACKS = 1;           // oneway
    public static final int QTI_RADIO_TX_QUERY_NR_ICON_TYPE = 2;      // oneway
    public static final int QTI_RADIO_TX_ENABLE_ENDC = 3;             // oneway
    public static final int QTI_RADIO_TX_QUERY_ENDC_STATUS = 4;       // oneway
    public static final int QTI_RADIO_TX_SET_NR_CONFIG = 6;           // oneway
    public static final int QTI_RADIO_TX_QUERY_NR_CONFIG = 7;         // oneway
    public static final int QTI_RADIO_TX_GET_DDS_SWITCH_CAP = 12;     // oneway
    public static final int QTI_RADIO_TX_SEND_DATA_DURING_CALL = 13;  // oneway

    public static final int QTI_RADIO_RESP_ON_NR_ICON_TYPE = 1;
    public static final int QTI_RADIO_RESP_ON_ENABLE_ENDC = 2;
    public static final int QTI_RADIO_RESP_ON_ENDC_STATUS = 3;
    public static final int QTI_RADIO_RESP_GET_DDS_SWITCH_CAP = 10;
    public static final int QTI_RADIO_RESP_SEND_DATA_DURING_CALL = 11;
    public static final int QTI_RADIO_RESP_ON_NR_ICON = 20;

    public static final int QTI_RADIO_IND_ON_NR_ICON_TYPE_CHANGE = 1;
    public static final int QTI_RADIO_IND_ON_NR_CONFIG_CHANGE = 2;
    public static final int QTI_RADIO_IND_ON_DDS_SWITCH_CRITERIA = 5;
    public static final int QTI_RADIO_IND_ON_DDS_SWITCH_REC = 6;
    public static final int QTI_RADIO_IND_ON_NR_ICON_CHANGE = 14;

    // -------------------------------------------------------------------------
    // 3. vendor.qti.hardware.radio.qtiradioconfig.IQtiRadioConfig (qcrilNrd)
    // -------------------------------------------------------------------------
    public static final String QTI_RADIO_CONFIG_SERVICE =
            "vendor.qti.hardware.radio.qtiradioconfig.IQtiRadioConfig/default";
    public static final String QTI_RADIO_CONFIG_DESCRIPTOR =
            "vendor.qti.hardware.radio.qtiradioconfig.IQtiRadioConfig";
    public static final String QTI_RADIO_CONFIG_RESPONSE_DESCRIPTOR =
            "vendor.qti.hardware.radio.qtiradioconfig.IQtiRadioConfigResponse";
    public static final String QTI_RADIO_CONFIG_INDICATION_DESCRIPTOR =
            "vendor.qti.hardware.radio.qtiradioconfig.IQtiRadioConfigIndication";
    public static final int QTI_RADIO_CONFIG_VERSION = 6;
    public static final String QTI_RADIO_CONFIG_HASH =
            "bb8bdca338476ec540f6c76078e96bc4b8e065b9";

    public static final int QTI_CFG_TX_SET_CALLBACKS = 1;             // oneway
    public static final int QTI_CFG_TX_GET_DUAL_DATA_CAP = 6;         // oneway
    public static final int QTI_CFG_TX_SET_DUAL_DATA_PREF = 7;        // oneway
    public static final int QTI_CFG_TX_GET_DDS_SWITCH_CAP = 9;        // oneway
    public static final int QTI_CFG_TX_SEND_DATA_DURING_CALL = 10;    // oneway
    public static final int QTI_CFG_TX_IS_FEATURE_SUPPORTED = 11;     // two-way

    public static final int QTI_CFG_RESP_GET_DUAL_DATA_CAP = 5;
    public static final int QTI_CFG_RESP_SET_DUAL_DATA_PREF = 6;
    public static final int QTI_CFG_RESP_GET_DDS_SWITCH_CAP = 8;
    public static final int QTI_CFG_RESP_SEND_DATA_DURING_CALL = 9;

    public static final int QTI_CFG_IND_ON_DUAL_DATA_CAP_CHANGED = 2;
    public static final int QTI_CFG_IND_ON_DUAL_DATA_REC = 3;
    public static final int QTI_CFG_IND_ON_DDS_SWITCH_CAP_CHANGED = 5;
    public static final int QTI_CFG_IND_ON_DDS_SWITCH_CRITERIA = 6;
    public static final int QTI_CFG_IND_ON_DDS_SWITCH_REC = 7;

    // -------------------------------------------------------------------------
    // Stock Settings.System keys
    // -------------------------------------------------------------------------
    public static final String SYS_USER_NR_MODE = "user_nr_mode";
    public static final String SYS_USER_NR_MODE_SUB = "user_nr_mode_sub";
    public static final String SYS_USER_AUTO_MODE = "user_auto_mode";
    public static final String SYS_SUB_SLOT_SUPPORT_SA = "sub_slot_support_sa";
    public static final String SYS_VONR_SWITCH_CHANGE_PREFIX = "vonr_switch_change_slot_";
    public static final String SYS_VONR_TIMESTAMP_PREFIX = "vonr_timestamp_subid";
    public static final String SYS_SMART5G_SWITCH = "oplus.radio.smart5g_switch";
    public static final String SYS_UI_DDS_SWITCH_FEATURE = "UI_DDS_SWITCH_FEATURE";
    public static final String SYS_DATA_SERVICE_ENABLED = "oplus.radio.data_service_enabled";
    public static final String SYS_DUAL_PS_CONFIG = "oplus.radio.dual_ps_config";
    public static final String SYS_MSIM_SUB_DSDA_TX_MODE = "oplus.radio.msim_sub_dsda_tx_mode";

    // -------------------------------------------------------------------------
    // Stock Settings.Global keys (+ VibeOS gated NR icon override bridge)
    // -------------------------------------------------------------------------
    public static final String GLOBAL_OPLUS_VONR_SETTING_PREFIX = "oplus_vonr_switch_setting";
    public static final String GLOBAL_NR_ICON = "nr_icon";
    public static final String GLOBAL_ENABLE_TEMP_DDS = "enable_temp_dds";
    public static final String GLOBAL_DUAL_DATA_PREFERENCE = "dual_data_preference";
    public static final String GLOBAL_MSIM_SUB_DSDA_TX_MODE =
            "oplus.radio.global_msim_sub_dsda_tx_mode";

    // -------------------------------------------------------------------------
    // Transient MODIFY_PHONE_STATE-gated IPC with com.android.phone
    // (DisplayInfoController) for per-slot 5G NR icon overrides (never persisted)
    // -------------------------------------------------------------------------
    public static final String TELEPHONY_PHONE_PACKAGE = "com.android.phone";
    public static final String ACTION_NR_ICON_OVERRIDE =
            "org.vibeos.telephony.action.NR_ICON_OVERRIDE";
    public static final String ACTION_REQUEST_NR_ICON_OVERRIDE =
            "org.vibeos.telephony.action.REQUEST_NR_ICON_OVERRIDE";
    public static final String EXTRA_NR_ICON_OVERRIDE = "nr_icon_override";
    public static final String EXTRA_CLIENT_TOKEN = "client_token";

    // -------------------------------------------------------------------------
    // Standard AOSP SubscriptionManager property
    // -------------------------------------------------------------------------
    public static final String SUB_PROP_NR_ADVANCED_CALLING = "nr_advanced_calling_enabled";

    // -------------------------------------------------------------------------
    // Stock CarrierConfig keys (already merged by devices/macan/carrierconfig)
    // -------------------------------------------------------------------------
    public static final String CC_AUTO_NR_MODE = "carrier_oplus_auto_nr_mode";
    public static final String CC_AUTO_NR_MODE_SUB = "carrier_oplus_auto_nr_mode_sub";
    public static final String CC_WFC_DISABLE_SA = "oplus_carrier_wfc_disable_sa";
    public static final String CC_VONR_ENABLED = "vonr_enabled_bool";
    public static final String CC_VONR_SETTING_VISIBILITY = "vonr_setting_visibility_bool";
    public static final String CC_SMART5G_STATUS = "smart5g_status";
    public static final String CC_SMART5G_VISIBLE = "smart5g_visible";
    public static final String CC_CUSTOMIZED_NRICON_CONFIG = "carrier_customized_nricon_config";
    public static final String CC_NOT_SUPPORT_OPT_NR_ICON =
            "carrier_not_support_optimized_nr_icon";
    public static final String CC_SMOOTH_DELAY_DISABLED =
            "carrier_config_smooth_delay_disabled";
    public static final String CC_CELL_MEMORY_DISABLED =
            "carrier_config_cell_memory_disabled";
    public static final String CC_ICON_NRAD_5GUC = "icon_nrad_5guc";
    public static final String CC_ICON_NRAD_5GUW = "icon_nrad_5guw";
    public static final String CC_ICON_NRAD_5GPLUS = "icon_nrad_5gplus";
    public static final String CC_ICON_LTEAD_5GE = "icon_ltead_5ge";

    // -------------------------------------------------------------------------
    // System properties
    // -------------------------------------------------------------------------
    public static final String PROP_SUB_SLOT_SUPPORT_SA = "ro.oplus.radio.sub_slot_support_sa";
    public static final String PROP_VONR_STATUS = "ro.oplus.radio.vonr_status";
    public static final String PROP_5GE_TYPE = "ro.oplus.radio.5ge_type";
    public static final String PROP_VENDOR_MSIM_DSDA_TX_MODE =
            "vendor.oplus.radio.msim_sub_dsda_tx_mode";
    public static final String PROP_OPLUS_NR_ICON_GATE = "ro.vibeos.telephony.oplus_nr_icon";

    // -------------------------------------------------------------------------
    // Protected IPC with VibeOSRfExposure for modem DSDA / MSIM sub-mode
    // -------------------------------------------------------------------------
    public static final String RF_EXPOSURE_PACKAGE = "org.vibeos.rfexposure";
    public static final String PERMISSION_MSIM_SUB_MODE =
            "org.vibeos.rfexposure.permission.MSIM_SUB_MODE";
    public static final String ACTION_MSIM_SUB_MODE_CHANGED =
            "org.vibeos.rfexposure.action.MSIM_SUB_MODE_CHANGED";
    public static final String ACTION_REQUEST_MSIM_SUB_MODE =
            "org.vibeos.rfexposure.action.REQUEST_MSIM_SUB_MODE";
    public static final String EXTRA_SLOT = "slot";
    public static final String EXTRA_MSIM_SUB_MODE = "msim_sub_mode";
    public static final String EXTRA_DSDA_TX_MODE = "dsda_tx_mode";
    public static final String EXTRA_INDICATION_TYPE = "indication_type";
    public static final String EXTRA_SOURCE = "source";
    public static final String EXTRA_TIMESTAMP_MS = "timestamp_ms";
    public static final String EXTRA_REFRESH = "refresh";

    public static String oplusRadioService(int slotId) {
        return OPLUS_RADIO_SERVICE_PREFIX + slotId;
    }

    public static String qtiRadioService(int slotId) {
        return QTI_RADIO_SERVICE_PREFIX + (slotId + 1);
    }

    public static String smart5gKeyForSub(int subId) {
        return SYS_SMART5G_SWITCH + subId;
    }

    public static String vonrSettingKeyForSub(int subId) {
        return GLOBAL_OPLUS_VONR_SETTING_PREFIX + subId;
    }

    public static String vonrChangeKeyForSlot(int slotId) {
        return SYS_VONR_SWITCH_CHANGE_PREFIX + slotId;
    }

    public static String vonrTimestampKeyForSub(int subId) {
        return SYS_VONR_TIMESTAMP_PREFIX + subId;
    }

    /**
     * Validates the length prefix of a VINTF-stable AIDL typed parcelable against the
     * remaining parcel payload so malformed vendor parcels cannot seek past the buffer.
     */
    public static boolean isValidParcelableSize(int startPos, int size, int dataSize) {
        return startPos >= 0 && dataSize >= startPos && size >= 4 && size <= dataSize - startPos;
    }
}

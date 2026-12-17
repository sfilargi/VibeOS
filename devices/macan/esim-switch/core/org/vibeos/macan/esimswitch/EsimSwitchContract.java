// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.esimswitch;

/**
 * Frozen AIDL HAL contracts, property names, Settings keys, and timing constants
 * verified from stock CPH2771_17.0.1.200EX01 (odm/lib64/vendor.oplus.hardware.esim-V1-ndk.so,
 * odm/bin/hw/vendor.oplus.hardware.esim@1.0-service, oplus-telephony-common.jar,
 * vendor-subsystem-service.jar, and TeleService.apk).
 */
public final class EsimSwitchContract {
    private EsimSwitchContract() {}

    /** GPIO hardware states for physical slot 1 (muxed between physical SIM 2 and SN220U eUICC). */
    public static final int GPIO_UNKNOWN = -1;
    public static final int GPIO_PSIM2 = 0;
    public static final int GPIO_ESIM = 1;

    /** Stock Settings.System key written by OplusEsimController and observed by TeleService. */
    public static final String SETTING_ESIM_SWITCH_STATUS = "esim_switch_status";

    /** Stock public property set by vendor.oplus.hardware.esim@1.0-service ("2" on dual-mux macan). */
    public static final String PROP_ESIM_SUPPORT = "ro.vendor.oplus.esim.support";

    /** Stock oem-radio.prop feature mode ("2" = dual-SIM muxed slot 1, "1" = single-SIM eSIM only). */
    public static final String PROP_ESIM_FEATURE = "ro.vendor.oplus.radio.esim.feature";

    /** Stock optional property overriding the SN220U OMAPI SEService connect timeout (ms). */
    public static final String PROP_SE_CONNECT_TIMEOUT = "ro.oplus.radio.esim.se.service.connect.timeout";

    /** OMAPI reader name used by OplusEsimController.openChannel() to wake NXP SN220U from DPD. */
    public static final String OMAPI_ESE_READER = "eSE1";

    /** Default SN220U OMAPI SEService connect timeout (OplusEsimController:319). */
    public static final long DEFAULT_SE_CONNECT_TIMEOUT_MS = 3000L;

    /** Master switch click debounce (EsimSettingsActivity:750). */
    public static final long CLICK_DEBOUNCE_MS = 500L;

    /** Delay around UIM power cycling when setUimPower fallback is used (OplusEsimController:854,875). */
    public static final long UIM_POWER_DELAY_MS = 200L;

    /** Polling interval and timeout after disabling eSIM to let SIM 2 enumerate (EsimTaskImpl:1018). */
    public static final long SIM2_POLL_INTERVAL_MS = 500L;
    public static final long SIM2_WAIT_TIMEOUT_MS = 5000L;

    /** Boot reconciliation delay after boot completed (OplusEsimController:317). */
    public static final long BOOT_RECONCILE_DELAY_MS = 5000L;

    /** Timeout waiting for EuiccManager.switchToSubscription(-1) when disabling an active eSIM.
     *  Exceeds OpenEuiccService's 30 s launchProfileSwitchTask timeout so hardware is never cut
     *  out from under an in-flight ES10c DisableProfile transaction. */
    public static final long PROFILE_DISABLE_TIMEOUT_MS = 35000L;

    /** Bounded partial wake-lock timeouts for in-flight switches and boot reconciliation. */
    public static final long SWITCH_WAKELOCK_TIMEOUT_MS = 60000L;
    public static final long BOOT_RECONCILE_WAKELOCK_TIMEOUT_MS = 20000L;

    /** Frozen vendor.oplus.hardware.esim.IOplusEsim AIDL V1 contract. */
    public static final class IOplusEsim {
        private IOplusEsim() {}

        public static final String DESCRIPTOR = "vendor.oplus.hardware.esim.IOplusEsim";
        public static final String INSTANCE = "default";
        public static final int VERSION = 1;
        public static final String HASH = "25f581889ad232f1a3732488f67a91515d2f7aa0";

        public static final int TX_GET_ESIM_GPIO = 1;
        public static final int TX_INIT_ESIM_GPIO = 2;
        public static final int TX_SET_ESIM_GPIO = 3;
        public static final int TX_SET_HOTSWAP = 4;
        public static final int TX_SET_UIM_POWER = 5;
    }

    /** Frozen vendor.oplus.hardware.subsys_interface.subsys_radio.ISubsysRadio AIDL V2 contract. */
    public static final class ISubsysRadio {
        private ISubsysRadio() {}

        public static final String DESCRIPTOR =
                "vendor.oplus.hardware.subsys_interface.subsys_radio.ISubsysRadio";
        public static final String INSTANCE = "slot1";
        public static final int VERSION = 2;
        public static final String HASH = "507c5696808c6f2221968dbf619c00cc1ea5c1af";

        /** oneway void setEsimStatus(int serial, int status) */
        public static final int TX_SET_ESIM_STATUS = 262;
    }

    /**
     * Frozen vendor.oplus.hardware.radio.IOplusRadio AIDL V4 contract (qcrilNrd).
     * Stock OplusEsimController.EventHandler (case 1000) falls back to
     * IOplusRadio.setModemEsimStatus (QMI OEM 0x73) if ISubsysRadio fails.
     */
    public static final class IOplusRadio {
        private IOplusRadio() {}

        public static final String SERVICE_NAME =
                "vendor.oplus.hardware.radio.IRadioStable/OplusRadio0";
        public static final String DESCRIPTOR = "vendor.oplus.hardware.radio.IOplusRadio";
        public static final int VERSION = 4;
        public static final String HASH = "b7cf8b22189136b5b3c941619ea32666a1c1139d";

        /** oneway void setModemEsimStatus(int serial, boolean status) */
        public static final int TX_SET_MODEM_ESIM_STATUS = 16;
    }
}

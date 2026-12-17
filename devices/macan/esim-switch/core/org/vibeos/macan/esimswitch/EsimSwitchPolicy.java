// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.esimswitch;

import java.util.Collection;
import java.util.List;

/**
 * Pure-Java state, gating, confirmation-dialog selection, and switch orchestration
 * matching stock OxygenOS TeleService (EsimSettingsActivity / EsimSettingsControl /
 * EsimTaskImpl) and OplusEsimController.
 */
public final class EsimSwitchPolicy {
    private EsimSwitchPolicy() {}

    public enum GuardResult {
        ALLOWED,
        BLOCKED_NOT_SYSTEM_USER,
        BLOCKED_FAST_CLICK,
        BLOCKED_IN_CALL,
        BLOCKED_AIRPLANE_MODE,
        BLOCKED_BUSY,
        NO_OP_ALREADY_IN_STATE,
    }

    public enum EnableDialogVariant {
        /** Physical SIM 2 present and slot 1 empty: warn SIM 2 unavailable + suggest moving to slot 1. */
        MIGRATION_TIP,
        /** Default enable confirmation: warn any SIM card in slot 2 will be unavailable. */
        SIM2_UNAVAILABLE,
    }

    public enum SwitchResult {
        SUCCESS,
        INVALID_TARGET,
        BLOCKED_BUSY,
        BLOCKED_IN_CALL,
        BLOCKED_AIRPLANE_MODE,
        FAILED_DISABLE_PROFILE,
        FAILED_SE_WAKE,
        FAILED_MODEM_NOTIFY,
        FAILED_HAL_GPIO,
        FAILED_SLOT_MAPPING,
        FAILED_FOREGROUND_SERVICE,
    }

    public static final class ActiveProfile {
        public final int subscriptionId;
        public final int portIndex;

        public ActiveProfile(int subscriptionId, int portIndex) {
            this.subscriptionId = subscriptionId;
            this.portIndex = portIndex;
        }
    }

    /** Platform/HAL operations injected for runtime use and deterministic host tests. */
    public interface SwitchOps {
        int getEsimGpio();
        int setEsimGpio(int value);
        boolean notifyModemEsimStatus(int value);
        boolean openEseWakeChannel();
        void closeEseWakeChannel();
        Collection<SlotMappingSpec.Entry> getSimSlotMapping();
        boolean setSimSlotMapping(List<SlotMappingSpec.Entry> mapping);
        List<ActiveProfile> getActiveEmbeddedSubscriptions();
        boolean disableEmbeddedSubscription(int subscriptionId, int portIndex);
        boolean isPhysicalSim2Ready();
        int readSwitchStatusSetting();
        void writeSwitchStatusSetting(int value);
        void sleepMs(long millis);
    }

    /**
     * True on dual-SIM muxed hardware where stock exposes the eSIM master switch:
     * ro.vendor.oplus.esim.support == "2", ro.vendor.oplus.radio.esim.feature != 1, phoneCount >= 2.
     */
    public static boolean isSwitchSupported(String esimSupportProp, int esimFeatureProp,
            int phoneCount) {
        return "2".equals(esimSupportProp) && esimFeatureProp != 1 && phoneCount >= 2;
    }

    /** Resolves current eSIM mode: prefers live HAL GPIO, falls back to persisted Setting, then 1 (stock default). */
    public static int resolveCurrentGpio(int halGpio, int settingStatus) {
        if (halGpio == EsimSwitchContract.GPIO_PSIM2 || halGpio == EsimSwitchContract.GPIO_ESIM) {
            return halGpio;
        }
        if (settingStatus == EsimSwitchContract.GPIO_PSIM2
                || settingStatus == EsimSwitchContract.GPIO_ESIM) {
            return settingStatus;
        }
        return EsimSwitchContract.GPIO_ESIM;
    }

    /**
     * Pre-switch guard matching stock EsimSettingsActivity:
     * system user -> debounce (500 ms) -> busy -> in-call -> airplane mode -> already in state.
     */
    public static GuardResult checkCanSwitch(boolean isSystemUser, boolean isInCall,
            boolean isAirplaneMode, boolean isBusy, long nowMs, long lastClickMs,
            int currentGpio, int targetGpio) {
        if (!isSystemUser) {
            return GuardResult.BLOCKED_NOT_SYSTEM_USER;
        }
        if (lastClickMs > 0 && Math.abs(nowMs - lastClickMs) <= EsimSwitchContract.CLICK_DEBOUNCE_MS) {
            return GuardResult.BLOCKED_FAST_CLICK;
        }
        if (isBusy) {
            return GuardResult.BLOCKED_BUSY;
        }
        if (isInCall) {
            return GuardResult.BLOCKED_IN_CALL;
        }
        if (isAirplaneMode) {
            return GuardResult.BLOCKED_AIRPLANE_MODE;
        }
        if (currentGpio == targetGpio) {
            return GuardResult.NO_OP_ALREADY_IN_STATE;
        }
        return GuardResult.ALLOWED;
    }

    /** Selects the exact stock enable confirmation message (EsimSettingsActivity:795-807). */
    public static EnableDialogVariant chooseEnableDialog(boolean slot1PsimPresent,
            boolean slot2PsimPresent) {
        if (slot2PsimPresent && !slot1PsimPresent) {
            return EnableDialogVariant.MIGRATION_TIP;
        }
        return EnableDialogVariant.SIM2_UNAVAILABLE;
    }

    /**
     * Re-validates transient runtime guards on the worker thread right before executing a switch
     * (catches call start or Airplane mode toggle while a confirmation dialog was open).
     *
     * @return {@link SwitchResult#BLOCKED_IN_CALL}, {@link SwitchResult#BLOCKED_AIRPLANE_MODE},
     *         or {@code null} if the switch may proceed.
     */
    public static SwitchResult checkPreExecuteGuards(boolean isInCall, boolean isAirplaneMode) {
        if (isInCall) {
            return SwitchResult.BLOCKED_IN_CALL;
        }
        if (isAirplaneMode) {
            return SwitchResult.BLOCKED_AIRPLANE_MODE;
        }
        return null;
    }

    /**
     * Executes the end-to-end switch sequence matching stock EsimTaskImpl +
     * OplusEsimController.normalChangeEsimStatusFlow() on macan (SN220U + support_set_simtype).
     *
     * Never switches GPIO or modem SIM type out from under an active eSIM profile, and rolls back
     * GPIO + modem status on any HAL or slot-mapping failure so hardware and modem stay in sync.
     */
    public static SwitchResult executeSwitch(int targetGpio, SwitchOps ops) {
        if (targetGpio != EsimSwitchContract.GPIO_PSIM2
                && targetGpio != EsimSwitchContract.GPIO_ESIM) {
            return SwitchResult.INVALID_TARGET;
        }

        int currentGpio = ops.getEsimGpio();
        if (currentGpio != EsimSwitchContract.GPIO_PSIM2
                && currentGpio != EsimSwitchContract.GPIO_ESIM) {
            return SwitchResult.FAILED_HAL_GPIO;
        }

        if (currentGpio == targetGpio) {
            // Hardware already matches; reconcile modem slot mapping if needed and sync setting.
            Collection<SlotMappingSpec.Entry> currentMapping = ops.getSimSlotMapping();
            if (!SlotMappingSpec.isConsistentWithGpio(currentMapping, targetGpio)) {
                if (!ops.setSimSlotMapping(SlotMappingSpec.forGpio(targetGpio))) {
                    return SwitchResult.FAILED_SLOT_MAPPING;
                }
            }
            ops.writeSwitchStatusSetting(targetGpio);
            return SwitchResult.SUCCESS;
        }

        // Stock EsimTaskImpl$handleESimMasterSwitchDisable$1: disable active eSIM profiles first.
        // Abort before touching hardware if disabling any active profile fails or times out.
        if (targetGpio == EsimSwitchContract.GPIO_PSIM2) {
            List<ActiveProfile> activeProfiles = ops.getActiveEmbeddedSubscriptions();
            if (activeProfiles != null) {
                for (ActiveProfile profile : activeProfiles) {
                    if (!ops.disableEmbeddedSubscription(profile.subscriptionId, profile.portIndex)) {
                        return SwitchResult.FAILED_DISABLE_PROFILE;
                    }
                }
            }
        }

        // Stock OplusEsimController.normalChangeEsimStatusFlow() for SN220U (mIs220Series=true):
        // wake SN220U out of DPD via OMAPI eSE1 before toggling GPIO and modem SIM type.
        boolean seOpened = ops.openEseWakeChannel();
        if (!seOpened && targetGpio == EsimSwitchContract.GPIO_ESIM) {
            // Stock rolls back i2=0 when openChannel() fails so slot 1 is not stranded on a
            // sleeping SN220U. Refuse switching to eSIM and leave hardware on SIM 2.
            return SwitchResult.FAILED_SE_WAKE;
        }

        try {
            // 1. Stock modem feature notification (ISubsysRadio.setEsimStatus -> IOplusRadio.setModemEsimStatus).
            //    Abort before mutating hardware GPIO if neither modem HAL can be reached.
            if (!ops.notifyModemEsimStatus(targetGpio)) {
                return SwitchResult.FAILED_MODEM_NOTIFY;
            }

            // 2. Drive hardware mux via IOplusEsim.setEsimGpio (also persists property + oplusreserve1).
            int halRet = ops.setEsimGpio(targetGpio);
            if (halRet != targetGpio) {
                ops.notifyModemEsimStatus(currentGpio);
                return SwitchResult.FAILED_HAL_GPIO;
            }

            // 3. Switch modem slot mapping / SIM type (IRadioConfig V4 setSimType via TelephonyManager).
            //    Macan has support_set_simtype=true, where stock never calls setUimPower and UIM
            //    power cycling cannot change QCRIL SIM type. Roll back GPIO + modem status on failure
            //    while the SN220U wake channel is still open.
            if (!ops.setSimSlotMapping(SlotMappingSpec.forGpio(targetGpio))) {
                ops.setEsimGpio(currentGpio);
                ops.notifyModemEsimStatus(currentGpio);
                return SwitchResult.FAILED_SLOT_MAPPING;
            }
        } finally {
            if (seOpened) {
                ops.closeEseWakeChannel();
            }
        }

        // Persist Settings.System.esim_switch_status only after hardware and modem both succeeded.
        ops.writeSwitchStatusSetting(targetGpio);

        // Stock EsimTaskImpl$handleESimMasterSwitchDisable$1$2: wait up to 5 s for SIM 2 to appear.
        if (targetGpio == EsimSwitchContract.GPIO_PSIM2) {
            long waited = 0L;
            while (waited < EsimSwitchContract.SIM2_WAIT_TIMEOUT_MS) {
                if (ops.isPhysicalSim2Ready()) {
                    break;
                }
                ops.sleepMs(EsimSwitchContract.SIM2_POLL_INTERVAL_MS);
                waited += EsimSwitchContract.SIM2_POLL_INTERVAL_MS;
            }
        }

        return SwitchResult.SUCCESS;
    }

    /**
     * Boot-time reconciliation (stock OplusEsimController.checkEsimStateWithModem):
     * trusts the GPIO state restored by vendor.oplus.hardware.esim@1.0-service, syncs
     * Settings.System.esim_switch_status, and realigns modem slot mapping if it disagrees.
     *
     * @return true if modem slot mapping had to be re-applied.
     */
    public static boolean reconcileAtBoot(SwitchOps ops) {
        int gpio = ops.getEsimGpio();
        if (gpio != EsimSwitchContract.GPIO_PSIM2 && gpio != EsimSwitchContract.GPIO_ESIM) {
            return false;
        }
        if (ops.readSwitchStatusSetting() != gpio) {
            ops.writeSwitchStatusSetting(gpio);
        }
        Collection<SlotMappingSpec.Entry> mapping = ops.getSimSlotMapping();
        if (!SlotMappingSpec.isConsistentWithGpio(mapping, gpio)) {
            return ops.setSimSlotMapping(SlotMappingSpec.forGpio(gpio));
        }
        return false;
    }
}

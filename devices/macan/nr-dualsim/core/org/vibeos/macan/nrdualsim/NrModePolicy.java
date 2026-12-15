// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

/**
 * Pure-Java SA/NSA 5G NR mode policy reproducing stock {@code OplusNrModeUpdater},
 * {@code OplusWfcNrModeController}, and {@code OplusRilInterfaceManager}.
 */
public final class NrModePolicy {
    private NrModePolicy() {}

    public static final int MODE_UNSET = -1;
    public static final int MODE_NSA_PRE = 0;
    public static final int MODE_NSA_ONLY = 1;
    public static final int MODE_SA_ONLY = 2;
    public static final int MODE_SA_PRE = 3;
    public static final int MODE_AUTO = 4;

    public static final int AUTO_MODE_ON = 1;
    public static final int AUTO_MODE_OFF = -1;

    public static final class SlotInput {
        public final boolean isDdsSlot;
        public final int userAutoMode;
        public final int userNrMode;
        public final int userNrModeSub;
        public final boolean subSlotSupportSa;
        public final int carrierAutoNrMode;
        public final int carrierAutoNrModeSub;
        public final boolean wfcDisableSa;
        public final boolean imsRegisteredOverWifi;
        public final boolean anySlotInCall;

        public SlotInput(
                boolean isDdsSlot,
                int userAutoMode,
                int userNrMode,
                int userNrModeSub,
                boolean subSlotSupportSa,
                int carrierAutoNrMode,
                int carrierAutoNrModeSub,
                boolean wfcDisableSa,
                boolean imsRegisteredOverWifi,
                boolean anySlotInCall) {
            this.isDdsSlot = isDdsSlot;
            this.userAutoMode = userAutoMode;
            this.userNrMode = userNrMode;
            this.userNrModeSub = userNrModeSub;
            this.subSlotSupportSa = subSlotSupportSa;
            this.carrierAutoNrMode = carrierAutoNrMode;
            this.carrierAutoNrModeSub = carrierAutoNrModeSub;
            this.wfcDisableSa = wfcDisableSa;
            this.imsRegisteredOverWifi = imsRegisteredOverWifi;
            this.anySlotInCall = anySlotInCall;
        }
    }

    public static final class Decision {
        /** Logical mode in {0, 1, 2, 3}. */
        public final int logicalMode;
        /** Mode to send to IOplusRadio.setNrMode after QCOM 0->3 mapping. */
        public final int halMode;
        /** True when a voice call is active and HAL application must be deferred. */
        public final boolean deferredForCall;
        /** True when WFC registration downgraded SA to NSA_ONLY. */
        public final boolean wfcDowngraded;

        public Decision(int logicalMode, int halMode, boolean deferredForCall,
                boolean wfcDowngraded) {
            this.logicalMode = logicalMode;
            this.halMode = halMode;
            this.deferredForCall = deferredForCall;
            this.wfcDowngraded = wfcDowngraded;
        }
    }

    public static boolean isConcreteMode(int mode) {
        return mode >= MODE_NSA_PRE && mode <= MODE_SA_PRE;
    }

    /**
     * Maps logical mode to the value accepted by Qualcomm {@code IOplusRadio.setNrMode}.
     * Matches stock {@code OplusRilInterfaceManager.setNrMode}: {@code NSA_PRE (0) -> SA_PRE (3)}.
     */
    public static int toHalMode(int logicalMode) {
        if (logicalMode == MODE_NSA_PRE) {
            return MODE_SA_PRE;
        }
        if (logicalMode == MODE_NSA_ONLY || logicalMode == MODE_SA_ONLY
                || logicalMode == MODE_SA_PRE) {
            return logicalMode;
        }
        return MODE_SA_PRE;
    }

    /** Resolves stock Auto mode from carrier config and dual-NR sub-slot SA capability. */
    public static int resolveAutoMode(boolean isDdsSlot, boolean subSlotSupportSa,
            int carrierAutoNrMode, int carrierAutoNrModeSub) {
        if (!isDdsSlot && !subSlotSupportSa) {
            return MODE_NSA_ONLY;
        }
        int selected = isDdsSlot
                ? carrierAutoNrMode
                : (isConcreteMode(carrierAutoNrModeSub) ? carrierAutoNrModeSub : carrierAutoNrMode);
        if (isConcreteMode(selected)) {
            return selected;
        }
        return subSlotSupportSa ? MODE_SA_PRE : MODE_NSA_ONLY;
    }

    /** Computes target NR mode and HAL payload for a slot. */
    public static Decision resolve(SlotInput in) {
        int mode;
        boolean useAuto = (in.userAutoMode == AUTO_MODE_ON)
                || (in.userNrMode == MODE_AUTO)
                || !isConcreteMode(in.userNrMode);

        if (useAuto) {
            mode = resolveAutoMode(in.isDdsSlot, in.subSlotSupportSa,
                    in.carrierAutoNrMode, in.carrierAutoNrModeSub);
        } else if (in.isDdsSlot) {
            mode = in.userNrMode;
        } else {
            if (!in.subSlotSupportSa) {
                mode = MODE_NSA_ONLY;
            } else if (isConcreteMode(in.userNrModeSub)) {
                mode = in.userNrModeSub;
            } else {
                mode = in.userNrMode;
            }
        }

        boolean wfcDowngraded = false;
        if (in.wfcDisableSa && in.imsRegisteredOverWifi
                && (mode == MODE_SA_ONLY || mode == MODE_SA_PRE || mode == MODE_NSA_PRE)) {
            mode = MODE_NSA_ONLY;
            wfcDowngraded = true;
        }

        return new Decision(mode, toHalMode(mode), in.anySlotInCall, wfcDowngraded);
    }

    public static String modeName(int mode) {
        switch (mode) {
            case MODE_NSA_PRE: return "NSA_PRE(0)";
            case MODE_NSA_ONLY: return "NSA_ONLY(1)";
            case MODE_SA_ONLY: return "SA_ONLY(2)";
            case MODE_SA_PRE: return "SA_PRE(3)";
            case MODE_AUTO: return "AUTO(4)";
            default: return "UNKNOWN(" + mode + ")";
        }
    }
}

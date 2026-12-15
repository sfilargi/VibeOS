// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.esimswitch;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Pure-Java representation of stock OplusEsimController's SEP UICC slot mappings:
 * - SEP_TWO_PSIM_UICC_SLOT_MAPPINGS (gpio=0):
 *     [(port=0, physical=0, logical=0, simType=PHYSICAL(1)),
 *      (port=0, physical=1, logical=1, simType=PHYSICAL(1))]
 * - SEP_PSIM_AND_EUICC_SLOT_MAPPINGS (gpio=1):
 *     [(port=0, physical=0, logical=0, simType=PHYSICAL(1)),
 *      (port=0, physical=1, logical=1, simType=EMBEDDED(2))]
 */
public final class SlotMappingSpec {
    /** Matches android.telephony.TelephonyManager.SIM_TYPE_* values. */
    public static final int SIM_TYPE_UNKNOWN = -1;
    public static final int SIM_TYPE_PHYSICAL = 1;
    public static final int SIM_TYPE_EMBEDDED = 2;

    public static final class Entry {
        public final int portIndex;
        public final int physicalSlotIndex;
        public final int logicalSlotIndex;
        public final int simType;

        public Entry(int portIndex, int physicalSlotIndex, int logicalSlotIndex, int simType) {
            this.portIndex = portIndex;
            this.physicalSlotIndex = physicalSlotIndex;
            this.logicalSlotIndex = logicalSlotIndex;
            this.simType = simType;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Entry)) return false;
            Entry other = (Entry) o;
            return portIndex == other.portIndex
                    && physicalSlotIndex == other.physicalSlotIndex
                    && logicalSlotIndex == other.logicalSlotIndex
                    && simType == other.simType;
        }

        @Override
        public int hashCode() {
            return Objects.hash(portIndex, physicalSlotIndex, logicalSlotIndex, simType);
        }

        @Override
        public String toString() {
            return "{port=" + portIndex + ",physical=" + physicalSlotIndex
                    + ",logical=" + logicalSlotIndex + ",simType=" + simType + "}";
        }
    }

    public static final List<Entry> SEP_TWO_PSIM = List.of(
            new Entry(0, 0, 0, SIM_TYPE_PHYSICAL),
            new Entry(0, 1, 1, SIM_TYPE_PHYSICAL));

    public static final List<Entry> SEP_PSIM_AND_EUICC = List.of(
            new Entry(0, 0, 0, SIM_TYPE_PHYSICAL),
            new Entry(0, 1, 1, SIM_TYPE_EMBEDDED));

    private SlotMappingSpec() {}

    /** Returns the target slot mapping for a validated GPIO state (0 = SIM 2, 1 = eSIM). */
    public static List<Entry> forGpio(int gpio) {
        if (gpio == EsimSwitchContract.GPIO_ESIM) {
            return SEP_PSIM_AND_EUICC;
        }
        if (gpio == EsimSwitchContract.GPIO_PSIM2) {
            return SEP_TWO_PSIM;
        }
        throw new IllegalArgumentException("Invalid GPIO target: " + gpio);
    }

    /**
     * Infers the slot-1 mode represented by a modem slot mapping:
     * returns GPIO_ESIM (1) if any slot reports SIM_TYPE_EMBEDDED,
     * GPIO_PSIM2 (0) if slot 1 reports SIM_TYPE_PHYSICAL (or all slots report PHYSICAL),
     * or GPIO_UNKNOWN (-1) if empty or all simTypes are UNKNOWN.
     * Matches OplusEsimController.getDesiredEsimStateFromSlotMapping().
     */
    public static int gpioForMapping(Collection<Entry> mapping) {
        if (mapping == null || mapping.isEmpty()) {
            return EsimSwitchContract.GPIO_UNKNOWN;
        }
        boolean sawPhysical = false;
        for (Entry e : mapping) {
            if (e == null) {
                continue;
            }
            if (e.simType == SIM_TYPE_EMBEDDED) {
                return EsimSwitchContract.GPIO_ESIM;
            }
            if (e.simType == SIM_TYPE_PHYSICAL) {
                sawPhysical = true;
            }
        }
        return sawPhysical ? EsimSwitchContract.GPIO_PSIM2 : EsimSwitchContract.GPIO_UNKNOWN;
    }

    /**
     * True when the modem's reported slot mapping is consistent with the hardware GPIO state
     * (or when the modem does not report SIM types yet, i.e. GPIO_UNKNOWN).
     */
    public static boolean isConsistentWithGpio(Collection<Entry> mapping, int gpio) {
        int mappingGpio = gpioForMapping(mapping);
        if (mappingGpio == EsimSwitchContract.GPIO_UNKNOWN) {
            return true;
        }
        return mappingGpio == gpio;
    }
}

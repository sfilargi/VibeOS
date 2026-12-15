// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.esimswitch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Collections;
import java.util.List;

public class SlotMappingSpecTest {
    @Test
    public void forGpioMatchesStockSepMappings() {
        List<SlotMappingSpec.Entry> psim2 = SlotMappingSpec.forGpio(EsimSwitchContract.GPIO_PSIM2);
        assertEquals(2, psim2.size());
        assertEquals(new SlotMappingSpec.Entry(0, 0, 0, SlotMappingSpec.SIM_TYPE_PHYSICAL), psim2.get(0));
        assertEquals(new SlotMappingSpec.Entry(0, 1, 1, SlotMappingSpec.SIM_TYPE_PHYSICAL), psim2.get(1));

        List<SlotMappingSpec.Entry> esim = SlotMappingSpec.forGpio(EsimSwitchContract.GPIO_ESIM);
        assertEquals(2, esim.size());
        assertEquals(new SlotMappingSpec.Entry(0, 0, 0, SlotMappingSpec.SIM_TYPE_PHYSICAL), esim.get(0));
        assertEquals(new SlotMappingSpec.Entry(0, 1, 1, SlotMappingSpec.SIM_TYPE_EMBEDDED), esim.get(1));
    }

    @Test(expected = IllegalArgumentException.class)
    public void forGpioRejectsInvalidValue() {
        SlotMappingSpec.forGpio(2);
    }

    @Test
    public void gpioForMappingDecodesSepAndUnknown() {
        assertEquals(EsimSwitchContract.GPIO_PSIM2,
                SlotMappingSpec.gpioForMapping(SlotMappingSpec.SEP_TWO_PSIM));
        assertEquals(EsimSwitchContract.GPIO_ESIM,
                SlotMappingSpec.gpioForMapping(SlotMappingSpec.SEP_PSIM_AND_EUICC));
        assertEquals(EsimSwitchContract.GPIO_UNKNOWN,
                SlotMappingSpec.gpioForMapping(Collections.emptyList()));
        assertEquals(EsimSwitchContract.GPIO_UNKNOWN,
                SlotMappingSpec.gpioForMapping(List.of(
                        new SlotMappingSpec.Entry(0, 0, 0, SlotMappingSpec.SIM_TYPE_UNKNOWN),
                        new SlotMappingSpec.Entry(0, 1, 1, SlotMappingSpec.SIM_TYPE_UNKNOWN))));
    }

    @Test
    public void consistencyCheckDetectsMismatch() {
        assertTrue(SlotMappingSpec.isConsistentWithGpio(
                SlotMappingSpec.SEP_PSIM_AND_EUICC, EsimSwitchContract.GPIO_ESIM));
        assertFalse(SlotMappingSpec.isConsistentWithGpio(
                SlotMappingSpec.SEP_TWO_PSIM, EsimSwitchContract.GPIO_ESIM));
        assertFalse(SlotMappingSpec.isConsistentWithGpio(
                SlotMappingSpec.SEP_PSIM_AND_EUICC, EsimSwitchContract.GPIO_PSIM2));
        // Unknown simType (e.g. modem not yet reporting simType) is treated as consistent.
        assertTrue(SlotMappingSpec.isConsistentWithGpio(
                Collections.emptyList(), EsimSwitchContract.GPIO_ESIM));
    }
}

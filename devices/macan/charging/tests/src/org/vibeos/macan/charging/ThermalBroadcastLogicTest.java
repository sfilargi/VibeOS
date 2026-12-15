// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class ThermalBroadcastLogicTest {

    private static final class RecordingHost implements ThermalBroadcastLogic.Host {
        final List<String> levelEvents = new ArrayList<>();
        final List<String> pwEvents = new ArrayList<>();

        @Override
        public void sendThermalLevelChange(int level, int tempC, int cpuHeatContribution) {
            levelEvents.add(level + "," + tempC + "," + cpuHeatContribution);
        }

        @Override
        public void sendThermalThrottlingPw(String state) {
            pwEvents.add(state);
        }
    }

    @Test
    public void levelChangeEmitsOnTransitionWithStockUnits() {
        RecordingHost host = new RecordingHost();
        ThermalBroadcastLogic logic = new ThermalBroadcastLogic(host);

        // Initial report (even level 0) emits once.
        logic.onLevel(true, 0, 26_700, null);
        assertEquals(List.of("0,26,0"), host.levelEvents);

        // Same level does not re-emit even if temperature changes.
        logic.onLevel(true, 0, 27_900, "{\"cpu\":{\"keyVal\":15}}");
        assertEquals(1, host.levelEvents.size());

        // Rising to gear 6 (39.4 C) with CPU heat JSON emits exact whole-degree C and keyVal.
        logic.onLevel(true, 6, 39_400, "{\"gpu\":{\"keyVal\":2},\"cpu\":{\"keyVal\":42}}");
        assertEquals(List.of("0,26,0", "6,39,42"), host.levelEvents);

        // Cooling to gear -1 (22.9 C) emits negative raw level as stock.
        logic.onLevel(true, -1, 22_900, "");
        assertEquals(List.of("0,26,0", "6,39,42", "-1,22,0"), host.levelEvents);
    }

    @Test
    public void levelChangeSuppressedWhenPolicyDisabled() {
        RecordingHost host = new RecordingHost();
        ThermalBroadcastLogic logic = new ThermalBroadcastLogic(host);

        logic.onLevel(false, 6, 39_500, "{\"cpu\":{\"keyVal\":10}}");
        assertTrue(host.levelEvents.isEmpty());

        // Subsequent transition once enabled emits.
        logic.onLevel(true, 8, 41_200, "{\"cpu\":{\"keyVal\":20}}");
        assertEquals(List.of("8,41,20"), host.levelEvents);
    }

    @Test
    public void throttlingPwDeduplicatesAndFollowsDisFrameInsert() {
        RecordingHost host = new RecordingHost();
        ThermalBroadcastLogic logic = new ThermalBroadcastLogic(host);

        // Initial evaluation with disFrameInsert=0 sends "0" once (mLastFrameInsertState -1 -> 0).
        logic.onPolicy(true, 0);
        logic.onPolicy(true, 0);
        assertEquals(List.of("0"), host.pwEvents);

        // disFrameInsert=1 transitions to "1"; repeated 1 does not duplicate.
        logic.onPolicy(true, 1);
        logic.onPolicy(true, 1);
        assertEquals(List.of("0", "1"), host.pwEvents);

        // Non-1 value (e.g. 0 or 2) transitions back to "0" (stock rb/g.java:79: j(i10 == 1)).
        logic.onPolicy(true, 0);
        assertEquals(List.of("0", "1", "0"), host.pwEvents);

        // Policy disable resets active throttle back to "0" (stock rb/g.java:115: e() -> j(false)).
        logic.onPolicy(true, 1);
        logic.onPolicy(false, 1);
        assertEquals(List.of("0", "1", "0", "1", "0"), host.pwEvents);
    }

    @Test
    public void parseCpuHeatContributionHandlesEdgeCases() {
        assertEquals(0, ThermalBroadcastLogic.parseCpuHeatContribution(null));
        assertEquals(0, ThermalBroadcastLogic.parseCpuHeatContribution(""));
        assertEquals(0, ThermalBroadcastLogic.parseCpuHeatContribution("not-json"));
        assertEquals(0, ThermalBroadcastLogic.parseCpuHeatContribution("{}"));
        assertEquals(0, ThermalBroadcastLogic.parseCpuHeatContribution("{\"gpu\":{\"keyVal\":9}}"));
        assertEquals(17, ThermalBroadcastLogic.parseCpuHeatContribution(
                "{\"cpu\":{\"keyVal\":17}}"));
        assertEquals(55, ThermalBroadcastLogic.parseCpuHeatContribution(
                "{\n  \"modem\" : { \"keyVal\" : 3, \"note\" : \"cpu\" },\n"
                        + "  \"cpu\" : { \"extra\" : {\"keyVal\": 99}, \"keyVal\" : 55 }\n}"));
        assertEquals(-4, ThermalBroadcastLogic.parseCpuHeatContribution(
                "{\"cpu\":{\"keyVal\":-4}}"));
        assertEquals(0, ThermalBroadcastLogic.parseCpuHeatContribution(
                "{\"cpu\":{\"keyVal\":\"12\"}}"));
        assertEquals(0, ThermalBroadcastLogic.parseCpuHeatContribution(
                "{\"cpu\":{\"keyVal\":12.5}}"));
    }

    @Test
    public void milliCToWholeCTruncatesTowardZero() {
        assertEquals(39, ThermalBroadcastLogic.milliCToWholeC(39_999));
        assertEquals(41, ThermalBroadcastLogic.milliCToWholeC(41_000));
        assertEquals(0, ThermalBroadcastLogic.milliCToWholeC(999));
    }
}

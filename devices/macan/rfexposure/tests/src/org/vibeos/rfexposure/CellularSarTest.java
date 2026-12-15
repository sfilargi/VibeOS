// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.rfexposure;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/**
 * Host unit tests for {@link CellularSarEngine} and {@link FccRoamingTracker},
 * covering every stock {@code sar_config*.xml} policy table and event state machine.
 */
public final class CellularSarTest {

    @Test
    public void fccTableMatchesStockSarConfigFccXml() {
        // Exact 8 rows of /my_product/etc/sar_config_FCC.xml:
        // (head, testCard, ota) -> state
        int[][] expected = {
            // head, testCard, ota, sarState
            {0, 0, 1, 0},
            {1, 0, 1, 1},
            {0, 0, 0, 2097152},
            {1, 0, 0, 2097153},
            {0, 1, 1, 4194304},
            {1, 1, 1, 4194305},
            {0, 1, 0, 6291456},
            {1, 1, 0, 6291457},
        };
        for (int[] row : expected) {
            CellularSarEngine engine = new CellularSarEngine("FCC", 2);
            assertEquals(CellularSarEngine.RegionProfile.FCC, engine.getProfile());
            engine.setCommDeviceEarpiece(row[0] == 1);
            engine.onSimCardType(0, (byte) (row[1] == 1 ? 1 : 0));
            engine.onSwtpStatus(row[2] == 1
                    ? CellularSarEngine.SWTP_STATUS_RADIATION
                    : CellularSarEngine.SWTP_STATUS_CONDUCTION);
            // Wi-Fi and BT must be masked out in FCC profile
            engine.setWifiBands(true, true);
            engine.setBluetoothTx(true);
            assertEquals("FCC row head=" + row[0] + " test=" + row[1] + " ota=" + row[2],
                    row[3], engine.computeSarState());
        }
    }

    @Test
    public void euexTableMatchesStockSarConfigEuexXml() {
        // All 32 rows of /my_product/etc/sar_config_EUEX.xml:
        // HEAD | WIFI2G | WIFI5G | BT | TESTCARD; OTA is not used in EUEX.
        for (int mask = 0; mask < 32; mask++) {
            boolean head = (mask & 1) != 0;
            boolean wifi2g = (mask & 2) != 0;
            boolean wifi5g = (mask & 4) != 0;
            boolean bt = (mask & 8) != 0;
            boolean testCard = (mask & 16) != 0;

            CellularSarEngine engine = new CellularSarEngine("EUEX", 2);
            assertEquals(CellularSarEngine.RegionProfile.EUEX, engine.getProfile());
            engine.setCommDeviceEarpiece(head);
            engine.setWifiBands(wifi2g, wifi5g);
            engine.setBluetoothTx(bt);
            engine.onSimCardType(1, (byte) (testCard ? 1 : 0));
            // Conduction SWTP must NOT set bit 21 in EUEX
            engine.onSwtpStatus(CellularSarEngine.SWTP_STATUS_CONDUCTION);

            int want = (head ? 1 : 0)
                    | (wifi2g ? 2 : 0)
                    | (wifi5g ? 4 : 0)
                    | (bt ? 8 : 0)
                    | (testCard ? (1 << 22) : 0);
            assertEquals("EUEX mask=" + mask, want, engine.computeSarState());
        }
    }

    @Test
    public void inAndDefaultTablesMatchStockSarConfigInAndCeXml() {
        String[] regions = {"IN", "CE", "", null, "UNKNOWN"};
        for (String region : regions) {
            for (int mask = 0; mask < 64; mask++) {
                boolean head = (mask & 1) != 0;
                boolean wifi2g = (mask & 2) != 0;
                boolean wifi5g = (mask & 4) != 0;
                boolean bt = (mask & 8) != 0;
                boolean notOta = (mask & 16) != 0;
                boolean testCard = (mask & 32) != 0;

                CellularSarEngine engine = new CellularSarEngine(region, 2);
                engine.setPlaybackEarpiece(head);
                engine.setWifiBands(wifi2g, wifi5g);
                engine.setBluetoothTx(bt);
                engine.onSwtpStatus(notOta
                        ? CellularSarEngine.SWTP_STATUS_CONDUCTION
                        : CellularSarEngine.SWTP_STATUS_RADIATION);
                engine.onSimCardType(0, (byte) (testCard ? 1 : 0));

                int want = (head ? 1 : 0)
                        | (wifi2g ? 2 : 0)
                        | (wifi5g ? 4 : 0)
                        | (bt ? 8 : 0)
                        | (notOta ? (1 << 21) : 0)
                        | (testCard ? (1 << 22) : 0);
                assertEquals("region=" + region + " mask=" + mask, want, engine.computeSarState());
            }
        }
    }

    @Test
    public void headNearIgnoresRemoteSubmixAndCombinesThreeSources() {
        CellularSarEngine engine = new CellularSarEngine("FCC", 2);
        assertFalse(engine.isHeadNear());
        assertEquals(0, engine.computeSarState());

        // Remote submix (32768) must be ignored while idle
        assertFalse(engine.setSettingsAudioRoute(CellularSarEngine.ROUTE_REMOTE_SUBMIX));
        assertFalse(engine.isHeadNear());

        // Setting audio_device_route = 1 activates HEAD
        assertTrue(engine.setSettingsAudioRoute(CellularSarEngine.ROUTE_EARPIECE));
        assertTrue(engine.isHeadNear());
        assertEquals(1, engine.computeSarState());

        // Remote submix (32768) must NOT clear active HEAD state
        assertFalse(engine.setSettingsAudioRoute(CellularSarEngine.ROUTE_REMOTE_SUBMIX));
        assertTrue(engine.isHeadNear());
        assertEquals(1, engine.computeSarState());

        // Comm device also active; clearing settings route must keep HEAD=true
        assertFalse(engine.setCommDeviceEarpiece(true));
        assertFalse(engine.setSettingsAudioRoute(2)); // speaker
        assertTrue(engine.isHeadNear());

        // Playback earpiece also active; clearing comm keeps HEAD=true until playback clears
        assertFalse(engine.setPlaybackEarpiece(true));
        assertFalse(engine.setCommDeviceEarpiece(false));
        assertTrue(engine.isHeadNear());
        assertTrue(engine.setPlaybackEarpiece(false));
        assertFalse(engine.isHeadNear());
        assertEquals(0, engine.computeSarState());
    }

    @Test
    public void swtpConductionAndErrorFallback() {
        CellularSarEngine engine = new CellularSarEngine("FCC", 2);
        // Stock initial value is OTA=true (radiation)
        assertTrue(engine.isOta());
        assertEquals(0, engine.computeSarState());

        // Status 1 = conduction -> !OTA -> bit 21
        assertTrue(engine.onSwtpStatus(CellularSarEngine.SWTP_STATUS_CONDUCTION));
        assertFalse(engine.isOta());
        assertEquals(CellularSarEngine.BIT_NOT_OTA, engine.computeSarState());

        // Duplicate conduction returns false
        assertFalse(engine.onSwtpStatus(CellularSarEngine.SWTP_STATUS_CONDUCTION));

        // HAL error falls back to OTA=true (radiation), matching stock SwtpEvent$2
        assertTrue(engine.onSwtpError());
        assertTrue(engine.isOta());
        assertEquals(0, engine.computeSarState());
        assertFalse(engine.onSwtpError());

        // Status 1 -> Status 0 returns to OTA=true
        assertTrue(engine.onSwtpStatus(CellularSarEngine.SWTP_STATUS_CONDUCTION));
        assertTrue(engine.onSwtpStatus(CellularSarEngine.SWTP_STATUS_RADIATION));
        assertTrue(engine.isOta());
        assertEquals(0, engine.computeSarState());
    }

    @Test
    public void testCardMultiSlotLogicalOrAndBounds() {
        CellularSarEngine engine = new CellularSarEngine("FCC", 2);
        assertFalse(engine.isTestCard());

        // Normal SIM (0) or invalid slot does not activate test card
        assertFalse(engine.onSimCardType(0, (byte) 0));
        assertFalse(engine.onSimCardType(-1, (byte) 1));
        assertFalse(engine.onSimCardType(2, (byte) 1));
        assertFalse(engine.isTestCard());

        // Slot 0 test SIM sets bit 22
        assertTrue(engine.onSimCardType(0, CellularSarEngine.SIM_CARD_TYPE_TEST));
        assertTrue(engine.isTestCard());
        assertEquals(CellularSarEngine.BIT_TEST_SIM, engine.computeSarState());

        // Slot 1 also test SIM keeps bit 22 without reporting a change
        assertFalse(engine.onSimCardType(1, CellularSarEngine.SIM_CARD_TYPE_TEST));
        assertTrue(engine.isTestCard());

        // Clearing slot 0 while slot 1 is still test SIM keeps bit 22
        assertFalse(engine.clearSlotTestCard(0));
        assertTrue(engine.isTestCard());
        assertEquals(CellularSarEngine.BIT_TEST_SIM, engine.computeSarState());

        // Clearing slot 1 clears bit 22
        assertTrue(engine.clearSlotTestCard(1));
        assertFalse(engine.isTestCard());
        assertEquals(0, engine.computeSarState());
    }

    @Test
    public void expectedScenarioDsiMatchesStockScenarioMaps() {
        CellularSarEngine fcc = new CellularSarEngine("FCC", 2);
        assertEquals(4, fcc.expectedScenarioDsi());
        fcc.setCommDeviceEarpiece(true);
        assertEquals(5, fcc.expectedScenarioDsi());
        fcc.onSimCardType(0, CellularSarEngine.SIM_CARD_TYPE_TEST);
        assertEquals(16, fcc.expectedScenarioDsi());

        CellularSarEngine euex = new CellularSarEngine("EUEX", 2);
        assertEquals(1, euex.expectedScenarioDsi());
        euex.setCommDeviceEarpiece(true);
        assertEquals(5, euex.expectedScenarioDsi());
        euex.setWifiBands(true, false);
        assertEquals(13, euex.expectedScenarioDsi());
        euex.setCommDeviceEarpiece(false);
        assertEquals(9, euex.expectedScenarioDsi());
        euex.onSimCardType(0, CellularSarEngine.SIM_CARD_TYPE_TEST);
        assertEquals(25, euex.expectedScenarioDsi());

        CellularSarEngine ind = new CellularSarEngine("IN", 2);
        assertEquals(3, ind.expectedScenarioDsi());
        ind.setCommDeviceEarpiece(true);
        assertEquals(5, ind.expectedScenarioDsi());
        ind.setBluetoothTx(true);
        assertEquals(10, ind.expectedScenarioDsi());
        ind.setCommDeviceEarpiece(false);
        assertEquals(8, ind.expectedScenarioDsi());
        ind.onSimCardType(1, CellularSarEngine.SIM_CARD_TYPE_TEST);
        assertEquals(16, ind.expectedScenarioDsi());
    }

    @Test
    public void recordSentStateTracksDeduplication() {
        CellularSarEngine engine = new CellularSarEngine("FCC", 2);
        assertEquals(CellularSarEngine.SAR_STATE_UNSET, engine.getLastState());
        assertFalse(engine.hasSentState());

        assertTrue(engine.recordSentState(0));
        assertTrue(engine.hasSentState());
        assertEquals(0, engine.getLastState());
        assertFalse(engine.recordSentState(0));

        assertTrue(engine.recordSentState(1));
        assertEquals(1, engine.getLastState());
    }

    @Test
    public void fccRoamingTrackerMatchesStock46MccTableAndGating() {
        assertEquals(46, FccRoamingTracker.FCC_MCCS.size());
        assertTrue(FccRoamingTracker.isFccMcc("310"));
        assertTrue(FccRoamingTracker.isFccMcc(311));
        assertTrue(FccRoamingTracker.isFccMcc("302"));
        assertTrue(FccRoamingTracker.isFccMcc("334"));
        assertTrue(FccRoamingTracker.isFccMcc("712"));
        assertTrue(FccRoamingTracker.isFccMcc("544"));
        assertFalse(FccRoamingTracker.isFccMcc("262"));
        assertFalse(FccRoamingTracker.isFccMcc("460"));
        assertFalse(FccRoamingTracker.isFccMcc("404"));
        assertFalse(FccRoamingTracker.isFccMcc(0));
        assertFalse(FccRoamingTracker.isFccMcc(""));
        assertFalse(FccRoamingTracker.isFccMcc((String) null));

        assertEquals("310", FccRoamingTracker.extractMccFromNumeric("310260"));
        assertEquals("262", FccRoamingTracker.extractMccFromNumeric("26201"));
        assertEquals("", FccRoamingTracker.extractMccFromNumeric("12"));
        assertEquals("", FccRoamingTracker.extractMccFromNumeric("abc123"));
        assertEquals("", FccRoamingTracker.extractMccFromNumeric(null));

        // Stock CPH2771EX01 default: fccDisableDcSar=false -> never emits setRtSarMode
        FccRoamingTracker stockDefault = new FccRoamingTracker(2, false);
        assertFalse(stockDefault.isFccDisableDcSarEnabled());
        assertNull(stockDefault.updateSlotMcc(0, "310"));
        assertTrue(stockDefault.isFccRoaming());
        assertTrue(stockDefault.hasTransitioned());
        assertNull(stockDefault.updateSlotMcc(0, "262"));
        assertFalse(stockDefault.isFccRoaming());

        // Enabled mode: entering FCC emits 2 (DISABLE), leaving emits 0 (ENABLE)
        FccRoamingTracker enabled = new FccRoamingTracker(2, true);
        assertNull(enabled.updateSlotMcc(0, "262"));
        assertFalse(enabled.isFccRoaming());

        assertEquals(Integer.valueOf(FccRoamingTracker.DUTY_CYCLE_SAR_MODE_DISABLE),
                enabled.updateSlotMcc(0, 310));
        assertTrue(enabled.isFccRoaming());
        assertEquals(FccRoamingTracker.DUTY_CYCLE_SAR_MODE_DISABLE, enabled.currentRtSarMode());

        // Second slot entering FCC or first slot switching FCC MCC stays deduplicated
        assertNull(enabled.updateSlotMcc(1, "302"));
        assertNull(enabled.updateSlotMcc(0, "311"));

        // Slot 0 leaves FCC while slot 1 remains in FCC -> still roaming
        assertNull(enabled.updateSlotMcc(0, "262"));
        assertTrue(enabled.isFccRoaming());

        // Slot 1 leaves FCC -> emits ENABLE (0)
        assertEquals(Integer.valueOf(FccRoamingTracker.DUTY_CYCLE_SAR_MODE_ENABLE),
                enabled.updateSlotMcc(1, 0));
        assertFalse(enabled.isFccRoaming());
        assertEquals(FccRoamingTracker.DUTY_CYCLE_SAR_MODE_ENABLE, enabled.currentRtSarMode());

        // Staying outside FCC emits nothing
        assertNull(enabled.updateSlotMcc(1, "404"));
    }

    // -------------------------------------------------------------------------
    // DSDA / MsimSubMode forwarding & cellular SAR sequencing preservation
    // -------------------------------------------------------------------------

    private static final class RecordingTransport implements SubsysRadioRouter.RadioTransport {
        final boolean[] connected = {true, true};
        final List<String> events = new ArrayList<>();
        final List<MsimSubModeForwarder.SlotState> emitted = new ArrayList<>();

        @Override
        public boolean isRadioConnected(int slotIndex) {
            return slotIndex >= 0 && slotIndex < connected.length && connected[slotIndex];
        }

        @Override
        public void sendSetSarControlState(int slotIndex, int controlState, String reason) {
            events.add("sarCtrl:" + slotIndex + ":" + controlState + ":" + reason);
        }

        @Override
        public void sendSetSarState(int slotIndex, int src, int state, String reason) {
            events.add("sarState:" + slotIndex + ":" + src + ":" + state + ":" + reason);
        }

        @Override
        public void sendSetRtSarMode(int slotIndex, int mode, String reason) {
            events.add("rtSar:" + slotIndex + ":" + mode + ":" + reason);
        }

        @Override
        public void updateInCallRefreshTimer() {
            events.add("inCallTimer");
        }

        @Override
        public void scheduleDiagnosticReadback() {
            events.add("diagReadback");
        }

        @Override
        public void queryTestCard(int slotIndex) {
            events.add("testCard:" + slotIndex);
        }

        @Override
        public void querySwtpStatus(String reason) {
            events.add("swtp:" + reason);
        }

        @Override
        public void queryMsimSubModeState(int slotIndex, String reason) {
            events.add("getMsim:" + slotIndex + ":" + reason);
        }

        @Override
        public void emitMsimSubMode(MsimSubModeForwarder.SlotState state) {
            emitted.add(state);
            events.add("emitMsim:" + state.slot + ":" + state.msimSubMode + ":"
                    + state.dsdaTxMode + ":" + state.indicationType + ":" + state.source);
        }
    }

    @Test
    public void slotConnectAndRadioAvailablePreserveExactSarSequenceBeforeMsimQuery() {
        CellularSarEngine engine = new CellularSarEngine("FCC", 2);
        engine.setCommDeviceEarpiece(true); // SAR state = 1
        FccRoamingTracker fcc = new FccRoamingTracker(2, false);
        MsimSubModeForwarder forwarder = new MsimSubModeForwarder(2);
        SubsysRadioRouter router = new SubsysRadioRouter(engine, fcc, forwarder, 2);
        RecordingTransport t = new RecordingTransport();

        // Slot 0 connects before test-card init: exact SAR order first, then getMsimSubModeState
        router.onSlotConnected(0, false, t);
        assertEquals(Arrays.asList(
                "sarCtrl:0:0:connect",
                "sarState:0:0:1:connect",
                "inCallTimer",
                "diagReadback",
                "getMsim:0:connect"
        ), t.events);
        assertEquals(1, engine.getLastState());

        // Slot 1 connects after test-card init: SAR -> testCard -> getMsimSubModeState
        t.events.clear();
        router.onSlotConnected(1, true, t);
        assertEquals(Arrays.asList(
                "sarCtrl:1:0:connect",
                "sarState:1:0:1:connect",
                "inCallTimer",
                "diagReadback",
                "testCard:1",
                "getMsim:1:connect"
        ), t.events);

        // radioStateChanged(UNAVAILABLE = 0) does nothing
        t.events.clear();
        router.onRadioStateChanged(0, SubsysRadioRouter.SERVICE_STATE_UNAVAILABLE, t);
        assertTrue(t.events.isEmpty());

        // radioStateChanged(AVAILABLE = 1): exact SAR order + testCard + SWTP, then getMsim
        router.onRadioStateChanged(0, 1, t);
        assertEquals(Arrays.asList(
                "sarCtrl:0:0:radio_available",
                "sarState:0:0:1:radio_available",
                "inCallTimer",
                "diagReadback",
                "testCard:0",
                "swtp:radio_available",
                "getMsim:0:radio_available"
        ), t.events);
    }

    @Test
    public void msimSubModeForwardingAndClientRequestsNeverAffectCellularSar() {
        CellularSarEngine engine = new CellularSarEngine("FCC", 2);
        FccRoamingTracker fcc = new FccRoamingTracker(2, true);
        fcc.updateSlotMcc(0, "310"); // transitioned -> rtSarMode DISABLE (2)
        MsimSubModeForwarder forwarder = new MsimSubModeForwarder(2);
        SubsysRadioRouter router = new SubsysRadioRouter(engine, fcc, forwarder, 2);
        RecordingTransport t = new RecordingTransport();

        // Initial connect proves rtSarMode still runs in exact stock order
        router.onSlotConnected(0, false, t);
        assertEquals(Arrays.asList(
                "sarCtrl:0:0:connect",
                "sarState:0:0:0:connect",
                "rtSar:0:2:connect",
                "inCallTimer",
                "diagReadback",
                "getMsim:0:connect"
        ), t.events);

        // Clear log and exercise every MsimSubMode callback + client request
        t.events.clear();
        t.emitted.clear();

        // Valid response on slot 0: DSDA + TX_FULL
        router.onMsimSubModeResponse(0, true,
                MsimSubModeForwarder.MSIM_SUB_MODE_DSDA,
                MsimSubModeForwarder.DSDA_TX_MODE_TX_FULL, 1000L, t);
        // Error response on slot 0 must be ignored and must not overwrite cached TX_FULL
        router.onMsimSubModeResponse(0, false,
                MsimSubModeForwarder.MSIM_SUB_MODE_INVALID,
                MsimSubModeForwarder.DSDA_TX_MODE_INVALID, 1100L, t);
        // Unsolicited indication on slot 1: DSDA + TX_FASTSTREAM_GAIN (indType=0)
        router.onMsimSubModeIndication(1, 0,
                MsimSubModeForwarder.MSIM_SUB_MODE_DSDA,
                MsimSubModeForwarder.DSDA_TX_MODE_TX_FASTSTREAM_GAIN, 1200L, t);

        // Client startup request with slot 1 disconnected: replays cached slot 0 & 1, queries slot 0
        t.connected[1] = false;
        router.onMsimSubModeStateRequested(true, t);

        assertEquals(Arrays.asList(
                "emitMsim:0:1:1:-1:response",
                "emitMsim:1:1:3:0:indication",
                "emitMsim:0:1:1:-1:cached",
                "emitMsim:1:1:3:0:cached",
                "getMsim:0:client_request"
        ), t.events);

        // Verify zero SAR HAL calls were issued and SAR engine state is untouched
        for (String ev : t.events) {
            assertFalse("Unexpected SAR call during MsimSubMode handling: " + ev,
                    ev.startsWith("sar") || ev.startsWith("rtSar")
                            || ev.startsWith("testCard") || ev.startsWith("swtp")
                            || ev.equals("inCallTimer") || ev.equals("diagReadback"));
        }
        assertEquals(0, engine.computeSarState());
        assertEquals(0, engine.getLastState());
        assertEquals(FccRoamingTracker.DUTY_CYCLE_SAR_MODE_DISABLE, fcc.currentRtSarMode());
        assertEquals(MsimSubModeForwarder.DSDA_TX_MODE_TX_FULL,
                forwarder.getSlotState(0).dsdaTxMode);
        assertEquals(MsimSubModeForwarder.DSDA_TX_MODE_TX_FASTSTREAM_GAIN,
                forwarder.getSlotState(1).dsdaTxMode);
    }
}

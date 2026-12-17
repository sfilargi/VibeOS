// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class NrDualSimPolicyTest {

    // -------------------------------------------------------------------------
    // Contract verification
    // -------------------------------------------------------------------------
    @Test
    public void halContractsMatchVerifiedStockMetadata() {
        assertEquals("vendor.oplus.hardware.radio.IRadioStable/OplusRadio0",
                NrDualSimContract.oplusRadioService(0));
        assertEquals("vendor.oplus.hardware.radio.IRadioStable/OplusRadio1",
                NrDualSimContract.oplusRadioService(1));
        assertEquals("vendor.oplus.hardware.radio.IOplusRadio",
                NrDualSimContract.OPLUS_RADIO_DESCRIPTOR);
        assertEquals(4, NrDualSimContract.OPLUS_RADIO_VERSION);
        assertEquals("b7cf8b22189136b5b3c941619ea32666a1c1139d",
                NrDualSimContract.OPLUS_RADIO_HASH);

        assertEquals("vendor.qti.hardware.radio.qtiradio.IQtiRadioStable/slot1",
                NrDualSimContract.qtiRadioService(0));
        assertEquals("vendor.qti.hardware.radio.qtiradio.IQtiRadioStable/slot2",
                NrDualSimContract.qtiRadioService(1));
        assertEquals("vendor.qti.hardware.radio.qtiradio.IQtiRadio",
                NrDualSimContract.QTI_RADIO_DESCRIPTOR);
        assertEquals(16, NrDualSimContract.QTI_RADIO_VERSION);
        assertEquals("c9d8c21a9b0ef8f3e599fe63f7d074564a2b5dbc",
                NrDualSimContract.QTI_RADIO_HASH);

        assertEquals("vendor.qti.hardware.radio.qtiradioconfig.IQtiRadioConfig/default",
                NrDualSimContract.QTI_RADIO_CONFIG_SERVICE);
        assertEquals(6, NrDualSimContract.QTI_RADIO_CONFIG_VERSION);
        assertEquals("bb8bdca338476ec540f6c76078e96bc4b8e065b9",
                NrDualSimContract.QTI_RADIO_CONFIG_HASH);
    }

    // -------------------------------------------------------------------------
    // W1.13.1 — NrModePolicy
    // -------------------------------------------------------------------------
    @Test
    public void nrModeAutoUsesCarrierConfigAndSubSlotSaSupport() {
        NrModePolicy.Decision dds = NrModePolicy.resolve(new NrModePolicy.SlotInput(
                true, NrModePolicy.AUTO_MODE_ON, NrModePolicy.MODE_UNSET, NrModePolicy.MODE_UNSET,
                true, NrModePolicy.MODE_SA_PRE, NrModePolicy.MODE_NSA_ONLY,
                false, false, false));
        assertEquals(NrModePolicy.MODE_SA_PRE, dds.logicalMode);
        assertEquals(NrModePolicy.MODE_SA_PRE, dds.halMode);
        assertFalse(dds.deferredForCall);

        // Non-DDS with subSlotSupportSa=true picks carrierAutoNrModeSub
        NrModePolicy.Decision sub = NrModePolicy.resolve(new NrModePolicy.SlotInput(
                false, NrModePolicy.AUTO_MODE_ON, NrModePolicy.MODE_UNSET, NrModePolicy.MODE_UNSET,
                true, NrModePolicy.MODE_SA_PRE, NrModePolicy.MODE_NSA_ONLY,
                false, false, false));
        assertEquals(NrModePolicy.MODE_NSA_ONLY, sub.halMode);

        // Non-DDS with subSlotSupportSa=false is forced to NSA_ONLY even if manual SA_ONLY
        NrModePolicy.Decision subNoSa = NrModePolicy.resolve(new NrModePolicy.SlotInput(
                false, NrModePolicy.AUTO_MODE_OFF, NrModePolicy.MODE_SA_ONLY,
                NrModePolicy.MODE_SA_ONLY, false, NrModePolicy.MODE_SA_PRE,
                NrModePolicy.MODE_SA_PRE, false, false, false));
        assertEquals(NrModePolicy.MODE_NSA_ONLY, subNoSa.halMode);
    }

    @Test
    public void nrModeRemapsNsaPreToSaPreOnQcomAndRespectsWfcAndCallDeferral() {
        assertEquals(NrModePolicy.MODE_SA_PRE, NrModePolicy.toHalMode(NrModePolicy.MODE_NSA_PRE));
        assertEquals(NrModePolicy.MODE_NSA_ONLY, NrModePolicy.toHalMode(NrModePolicy.MODE_NSA_ONLY));
        assertEquals(NrModePolicy.MODE_SA_ONLY, NrModePolicy.toHalMode(NrModePolicy.MODE_SA_ONLY));

        // WFC disable SA downgrades SA_PRE -> NSA_ONLY while registered on IWLAN
        NrModePolicy.Decision wfc = NrModePolicy.resolve(new NrModePolicy.SlotInput(
                true, NrModePolicy.AUTO_MODE_OFF, NrModePolicy.MODE_SA_PRE, NrModePolicy.MODE_SA_PRE,
                true, NrModePolicy.MODE_SA_PRE, NrModePolicy.MODE_SA_PRE,
                true, true, false));
        assertEquals(NrModePolicy.MODE_NSA_ONLY, wfc.halMode);
        assertTrue(wfc.wfcDowngraded);

        // Active call defers HAL send
        NrModePolicy.Decision inCall = NrModePolicy.resolve(new NrModePolicy.SlotInput(
                true, NrModePolicy.AUTO_MODE_OFF, NrModePolicy.MODE_SA_ONLY,
                NrModePolicy.MODE_SA_ONLY, true, NrModePolicy.MODE_SA_PRE,
                NrModePolicy.MODE_SA_PRE, false, false, true));
        assertEquals(NrModePolicy.MODE_SA_ONLY, inCall.halMode);
        assertTrue(inCall.deferredForCall);
    }

    // -------------------------------------------------------------------------
    // W1.13.2 — VoNrPolicy
    // -------------------------------------------------------------------------
    @Test
    public void voNrResolutionRespectsVisibilityCarrierDefaultAndUserOverride() {
        // Carrier hidden -> enforces carrierEnabled even if user previously toggled
        VoNrPolicy.Decision hidden = VoNrPolicy.resolve(
                false, Boolean.FALSE, true, VoNrPolicy.SETTING_USER_ON, 1);
        assertFalse(hidden.visible);
        assertFalse(hidden.enabled);
        assertEquals(VoNrPolicy.SETTING_AUTO_OFF, hidden.settingState);

        // Visible + user explicitly turned OFF -> overrides carrier default ON
        VoNrPolicy.Decision userOff = VoNrPolicy.resolve(
                true, Boolean.TRUE, true, VoNrPolicy.SETTING_USER_OFF, 1);
        assertTrue(userOff.visible);
        assertFalse(userOff.enabled);
        assertEquals(VoNrPolicy.SETTING_USER_OFF, userOff.settingState);

        // Visible + unset carrierEnabled -> falls back to ro.oplus.radio.vonr_status=1
        VoNrPolicy.Decision fallback = VoNrPolicy.resolve(
                true, null, true, VoNrPolicy.SETTING_UNSET, -1);
        assertTrue(fallback.enabled);
        assertEquals(VoNrPolicy.SETTING_AUTO_ON, fallback.settingState);

        assertEquals(VoNrPolicy.SETTING_USER_ON, VoNrPolicy.forUserToggle(true));
        assertEquals(VoNrPolicy.SETTING_USER_OFF, VoNrPolicy.forUserToggle(false));
    }

    // -------------------------------------------------------------------------
    // W1.13.3 — Smart5gPolicy
    // -------------------------------------------------------------------------
    @Test
    public void smart5gPolicyDrivesEndcAndAlwaysRestoresWhenDisabled() {
        assertTrue(Smart5gPolicy.isVisible(1));
        assertFalse(Smart5gPolicy.isVisible(0));
        assertTrue(Smart5gPolicy.resolveEnabled(Smart5gPolicy.SWITCH_UNSET, 1));
        assertFalse(Smart5gPolicy.resolveEnabled(Smart5gPolicy.SWITCH_UNSET, 0));
        assertFalse(Smart5gPolicy.resolveEnabled(Smart5gPolicy.SWITCH_OFF, 1));
        assertTrue(Smart5gPolicy.resolveEnabled(Smart5gPolicy.SWITCH_ON, 0));

        // Smart 5G OFF -> always keeps EN-DC enabled regardless of thermal/battery/screen
        assertTrue(Smart5gPolicy.shouldEnableEndc(new Smart5gPolicy.EndcInput(
                false, false, true, 4, false, 0L)));

        // Smart 5G ON + active voice call -> keeps EN-DC enabled
        assertTrue(Smart5gPolicy.shouldEnableEndc(new Smart5gPolicy.EndcInput(
                true, true, true, 3, false, 0L)));

        // Smart 5G ON + Battery Saver -> disables EN-DC
        assertFalse(Smart5gPolicy.shouldEnableEndc(new Smart5gPolicy.EndcInput(
                true, false, true, 0, true, 1_000_000L)));

        // Smart 5G ON + Thermal MODERATE -> disables EN-DC
        assertFalse(Smart5gPolicy.shouldEnableEndc(new Smart5gPolicy.EndcInput(
                true, false, false, Smart5gPolicy.THERMAL_STATUS_MODERATE, true, 0L)));

        // Smart 5G ON + screen off + idle -> disables EN-DC
        assertFalse(Smart5gPolicy.shouldEnableEndc(new Smart5gPolicy.EndcInput(
                true, false, false, 0, false, 10_000L)));

        // Smart 5G ON + screen off + active download -> keeps EN-DC enabled
        assertTrue(Smart5gPolicy.shouldEnableEndc(new Smart5gPolicy.EndcInput(
                true, false, false, 0, false, Smart5gPolicy.HIGH_THROUGHPUT_BYTES_PER_SEC)));

        // Smart 5G ON + normal screen-on -> EN-DC enabled
        assertTrue(Smart5gPolicy.shouldEnableEndc(new Smart5gPolicy.EndcInput(
                true, false, false, 0, true, 0L)));
    }

    // -------------------------------------------------------------------------
    // W1.13.4 — NrIconPolicy
    // -------------------------------------------------------------------------
    @Test
    public void nrIconDefaultHolds30sSmoothDelayAndRemembers50AnchorCells() {
        NrIconPolicy.SlotEvaluator eval = new NrIconPolicy.SlotEvaluator();
        NrIconPolicy.CarrierIconConfig cfg = new NrIconPolicy.CarrierIconConfig(
                NrIconPolicy.CONFIG_DEFAULT, false, false, false,
                false, false, false, false, 2);

        // Connected on LTE + NR NSA at t=1000 on cellA -> 5G
        NrIconPolicy.EvalResult r1 = eval.evaluate(new NrIconPolicy.RadioInput(
                NrIconPolicy.NETWORK_TYPE_LTE, NrIconPolicy.NR_STATE_CONNECTED,
                false, false, NrIconPolicy.QTI_ICON_5G_BASIC, "cellA", 1_000L), cfg);
        assertEquals(NrIconPolicy.OVERRIDE_NR_NSA, r1.displayOverride);
        assertEquals(1, eval.anchorCellCount());

        // Drops to plain LTE on same cellA at t=5000 -> holds 5G for 30s smooth delay
        NrIconPolicy.EvalResult r2 = eval.evaluate(new NrIconPolicy.RadioInput(
                NrIconPolicy.NETWORK_TYPE_LTE, NrIconPolicy.NR_STATE_NONE,
                false, false, NrIconPolicy.QTI_ICON_NONE, "cellA", 5_000L), cfg);
        assertEquals(NrIconPolicy.OVERRIDE_NR_NSA, r2.displayOverride);
        assertEquals(NrIconPolicy.SMOOTH_DELAY_MS, r2.recheckAfterMs);

        // After 30s expires (t=35_000) -> drops to LTE (OVERRIDE_NONE)
        NrIconPolicy.EvalResult r3 = eval.evaluate(new NrIconPolicy.RadioInput(
                NrIconPolicy.NETWORK_TYPE_LTE, NrIconPolicy.NR_STATE_NONE,
                false, false, NrIconPolicy.QTI_ICON_NONE, "cellA", 35_000L), cfg);
        assertEquals(NrIconPolicy.OVERRIDE_NONE, r3.displayOverride);
        assertEquals(0L, r3.recheckAfterMs);

        // Anchor cell LRU caps at 50 cells
        for (int i = 0; i < 65; i++) {
            eval.evaluate(new NrIconPolicy.RadioInput(
                    NrIconPolicy.NETWORK_TYPE_LTE, NrIconPolicy.NR_STATE_NOT_RESTRICTED,
                    false, false, NrIconPolicy.QTI_ICON_5G_BASIC, "c" + i, 40_000L + i), cfg);
        }
        assertEquals(NrIconPolicy.ANCHOR_CELL_CACHE_MAX, eval.anchorCellCount());
    }

    @Test
    public void nrIconConfigAAndConfigAdAnd5geMatchStockRules() {
        NrIconPolicy.SlotEvaluator eval = new NrIconPolicy.SlotEvaluator();

        // ConfigA: suppresses idle NOT_RESTRICTED, shows 5G only when CONNECTED
        NrIconPolicy.CarrierIconConfig cfgA = new NrIconPolicy.CarrierIconConfig(
                NrIconPolicy.CONFIG_A, false, false, false,
                false, false, false, false, 2);
        NrIconPolicy.EvalResult idle = eval.evaluate(new NrIconPolicy.RadioInput(
                NrIconPolicy.NETWORK_TYPE_LTE, NrIconPolicy.NR_STATE_NOT_RESTRICTED,
                false, false, NrIconPolicy.QTI_ICON_5G_BASIC, "c1", 1000L), cfgA);
        assertEquals(NrIconPolicy.OVERRIDE_NONE, idle.displayOverride);

        NrIconPolicy.EvalResult conn = eval.evaluate(new NrIconPolicy.RadioInput(
                NrIconPolicy.NETWORK_TYPE_LTE, NrIconPolicy.NR_STATE_CONNECTED,
                false, false, NrIconPolicy.QTI_ICON_5G_BASIC, "c1", 2000L), cfgA);
        assertEquals(NrIconPolicy.OVERRIDE_NR_NSA, conn.displayOverride);

        // ConfigAD + 5G UC/UW/5G+ + 5Ge
        NrIconPolicy.CarrierIconConfig cfgAd = new NrIconPolicy.CarrierIconConfig(
                NrIconPolicy.CONFIG_AD, false, false, false,
                true, false, false, true, 2);
        NrIconPolicy.EvalResult uwb = eval.evaluate(new NrIconPolicy.RadioInput(
                NrIconPolicy.NETWORK_TYPE_LTE, NrIconPolicy.NR_STATE_CONNECTED,
                false, true, NrIconPolicy.QTI_ICON_5G_UWB, "c1", 3000L), cfgAd);
        assertEquals(NrIconPolicy.OVERRIDE_NR_ADVANCED, uwb.displayOverride);
        assertEquals(NrIconPolicy.OVERRIDE_NR_ADVANCED, uwb.stockNrIconValue);

        NrIconPolicy.EvalResult fiveGe = eval.evaluate(new NrIconPolicy.RadioInput(
                NrIconPolicy.NETWORK_TYPE_LTE, NrIconPolicy.NR_STATE_NONE,
                false, true, NrIconPolicy.QTI_ICON_NONE, "c1", 4000L), cfgAd);
        assertEquals(NrIconPolicy.OVERRIDE_LTE_ADVANCED_PRO, fiveGe.displayOverride);
    }

    // -------------------------------------------------------------------------
    // W1.14 — DualSimPolicy
    // -------------------------------------------------------------------------
    @Test
    public void dualSimTempDdsAndDualPsAndMsimFormattingMatchStock() {
        // DDS = slot 0, tempDds ON, DDS data ON, slot 1 not roaming -> [false, true]
        assertArrayEquals(new boolean[] {false, true},
                DualSimPolicy.computeTempDdsAllowedPerSlot(
                        2, 0, true, true,
                        new boolean[] {false, false}, new boolean[] {false, false}));

        // Slot 1 roaming with data roaming OFF -> [false, false]
        assertArrayEquals(new boolean[] {false, false},
                DualSimPolicy.computeTempDdsAllowedPerSlot(
                        2, 0, true, true,
                        new boolean[] {false, true}, new boolean[] {false, false}));

        // Slot 1 roaming with data roaming ON -> [false, true]
        assertArrayEquals(new boolean[] {false, true},
                DualSimPolicy.computeTempDdsAllowedPerSlot(
                        2, 0, true, true,
                        new boolean[] {false, true}, new boolean[] {false, true}));

        // DDS data OFF -> [false, false]
        assertArrayEquals(new boolean[] {false, false},
                DualSimPolicy.computeTempDdsAllowedPerSlot(
                        2, 0, true, false,
                        new boolean[] {false, false}, new boolean[] {false, false}));

        // Dual-PS requires dualDataCapable + >=2 active SIMs + (UI_DDS_SWITCH_FEATURE or engineer prop)
        assertTrue(DualSimPolicy.computeDualPsEnabled(true, 2, true, null));
        assertFalse(DualSimPolicy.computeDualPsEnabled(true, 1, true, null));
        assertFalse(DualSimPolicy.computeDualPsEnabled(false, 2, true, null));
        assertTrue(DualSimPolicy.computeDualPsEnabled(true, 2, false, "1,test"));

        // MSIM format matches stock MsimSubModeManager
        assertEquals("MsimSubMode:DSDA;DsdaTxMode:TX_FULL",
                DualSimPolicy.formatMsimSubMode(
                        DualSimPolicy.MSIM_SUB_MODE_DSDA,
                        DualSimPolicy.DSDA_TX_MODE_TX_FULL));
        assertEquals("MsimSubMode:DSDA;DsdaTxMode:TX_SHARING",
                DualSimPolicy.formatMsimSubMode(
                        DualSimPolicy.MSIM_SUB_MODE_DSDA,
                        DualSimPolicy.DSDA_TX_MODE_TX_SHARING));
        assertEquals("MsimSubMode:DSDA;DsdaTxMode:TX_FASTSTREAM_GAIN",
                DualSimPolicy.formatMsimSubMode(
                        DualSimPolicy.MSIM_SUB_MODE_DSDA,
                        DualSimPolicy.DSDA_TX_MODE_TX_FASTSTREAM_GAIN));
        assertEquals("MsimSubMode:DSDA;DsdaTxMode:INVALID",
                DualSimPolicy.formatMsimSubMode(
                        DualSimPolicy.MSIM_SUB_MODE_DSDA,
                        DualSimPolicy.DSDA_TX_MODE_NONE));
        assertEquals("MsimSubMode:DSDS;DsdaTxMode:NONE",
                DualSimPolicy.formatMsimSubMode(
                        DualSimPolicy.MSIM_SUB_MODE_DSDS,
                        DualSimPolicy.DSDA_TX_MODE_INVALID_STOCK));
        assertEquals("MsimSubMode:DSDA ONGOING;DsdaTxMode:TX_FULL",
                DualSimPolicy.formatMsimSubMode(
                        DualSimPolicy.MSIM_SUB_MODE_DSDA_ONGOING,
                        DualSimPolicy.DSDA_TX_MODE_TX_FULL));
        assertEquals("MsimSubMode:DSDA ONGOING;DsdaTxMode:INVALID",
                DualSimPolicy.formatMsimSubMode(
                        DualSimPolicy.MSIM_SUB_MODE_DSDA_ONGOING,
                        DualSimPolicy.DSDA_TX_MODE_TX_FASTSTREAM_GAIN));
        assertEquals("MsimSubMode:INVALID;DsdaTxMode:INVALID",
                DualSimPolicy.formatMsimSubMode(
                        DualSimPolicy.MSIM_SUB_MODE_INVALID_STOCK,
                        DualSimPolicy.DSDA_TX_MODE_INVALID_STOCK));
    }

    @Test
    public void forwardedDsdaTxModeStaysInvalidUntilRealModemStateAndDrivesTempDdsPolicy() {
        DualSimPolicy.MsimSubModeTracker tracker = new DualSimPolicy.MsimSubModeTracker(2);
        assertFalse(tracker.hasForwarded());

        // Before first forward with empty vendor prop: stays INVALID like stock MsimSubModeManager
        DualSimPolicy.MsimResolution initRes = tracker.resolve("");
        assertFalse(initRes.fromModemForward);
        assertEquals("uninitialized", initRes.source);
        assertEquals(DualSimPolicy.MSIM_SUB_MODE_INVALID_STOCK, initRes.msimSubMode);
        assertEquals(DualSimPolicy.DSDA_TX_MODE_INVALID_STOCK, initRes.dsdaTxMode);
        assertEquals("MsimSubMode:INVALID;DsdaTxMode:INVALID", initRes.formatted);

        // Before first forward: accepts real vendor modem property ("<subMode>:<txMode>") if set
        DualSimPolicy.MsimResolution propRes = tracker.resolve("1:2");
        assertFalse(propRes.fromModemForward);
        assertEquals("vendor_prop", propRes.source);
        assertEquals("MsimSubMode:DSDA;DsdaTxMode:TX_SHARING", propRes.formatted);

        // Entering dual-SIM data service triggers an initial refresh request
        assertTrue(tracker.onSimOrServiceAvailabilityChanged(2, true));
        assertFalse(tracker.onSimOrServiceAvailabilityChanged(2, true));

        // Forwarded TX_FULL from VibeOSRfExposure overrides vendor property
        tracker.onForwarded(0, DualSimPolicy.MSIM_SUB_MODE_DSDA,
                DualSimPolicy.DSDA_TX_MODE_TX_FULL, -1, "response", 1000L);
        assertTrue(tracker.hasForwarded());
        DualSimPolicy.MsimResolution fwdFull = tracker.resolve("0:0");
        assertTrue(fwdFull.fromModemForward);
        assertEquals(0, fwdFull.lastSlot);
        assertEquals(DualSimPolicy.DSDA_TX_MODE_TX_FULL, fwdFull.dsdaTxMode);
        assertEquals("MsimSubMode:DSDA;DsdaTxMode:TX_FULL", fwdFull.formatted);

        // OplusPhoneSwitcherImpl:822-828 — without QTI smart temp-DDS, TX_FULL and
        // TX_FASTSTREAM_GAIN suppress telephony temp-DDS switch, while TX_SHARING/DSDS allow it
        assertFalse(DualSimPolicy.computeNonDdsCallDataPolicyEnabled(
                2, true, false, false, fwdFull.msimSubMode, fwdFull.dsdaTxMode));
        assertTrue(DualSimPolicy.computeNonDdsCallDataPolicyEnabled(
                2, true, false, true, fwdFull.msimSubMode, fwdFull.dsdaTxMode));

        tracker.onForwarded(1, DualSimPolicy.MSIM_SUB_MODE_DSDA,
                DualSimPolicy.DSDA_TX_MODE_TX_FASTSTREAM_GAIN, 0, "indication", 2000L);
        DualSimPolicy.MsimResolution fwdFast = tracker.resolve("");
        assertEquals("MsimSubMode:DSDA;DsdaTxMode:TX_FASTSTREAM_GAIN", fwdFast.formatted);
        assertFalse(DualSimPolicy.computeNonDdsCallDataPolicyEnabled(
                2, true, false, false, fwdFast.msimSubMode, fwdFast.dsdaTxMode));

        tracker.onForwarded(0, DualSimPolicy.MSIM_SUB_MODE_DSDA,
                DualSimPolicy.DSDA_TX_MODE_TX_SHARING, 0, "indication", 3000L);
        DualSimPolicy.MsimResolution fwdShare = tracker.resolve("");
        assertEquals("MsimSubMode:DSDA;DsdaTxMode:TX_SHARING", fwdShare.formatted);
        assertTrue(DualSimPolicy.computeNonDdsCallDataPolicyEnabled(
                2, true, false, false, fwdShare.msimSubMode, fwdShare.dsdaTxMode));

        // Removing a SIM invalidates published state (matching stock MsimSubModeManager)
        // and re-arms refresh when 2 SIMs return to data service
        assertFalse(tracker.onSimOrServiceAvailabilityChanged(1, false));
        DualSimPolicy.MsimResolution afterRemove = tracker.resolve("1:2");
        assertTrue(afterRemove.fromModemForward);
        assertEquals("MsimSubMode:INVALID;DsdaTxMode:INVALID", afterRemove.formatted);
        assertTrue(tracker.onSimOrServiceAvailabilityChanged(2, true));
    }

    @Test
    public void smart5gScreenOffMonitorMeasuresScreenOffTrafficOnlyAndStopsWhenIdle() {
        Smart5gPolicy.ScreenOffThroughputMonitor mon =
                new Smart5gPolicy.ScreenOffThroughputMonitor();

        // Scenario 1: Heavy streaming while screen-on (100 MB already transferred), then screen off
        // and idle -> 5 s sample measures 0 B/s, disables EN-DC, and stops polling (returns 0).
        long delay1 = mon.onScreenOff(100_000_000L, 10_000L);
        assertEquals(Smart5gPolicy.SCREEN_OFF_INITIAL_SAMPLE_MS, delay1);
        assertTrue(mon.isSamplePending());
        assertTrue(Smart5gPolicy.shouldEnableEndc(new Smart5gPolicy.EndcInput(
                true, false, false, 0, false, mon.effectiveBytesPerSec())));

        long nextIdle = mon.onSampleWindowElapsed(100_000_000L, 15_000L);
        assertEquals(0L, nextIdle);
        assertFalse(mon.isSamplePending());
        assertEquals(0L, mon.lastMeasuredBytesPerSec());
        assertFalse(Smart5gPolicy.shouldEnableEndc(new Smart5gPolicy.EndcInput(
                true, false, false, 0, false, mon.effectiveBytesPerSec())));

        // Scenario 2: Active background download starts right at screen-off (2 MB in 5 s = ~400 KB/s)
        // -> keeps EN-DC enabled and schedules 30 s follow-up; once transfer finishes -> disables EN-DC
        // and stops polling.
        mon.onScreenOn();
        assertEquals(Smart5gPolicy.SCREEN_OFF_INITIAL_SAMPLE_MS,
                mon.onScreenOff(100_000_000L, 20_000L));
        long nextActive = mon.onSampleWindowElapsed(102_000_000L, 25_000L);
        assertEquals(Smart5gPolicy.SCREEN_OFF_FOLLOWUP_SAMPLE_MS, nextActive);
        assertTrue(Smart5gPolicy.shouldEnableEndc(new Smart5gPolicy.EndcInput(
                true, false, false, 0, false, mon.effectiveBytesPerSec())));

        // 30 s later, only 10 KB transferred (~333 B/s) -> disables EN-DC and stops checking.
        long nextDone = mon.onSampleWindowElapsed(102_010_000L, 55_000L);
        assertEquals(0L, nextDone);
        assertFalse(Smart5gPolicy.shouldEnableEndc(new Smart5gPolicy.EndcInput(
                true, false, false, 0, false, mon.effectiveBytesPerSec())));

        // Scenario 3: TrafficStats UNSUPPORTED (-1) -> safely treats as idle and stops polling.
        mon.onScreenOff(-1L, 60_000L);
        assertEquals(0L, mon.onSampleWindowElapsed(-1L, 65_000L));
        assertEquals(0L, mon.effectiveBytesPerSec());
    }

    @Test
    public void parcelableSizeValidationRejectsMalformedBounds() {
        assertTrue(NrDualSimContract.isValidParcelableSize(8, 4, 12));
        assertTrue(NrDualSimContract.isValidParcelableSize(8, 16, 32));
        assertFalse(NrDualSimContract.isValidParcelableSize(8, 3, 32));
        assertFalse(NrDualSimContract.isValidParcelableSize(8, 0, 32));
        assertFalse(NrDualSimContract.isValidParcelableSize(8, -4, 32));
        assertFalse(NrDualSimContract.isValidParcelableSize(8, 25, 32));
        assertFalse(NrDualSimContract.isValidParcelableSize(8, Integer.MAX_VALUE, 32));
        assertFalse(NrDualSimContract.isValidParcelableSize(-1, 8, 32));
        assertFalse(NrDualSimContract.isValidParcelableSize(40, 4, 32));
    }
}

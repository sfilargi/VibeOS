/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.macan.refreshrate;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.android.server.display.mode.OplusRefreshRateConfig;

import org.junit.Test;

import java.io.File;
import java.io.StringReader;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public final class RefreshRatePolicyTest {

    private static final String SAMPLE_XML =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
            + "<filter-conf>\n"
            + "  <config defaultRateId=\"1-1-2-3\" disableViewOverrideDefault=\"false\" "
            + "enableAppSwitchBoost=\"true\" appSwitchBoostType=\"2\" "
            + "appSwitchBoostMaxTemperature=\"47\" maxrefreshsettings=\"3\" "
            + "enableFodHighRate=\"true\" />\n"
            + "  <item package=\"com.android.systemui\" rateId=\"3-1-2-3\" />\n"
            + "  <item package=\"com.example.video\" rateId=\"1-2-2-1\" disableViewOverride=\"true\" />\n"
            + "  <item package=\"com.example.fixed60\" rateId=\"2-2-2-2\" />\n"
            + "  <item package=\"com.example.maps\" rateId=\"2-2-2-3\" />\n"
            + "  <item package=\"com.example.game144\" rateId=\"4-0-0-4\" appreqfirst=\"true\" />\n"
            + "  <item package=\"com.example.game165\" rateId=\"7-1-2-7\" disableBoostForHome=\"true\" />\n"
            + "  <item package=\"com.example.multi\" rateId=\"1-1-2-3\" />\n"
            + "  <item package=\"com.example.multi\" activity=\".PlayerActivity\" rateId=\"2-2-2-2\" />\n"
            + "  <cameraOverride package=\"com.whatsapp\" />\n"
            + "  <enableAwlaysOriginal package=\"android.display.cts\" />\n"
            + "  <notSupportOverride package=\"com.example.locked\" />\n"
            + "</filter-conf>\n";

    private static final String SAMPLE_VRR_JSON =
            "[\n"
            + "  {\"filter_name\": \"oplus_adfr_config\"},\n"
            + "  {\n"
            + "    \"touch_idle\": true,\n"
            + "    \"timeout\": 2500,\n"
            + "    \"hw_nit_limit\": 110,\n"
            + "    \"blacklist\": [\"com.example.game165\"]\n"
            + "  }\n"
            + "]\n";

    private static final String SAMPLE_THERMAL_XML =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
            + "<sys_thermal_control_list>\n"
            + "  <featureConfigItem>\n"
            + "    <feature_enable_item booleanVal=\"true\" />\n"
            + "  </featureConfigItem>\n"
            + "  <thermalPolicyConfigItem>\n"
            + "    <globalPolicy>\n"
            + "      <globalPolicy>\n"
            + "        <gear_config tempGear=\"0\" refreshRate=\"0\" />\n"
            + "        <gear_config tempGear=\"8\" refreshRate=\"0\" />\n"
            + "        <gear_config tempGear=\"9\" refreshRate=\"3\" />\n"
            + "        <gear_config tempGear=\"10\" refreshRate=\"3\" />\n"
            + "        <gear_config tempGear=\"11\" refreshRate=\"1\" />\n"
            + "        <gear_config tempGear=\"12\" refreshRate=\"1\" />\n"
            + "        <gear_config tempGear=\"14\" refreshRate=\"1\" />\n"
            + "      </globalPolicy>\n"
            + "    </globalPolicy>\n"
            + "    <specific>\n"
            + "      <com.android.settings-com.android.systemui>\n"
            + "        <gear_config tempGear=\"8\" />\n"
            + "        <gear_config tempGear=\"9\" refreshRate=\"0\" />\n"
            + "        <gear_config tempGear=\"10\" refreshRate=\"3\" />\n"
            + "        <gear_config tempGear=\"11\" />\n"
            + "        <gear_config tempGear=\"12\" />\n"
            + "        <gear_config tempGear=\"14\" />\n"
            + "      </com.android.settings-com.android.systemui>\n"
            + "      <org.zwanoo.android.speedtest>\n"
            + "        <gear_config tempGear=\"3\" refreshRate=\"1\" />\n"
            + "        <gear_config tempGear=\"9\" refreshRate=\"1\" />\n"
            + "        <gear_config tempGear=\"10\" />\n"
            + "        <gear_config tempGear=\"11\" />\n"
            + "      </org.zwanoo.android.speedtest>\n"
            + "    </specific>\n"
            + "  </thermalPolicyConfigItem>\n"
            + "</sys_thermal_control_list>\n";

    @Test
    public void testRateIdConversion() {
        assertEquals(0f, OplusRefreshRateConfig.rateIdToHz(0), 0.01f);
        assertEquals(90f, OplusRefreshRateConfig.rateIdToHz(1), 0.01f);
        assertEquals(60f, OplusRefreshRateConfig.rateIdToHz(2), 0.01f);
        assertEquals(120f, OplusRefreshRateConfig.rateIdToHz(3), 0.01f);
        assertEquals(144f, OplusRefreshRateConfig.rateIdToHz(4), 0.01f);
        assertEquals(60f, OplusRefreshRateConfig.rateIdToHz(5), 0.01f);
        assertEquals(30f, OplusRefreshRateConfig.rateIdToHz(6), 0.01f);
        assertEquals(165f, OplusRefreshRateConfig.rateIdToHz(7), 0.01f);
        assertEquals(185f, OplusRefreshRateConfig.rateIdToHz(8), 0.01f);

        assertEquals(2, OplusRefreshRateConfig.hzToRateId(60f));
        assertEquals(1, OplusRefreshRateConfig.hzToRateId(90f));
        assertEquals(3, OplusRefreshRateConfig.hzToRateId(120f));
        assertEquals(4, OplusRefreshRateConfig.hzToRateId(144f));
        assertEquals(7, OplusRefreshRateConfig.hzToRateId(165f));
    }

    @Test
    public void testAutoStandardHighPerAppAndActivity() throws Exception {
        OplusRefreshRateConfig cfg =
                OplusRefreshRateConfig.parse(new StringReader(SAMPLE_XML), SAMPLE_VRR_JSON);

        // Unknown app follows defaultRateId="1-1-2-3": Auto=90, Standard=60, High=120.
        assertEquals(90f, resolve(cfg, OplusRefreshRateConfig.MODE_AUTO, "com.unknown.app", null), 0.01f);
        assertEquals(60f, resolve(cfg, OplusRefreshRateConfig.MODE_STANDARD, "com.unknown.app", null), 0.01f);
        assertEquals(120f, resolve(cfg, OplusRefreshRateConfig.MODE_HIGH, "com.unknown.app", null), 0.01f);

        // SystemUI (3-1-2-3): 120 in Auto & High, 60 in Standard.
        assertEquals(120f, resolve(cfg, OplusRefreshRateConfig.MODE_AUTO, "com.android.systemui", null), 0.01f);
        assertEquals(60f, resolve(cfg, OplusRefreshRateConfig.MODE_STANDARD, "com.android.systemui", null), 0.01f);
        assertEquals(120f, resolve(cfg, OplusRefreshRateConfig.MODE_HIGH, "com.android.systemui", null), 0.01f);

        // Video app (1-2-2-1): 90 in Auto & High, 60 in Standard; disableViewOverride=true.
        assertEquals(90f, resolve(cfg, OplusRefreshRateConfig.MODE_AUTO, "com.example.video", null), 0.01f);
        assertEquals(90f, resolve(cfg, OplusRefreshRateConfig.MODE_HIGH, "com.example.video", null), 0.01f);
        assertTrue(cfg.isDisableViewOverride("com.example.video", null));

        // Maps (2-2-2-3): 60 in Auto & Standard, 120 in High.
        assertEquals(60f, resolve(cfg, OplusRefreshRateConfig.MODE_AUTO, "com.example.maps", null), 0.01f);
        assertEquals(120f, resolve(cfg, OplusRefreshRateConfig.MODE_HIGH, "com.example.maps", null), 0.01f);

        // Whitelisted 144 Hz and 165 Hz games reach 144/165 in both Auto & High, 60 in Standard.
        assertEquals(144f, resolve(cfg, OplusRefreshRateConfig.MODE_AUTO, "com.example.game144", null), 0.01f);
        assertEquals(144f, resolve(cfg, OplusRefreshRateConfig.MODE_HIGH, "com.example.game144", null), 0.01f);
        assertEquals(60f, resolve(cfg, OplusRefreshRateConfig.MODE_STANDARD, "com.example.game144", null), 0.01f);
        assertTrue(cfg.isAppReqFirst("com.example.game144", null));

        assertEquals(165f, resolve(cfg, OplusRefreshRateConfig.MODE_AUTO, "com.example.game165", null), 0.01f);
        assertEquals(165f, resolve(cfg, OplusRefreshRateConfig.MODE_HIGH, "com.example.game165", null), 0.01f);
        assertEquals(60f, resolve(cfg, OplusRefreshRateConfig.MODE_STANDARD, "com.example.game165", null), 0.01f);

        // Per-activity rule overrides package rule (both short .PlayerActivity and FQCN).
        assertEquals(90f, resolve(cfg, OplusRefreshRateConfig.MODE_AUTO, "com.example.multi", ".MainActivity"), 0.01f);
        assertEquals(60f, resolve(cfg, OplusRefreshRateConfig.MODE_AUTO, "com.example.multi", ".PlayerActivity"), 0.01f);
        assertEquals(60f, resolve(cfg, OplusRefreshRateConfig.MODE_HIGH, "com.example.multi", "com.example.multi.PlayerActivity"), 0.01f);
    }

    @Test
    public void testScenesExemptionsBoostAndUserOverride() throws Exception {
        OplusRefreshRateConfig cfg =
                OplusRefreshRateConfig.parse(new StringReader(SAMPLE_XML), SAMPLE_VRR_JSON);

        // CTS package in <enableAwlaysOriginal> returns -1 (bypass to pure AOSP).
        assertEquals(-1f, resolve(cfg, OplusRefreshRateConfig.MODE_AUTO, "android.display.cts", null), 0.01f);
        assertEquals(-1f, resolve(cfg, OplusRefreshRateConfig.MODE_STANDARD, "android.display.cts", null), 0.01f);

        // Lockscreen runs at 60 Hz even in High mode (oplus.software.lockscreen.enable.standard_refresh_rate).
        assertEquals(60f, cfg.resolveTargetHz(
                OplusRefreshRateConfig.MODE_HIGH, false, true, Collections.emptyMap(),
                "com.android.systemui", null, true /* keyguard */, false, false, 35f, 165f), 0.01f);

        // Camera caps normal app to 60 Hz, but <cameraOverride> exempts com.whatsapp.
        assertEquals(60f, cfg.resolveTargetHz(
                OplusRefreshRateConfig.MODE_HIGH, false, true, Collections.emptyMap(),
                "com.unknown.camera", null, false, true /* camera */, false, 35f, 165f), 0.01f);
        assertEquals(120f, cfg.resolveTargetHz(
                OplusRefreshRateConfig.MODE_HIGH, false, true, Collections.emptyMap(),
                "com.whatsapp", null, false, true /* camera */, false, 35f, 165f), 0.01f);

        // App-switch boost lifts 60 Hz / 90 Hz app to 120 Hz when skin temp < 47 C, not at >= 47 C.
        assertEquals(120f, cfg.resolveTargetHz(
                OplusRefreshRateConfig.MODE_AUTO, false, true, Collections.emptyMap(),
                "com.example.fixed60", null, false, false, true /* boost */, 42f, 165f), 0.01f);
        assertEquals(60f, cfg.resolveTargetHz(
                OplusRefreshRateConfig.MODE_AUTO, false, true, Collections.emptyMap(),
                "com.example.fixed60", null, false, false, true /* boost */, 47f, 165f), 0.01f);

        // User override applies in High mode when overrideEnabled=true, NOT in Auto or Standard.
        Map<String, Integer> overrides = new HashMap<>();
        overrides.put("com.example.video", OplusRefreshRateConfig.RATE_ID_120);
        overrides.put("com.android.systemui", OplusRefreshRateConfig.RATE_ID_90);
        overrides.put("com.example.locked", OplusRefreshRateConfig.RATE_ID_60);
        assertEquals(120f, cfg.resolveTargetHz(
                OplusRefreshRateConfig.MODE_HIGH, false, true, overrides,
                "com.example.video", null, false, false, false, 35f, 165f), 0.01f);
        assertEquals(90f, cfg.resolveTargetHz(
                OplusRefreshRateConfig.MODE_HIGH, false, true, overrides,
                "com.android.systemui", null, false, false, false, 35f, 165f), 0.01f);
        // Unsupported (<notSupportOverride>) package ignores overrides.
        assertEquals(120f, cfg.resolveTargetHz(
                OplusRefreshRateConfig.MODE_HIGH, false, true, overrides,
                "com.example.locked", null, false, false, false, 35f, 165f), 0.01f);
        // Ignored when overrideEnabled=false or in Auto mode.
        assertEquals(90f, cfg.resolveTargetHz(
                OplusRefreshRateConfig.MODE_HIGH, false, false, overrides,
                "com.example.video", null, false, false, false, 35f, 165f), 0.01f);
        assertEquals(90f, cfg.resolveTargetHz(
                OplusRefreshRateConfig.MODE_AUTO, false, true, overrides,
                "com.example.video", null, false, false, false, 35f, 165f), 0.01f);

        // force60 overrides everything except CTS original-policy packages.
        assertEquals(60f, cfg.resolveTargetHz(
                OplusRefreshRateConfig.MODE_HIGH, true /* force60 */, true, overrides,
                "com.example.game165", null, false, false, true, 30f, 165f), 0.01f);
    }

    @Test
    public void testIdleTimeoutAndLowBrightnessFloor() throws Exception {
        OplusRefreshRateConfig cfg =
                OplusRefreshRateConfig.parse(new StringReader(SAMPLE_XML), SAMPLE_VRR_JSON);

        // Normal app at >= 110 nits in Auto/High -> 2500 ms idle drop.
        assertEquals(2500, cfg.resolveIdleTimeoutMs(
                OplusRefreshRateConfig.MODE_AUTO, false, false, "com.unknown.app", 150f));
        assertEquals(2500, cfg.resolveIdleTimeoutMs(
                OplusRefreshRateConfig.MODE_HIGH, false, false, "com.unknown.app", 110f));

        // Below 110 nits (hw_nit_limit) -> -1 (idle drop paused to prevent LTPS flicker).
        assertEquals(-1, cfg.resolveIdleTimeoutMs(
                OplusRefreshRateConfig.MODE_AUTO, false, false, "com.unknown.app", 109.5f));

        // Idle-blacklisted game -> -1 even at high brightness.
        assertEquals(-1, cfg.resolveIdleTimeoutMs(
                OplusRefreshRateConfig.MODE_HIGH, false, false, "com.example.game165", 400f));

        // Standard mode, force60, or active camera -> -1.
        assertEquals(-1, cfg.resolveIdleTimeoutMs(
                OplusRefreshRateConfig.MODE_STANDARD, false, false, "com.unknown.app", 400f));
        assertEquals(-1, cfg.resolveIdleTimeoutMs(
                OplusRefreshRateConfig.MODE_AUTO, true, false, "com.unknown.app", 400f));
        assertEquals(-1, cfg.resolveIdleTimeoutMs(
                OplusRefreshRateConfig.MODE_AUTO, false, true, "com.unknown.app", 400f));
    }

    @Test
    public void testHoraeGearHysteresisExactTripAndRelease() {
        OplusRefreshRateConfig.HoraeGearTracker tracker =
                new OplusRefreshRateConfig.HoraeGearTracker();
        OplusRefreshRateConfig.ThermalPolicy policy =
                OplusRefreshRateConfig.ThermalPolicy.createDefault();

        // Warm up to 42.9 C -> gear 8 -> uncapped.
        assertEquals(4, tracker.updateTempC(35.0f));
        assertEquals(0f, policy.resolveCapHz(tracker.getCurrentGear(), "com.unknown.app"), 0.01f);
        assertEquals(8, tracker.updateTempC(42.9f));
        assertEquals(0f, policy.resolveCapHz(tracker.getCurrentGear(), "com.unknown.app"), 0.01f);

        // Trip gear 9 at 43.0 C -> 90 Hz cap.
        assertEquals(9, tracker.updateTempC(43.0f));
        assertEquals(90f, policy.resolveCapHz(tracker.getCurrentGear(), "com.unknown.app"), 0.01f);

        // Hysteresis on fall: 42.0 C and 41.0 C remain at gear 9 (90 Hz); < 41.0 C releases to gear 8.
        assertEquals(9, tracker.updateTempC(42.0f));
        assertEquals(90f, policy.resolveCapHz(tracker.getCurrentGear(), "com.unknown.app"), 0.01f);
        assertEquals(9, tracker.updateTempC(41.0f));
        assertEquals(90f, policy.resolveCapHz(tracker.getCurrentGear(), "com.unknown.app"), 0.01f);
        assertEquals(8, tracker.updateTempC(40.9f));
        assertEquals(0f, policy.resolveCapHz(tracker.getCurrentGear(), "com.unknown.app"), 0.01f);

        // Rise again into gear 9 (43 C), gear 10 (45 C), and gear 11 (47 C -> 60 Hz cap).
        assertEquals(9, tracker.updateTempC(43.0f));
        assertEquals(90f, policy.resolveCapHz(tracker.getCurrentGear(), "com.unknown.app"), 0.01f);
        assertEquals(10, tracker.updateTempC(46.9f));
        assertEquals(90f, policy.resolveCapHz(tracker.getCurrentGear(), "com.unknown.app"), 0.01f);
        assertEquals(11, tracker.updateTempC(47.0f));
        assertEquals(60f, policy.resolveCapHz(tracker.getCurrentGear(), "com.unknown.app"), 0.01f);

        // Hysteresis on fall from gear 11: 46.0 C and 45.0 C remain at gear 11 (60 Hz);
        // < 45.0 C drops to gear 10 (90 Hz), 43.0 C stays gear 10, < 43.0 C drops to gear 9 (90 Hz),
        // and < 41.0 C releases to gear 8 (uncapped).
        assertEquals(11, tracker.updateTempC(46.0f));
        assertEquals(60f, policy.resolveCapHz(tracker.getCurrentGear(), "com.unknown.app"), 0.01f);
        assertEquals(11, tracker.updateTempC(45.0f));
        assertEquals(60f, policy.resolveCapHz(tracker.getCurrentGear(), "com.unknown.app"), 0.01f);
        assertEquals(10, tracker.updateTempC(44.9f));
        assertEquals(90f, policy.resolveCapHz(tracker.getCurrentGear(), "com.unknown.app"), 0.01f);
        assertEquals(10, tracker.updateTempC(43.0f));
        assertEquals(90f, policy.resolveCapHz(tracker.getCurrentGear(), "com.unknown.app"), 0.01f);
        assertEquals(9, tracker.updateTempC(42.9f));
        assertEquals(90f, policy.resolveCapHz(tracker.getCurrentGear(), "com.unknown.app"), 0.01f);
        // Hysteresis reset on horae disconnect clears prior falling-edge state.
        assertEquals(9, tracker.updateTempC(43.0f));
        tracker.reset();
        assertEquals(-1, tracker.getCurrentGear());
        assertEquals(8, tracker.updateTempC(41.5f));
    }

    @Test
    public void testNonShellThermalFallbackAggregatesWithoutOscillation() {
        OplusRefreshRateConfig.NonShellThermalFallbackTracker fallback =
                new OplusRefreshRateConfig.NonShellThermalFallbackTracker();
        assertEquals(-1, fallback.getCurrentGear());

        // Sensor A goes critical -> gear 11 (60 Hz).
        assertEquals(11, fallback.updateSensor("sys-therm-0", true));
        // Sensor B reports non-critical -> must stay at gear 11 (no oscillation).
        assertEquals(11, fallback.updateSensor("sys-therm-1", false));
        // Sensor B also goes critical -> still gear 11.
        assertEquals(11, fallback.updateSensor("sys-therm-1", true));
        // Sensor A cools down while sensor B is still critical -> stays gear 11.
        assertEquals(11, fallback.updateSensor("sys-therm-0", false));
        // Sensor B cools down -> all non-shell sensors non-critical -> releases to -1.
        assertEquals(-1, fallback.updateSensor("sys-therm-1", false));

        // Reset on horae connect/disconnect clears tracked sensors.
        assertEquals(11, fallback.updateSensor("sys-therm-0", true));
        fallback.reset();
        assertEquals(-1, fallback.getCurrentGear());
    }

    @Test
    public void testThermalPolicyGlobalAndSpecificOverrides() throws Exception {
        OplusRefreshRateConfig.ThermalPolicy tp =
                OplusRefreshRateConfig.ThermalPolicy.parse(new StringReader(SAMPLE_THERMAL_XML));
        assertTrue(tp.isEnabled());

        // Normal app uses <globalPolicy>: gear 0..8 uncapped, 9..10 -> 90 Hz, 11+ -> 60 Hz.
        assertEquals(0f, tp.resolveCapHz(-1, "com.unknown.app"), 0.01f);
        assertEquals(0f, tp.resolveCapHz(8, "com.unknown.app"), 0.01f);
        assertEquals(90f, tp.resolveCapHz(9, "com.unknown.app"), 0.01f);
        assertEquals(90f, tp.resolveCapHz(10, "com.unknown.app"), 0.01f);
        assertEquals(60f, tp.resolveCapHz(11, "com.unknown.app"), 0.01f);
        assertEquals(60f, tp.resolveCapHz(13, "com.unknown.app"), 0.01f);

        // <specific> com.android.settings stays uncapped at gear 9, 90 Hz at gear 10,
        // inherits 60 Hz at gear 11..14 (including floorEntry at gear 13).
        assertEquals(0f, tp.resolveCapHz(9, "com.android.settings"), 0.01f);
        assertEquals(90f, tp.resolveCapHz(10, "com.android.settings"), 0.01f);
        assertEquals(60f, tp.resolveCapHz(11, "com.android.settings"), 0.01f);
        assertEquals(60f, tp.resolveCapHz(13, "com.android.settings"), 0.01f);

        // <specific> speedtest caps at 60 Hz from gear 3..9, inherits 90 Hz at 10, 60 Hz at 11+.
        assertEquals(0f, tp.resolveCapHz(2, "org.zwanoo.android.speedtest"), 0.01f);
        assertEquals(60f, tp.resolveCapHz(3, "org.zwanoo.android.speedtest"), 0.01f);
        assertEquals(60f, tp.resolveCapHz(9, "org.zwanoo.android.speedtest"), 0.01f);
        assertEquals(90f, tp.resolveCapHz(10, "org.zwanoo.android.speedtest"), 0.01f);
        assertEquals(60f, tp.resolveCapHz(11, "org.zwanoo.android.speedtest"), 0.01f);
    }

    @Test
    public void testStockBinarySwitchTargetsDefaultsFilteringAndMigration() throws Exception {
        OplusRefreshRateConfig fwCfg =
                OplusRefreshRateConfig.parse(new StringReader(SAMPLE_XML), SAMPLE_VRR_JSON);
        RefreshRatePolicyHelper.AppConfigCatalog uiCat =
                RefreshRatePolicyHelper.parseCatalog(new StringReader(SAMPLE_XML));

        // Stock macan binary switch targets (choiceModeRate=120, isLowRefreshRatePhone=false):
        // - 60 Hz app (2-2-2-2) -> [120, 60], default OFF
        // - 90 Hz app (1-2-2-1) -> [120, 90], default OFF
        // - 120 Hz app (3-1-2-3) & unlisted app -> [120, 90], default ON
        assertArrayEquals(new int[]{120, 60}, uiCat.getSwitchTargets("com.example.fixed60"));
        assertArrayEquals(new int[]{120, 90}, uiCat.getSwitchTargets("com.example.video"));
        assertArrayEquals(new int[]{120, 90}, uiCat.getSwitchTargets("com.android.systemui"));
        assertArrayEquals(new int[]{120, 90}, uiCat.getSwitchTargets("com.unknown.app"));

        assertFalse(uiCat.isSwitchChecked("com.example.fixed60", Collections.emptyMap()));
        assertFalse(uiCat.isSwitchChecked("com.example.video", Collections.emptyMap()));
        assertTrue(uiCat.isSwitchChecked("com.android.systemui", Collections.emptyMap()));
        assertTrue(uiCat.isSwitchChecked("com.unknown.app", Collections.emptyMap()));

        // Toggle semantics match stock ScreenRefreshAppPreference.applyOverride(boolean).
        String raw = "";
        raw = uiCat.toggleOverride(raw, "com.example.fixed60", true);   // -> 120 Hz (id 3)
        raw = uiCat.toggleOverride(raw, "com.example.video", true);     // -> 120 Hz (id 3)
        raw = uiCat.toggleOverride(raw, "com.android.systemui", false); // -> 90 Hz (id 1)
        assertEquals("com.android.systemui=1;com.example.fixed60=3;com.example.video=3", raw);

        Map<String, Integer> toggled = RefreshRatePolicyHelper.parseOverrideMap(raw);
        assertTrue(uiCat.isSwitchChecked("com.example.fixed60", toggled));
        assertTrue(uiCat.isSwitchChecked("com.example.video", toggled));
        assertFalse(uiCat.isSwitchChecked("com.android.systemui", toggled));

        // Toggling fixed60 back OFF writes 60 Hz (id 2), matching stock offTarget=60.
        raw = uiCat.toggleOverride(raw, "com.example.fixed60", false);
        assertEquals("com.android.systemui=1;com.example.fixed60=2;com.example.video=3", raw);

        // Filtering matches stock ScreenRefreshRateAppPreLoad + OplusRefreshRateConfigs:
        // excludes com.oplus.camera, games, 144/165 Hz games, <notSupportOverride>, and CTS.
        assertFalse(uiCat.isUnsupportedForOverride("com.example.video", false));
        assertTrue(uiCat.isUnsupportedForOverride("com.example.video", true /* game */));
        assertTrue(uiCat.isUnsupportedForOverride("com.oplus.camera", false));
        assertTrue(uiCat.isUnsupportedForOverride("com.example.game144", false));
        assertTrue(uiCat.isUnsupportedForOverride("com.example.game165", false));
        assertTrue(uiCat.isUnsupportedForOverride("android.display.cts", false));
        assertTrue(uiCat.isUnsupportedForOverride("com.example.locked", false));

        // Migration of legacy 4-option override map:
        // - com.android.systemui=2 (old 60 Hz on 120 Hz app) -> 1 (90 Hz, stock OFF)
        // - com.example.fixed60=1 (old 90 Hz on 60 Hz app) -> 2 (60 Hz, stock OFF)
        // - com.example.video=3 (120 Hz) -> stays 3 (stock ON)
        // - com.oplus.camera=2, com.example.game165=2, android.display.cts=2, com.example.locked=2 -> dropped
        String legacy = "android.display.cts=2;com.android.systemui=2;com.example.fixed60=1;"
                + "com.example.game165=2;com.example.locked=2;com.example.video=3;com.oplus.camera=2";
        String expectedMigrated = "com.android.systemui=1;com.example.fixed60=2;com.example.video=3";
        assertEquals(expectedMigrated, uiCat.migrateOverrideMap(legacy));

        // Framework and UI migrations agree identically.
        Map<String, Integer> fwNorm =
                fwCfg.normalizeUserOverrides(OplusRefreshRateConfig.parseUserOverrideMap(legacy));
        Map<String, Integer> uiNorm =
                RefreshRatePolicyHelper.parseOverrideMap(uiCat.migrateOverrideMap(legacy));
        assertEquals(fwNorm, uiNorm);

        // Non-extreme game packages passed via extraUnsupportedPackages are dropped on migration.
        String legacyWithGame = legacy + ";com.example.game90=3";
        assertEquals(expectedMigrated, uiCat.migrateOverrideMap(
                legacyWithGame, Collections.singleton("com.example.game90")));
    }

    @Test
    public void testStockMacanConfigFilesWhenPresent() throws Exception {
        String xmlPath = System.getProperty("refresh.xml", "");
        String jsonPath = System.getProperty("vrr.json", "");
        if (!xmlPath.isEmpty() && new File(xmlPath).isFile()
                && !jsonPath.isEmpty() && new File(jsonPath).isFile()) {
            OplusRefreshRateConfig cfg = OplusRefreshRateConfig.loadFromFiles(xmlPath, jsonPath);
            // Stock macan refresh_rate_config.xml has 2162 items, 3 cameraOverride, 7 CTS original.
            assertTrue("expected >1500 package items, got " + cfg.getPackageItemCount(),
                    cfg.getPackageItemCount() > 1500);
            assertEquals(3, cfg.getCameraOverrideExemptPackages().size());
            assertTrue(cfg.isCameraOverrideExempt("com.whatsapp"));
            assertTrue(cfg.isCameraOverrideExempt("com.tencent.mm"));
            assertTrue(cfg.isCameraOverrideExempt("com.tencent.mobileqq"));
            assertTrue(cfg.getOriginalPolicyPackages().size() >= 7);
            assertTrue(cfg.isOriginalPolicyPackage("android.display.cts"));
            assertTrue(cfg.isOriginalPolicyPackage("android.gameframerate.cts"));
            assertTrue(cfg.isOriginalPolicyPackage("com.android.cts.graphics.displaymode"));

            // Stock defaultRateId="1-1-2-3", appSwitchBoostMaxTemperature=47, maxrefreshsettings=3.
            assertEquals(OplusRefreshRateConfig.RATE_ID_90,
                    cfg.getDefaultRateIdForMode(OplusRefreshRateConfig.MODE_AUTO));
            assertEquals(OplusRefreshRateConfig.RATE_ID_60,
                    cfg.getDefaultRateIdForMode(OplusRefreshRateConfig.MODE_STANDARD));
            assertEquals(OplusRefreshRateConfig.RATE_ID_120,
                    cfg.getDefaultRateIdForMode(OplusRefreshRateConfig.MODE_HIGH));
            assertEquals(47, cfg.getAppSwitchBoostMaxTemp());
            assertEquals(3, cfg.getMaxRefreshSettings());

            // Stock oplus_vrr_config.json: touch_idle=true, timeout=2500, hw_nit_limit=110,
            // 105 blacklist entries (103 unique packages due to 2 duplicates in stock JSON).
            assertTrue(cfg.isTouchIdleEnabled());
            assertEquals(2500, cfg.getIdleTimeoutMs());
            assertEquals(110f, cfg.getHwNitLimit(), 0.01f);
            assertEquals(103, cfg.getIdleBlacklistCount());
            assertTrue(cfg.isIdleBlacklisted("com.miHoYo.Yuanshen"));
            assertTrue(cfg.isIdleBlacklisted("com.tencent.tmgp.sgame"));
        }

        String thermalPath = System.getProperty("thermal.xml", "");
        if (!thermalPath.isEmpty() && new File(thermalPath).isFile()) {
            OplusRefreshRateConfig.ThermalPolicy tp =
                    OplusRefreshRateConfig.ThermalPolicy.loadFromFile(thermalPath);
            assertTrue(tp.isEnabled());
            assertEquals(20, tp.getGlobalGearCount());
            // Global macan thermal refresh-rate caps: 0..8 uncapped, 9..10 -> 90 Hz, 11..19 -> 60 Hz.
            assertEquals(0f, tp.resolveCapHz(8, "com.unknown.app"), 0.01f);
            assertEquals(90f, tp.resolveCapHz(9, "com.unknown.app"), 0.01f);
            assertEquals(90f, tp.resolveCapHz(10, "com.unknown.app"), 0.01f);
            assertEquals(60f, tp.resolveCapHz(11, "com.unknown.app"), 0.01f);
            assertEquals(60f, tp.resolveCapHz(19, "com.unknown.app"), 0.01f);
            // Specific stock macan overrides in sys_thermal_control_config.xml:
            assertEquals(0f, tp.resolveCapHz(9, "com.android.settings"), 0.01f);
            assertEquals(90f, tp.resolveCapHz(10, "com.android.settings"), 0.01f);
            assertEquals(60f, tp.resolveCapHz(11, "com.android.settings"), 0.01f);
            assertEquals(0f, tp.resolveCapHz(9, "com.android.systemui"), 0.01f);
            assertEquals(90f, tp.resolveCapHz(10, "com.android.systemui"), 0.01f);
            assertEquals(60f, tp.resolveCapHz(11, "com.android.systemui"), 0.01f);
            assertEquals(60f, tp.resolveCapHz(3, "org.zwanoo.android.speedtest"), 0.01f);
            assertEquals(90f, tp.resolveCapHz(10, "org.zwanoo.android.speedtest"), 0.01f);
            assertEquals(60f, tp.resolveCapHz(11, "org.zwanoo.android.speedtest"), 0.01f);
        }
    }

    private static float resolve(OplusRefreshRateConfig cfg, int mode, String pkg, String act) {
        return cfg.resolveTargetHz(
                mode, false, true, Collections.emptyMap(), pkg, act,
                false, false, false, 35f, 165f);
    }
}

/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.macan.refreshrate;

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
        overrides.put("com.android.systemui", OplusRefreshRateConfig.RATE_ID_60);
        assertEquals(120f, cfg.resolveTargetHz(
                OplusRefreshRateConfig.MODE_HIGH, false, true, overrides,
                "com.example.video", null, false, false, false, 35f, 165f), 0.01f);
        assertEquals(60f, cfg.resolveTargetHz(
                OplusRefreshRateConfig.MODE_HIGH, false, true, overrides,
                "com.android.systemui", null, false, false, false, 35f, 165f), 0.01f);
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
    public void testUiHelperOverrideSerializationAndCatalog() throws Exception {
        String raw = "";
        raw = RefreshRatePolicyHelper.updateOverride(raw, "com.b.app", RefreshRatePolicyHelper.RATE_ID_60);
        raw = RefreshRatePolicyHelper.updateOverride(raw, "com.a.app", RefreshRatePolicyHelper.RATE_ID_120);
        assertEquals("com.a.app=3;com.b.app=2", raw);

        // Framework and UI parsers agree identically.
        Map<String, Integer> fwMap = OplusRefreshRateConfig.parseUserOverrideMap(raw);
        Map<String, Integer> uiMap = RefreshRatePolicyHelper.parseOverrideMap(raw);
        assertEquals(fwMap, uiMap);

        // Resetting a single package removes it cleanly.
        raw = RefreshRatePolicyHelper.updateOverride(
                raw, "com.a.app", RefreshRatePolicyHelper.RATE_ID_UNSPECIFIED);
        assertEquals("com.b.app=2", raw);

        // Catalog classifies 144/165 Hz games & CTS packages as unsupported for 60/90/120 override.
        RefreshRatePolicyHelper.AppConfigCatalog cat =
                RefreshRatePolicyHelper.parseCatalog(new StringReader(SAMPLE_XML));
        assertEquals(120, cat.getDefaultHighHz("com.unknown.app"));
        assertEquals(90, cat.getDefaultHighHz("com.example.video"));
        assertEquals(60, cat.getDefaultHighHz("com.example.fixed60"));
        assertFalse(cat.isUnsupportedForOverride("com.example.video"));
        assertTrue(cat.isUnsupportedForOverride("com.example.game144"));
        assertTrue(cat.isUnsupportedForOverride("com.example.game165"));
        assertTrue(cat.isUnsupportedForOverride("android.display.cts"));
    }

    @Test
    public void testStockMacanConfigFilesWhenPresent() throws Exception {
        String xmlPath = System.getProperty("refresh.xml", "");
        String jsonPath = System.getProperty("vrr.json", "");
        if (xmlPath.isEmpty() || !new File(xmlPath).isFile()
                || jsonPath.isEmpty() || !new File(jsonPath).isFile()) {
            return;
        }

        OplusRefreshRateConfig cfg = OplusRefreshRateConfig.loadFromFiles(xmlPath, jsonPath);
        // Stock macan refresh_rate_config.xml has 2163 items, 3 cameraOverride, 7 CTS original.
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

    private static float resolve(OplusRefreshRateConfig cfg, int mode, String pkg, String act) {
        return cfg.resolveTargetHz(
                mode, false, true, Collections.emptyMap(), pkg, act,
                false, false, false, 35f, 165f);
    }
}

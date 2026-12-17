/*
 * Copyright (C) 2026 The VibeOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.server.display.color;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.android.server.display.color.OplusColorTemperatureMath.AmbientToneFilter;
import com.android.server.display.color.OplusColorTemperatureMath.EyeProtectProfile;
import com.android.server.display.color.OplusColorTemperatureMath.LinearSpline;
import com.android.server.display.color.OplusColorTemperatureMath.MonotoneCubicSpline;
import com.android.server.display.color.OplusColorTemperatureMath.SensorLockConfig;

import org.junit.Test;

public class OplusColorTemperatureMathTest {

    // Exact stock p_7_a0020_cm2_standard_eyeprotect_data.xml (Pro mode 301).
    private static final String STOCK_MODE_301_XML =
            "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n"
            + "<root>\n"
            + "  <Color_Temp>2392,2627,2868,3137,3430,3739,4076,4427,4768,5080,5465,5857,"
            + "6176,6526,6899,7122,7401,7698,7996,8310,8653,9017,9397,9768,10156</Color_Temp>\n"
            + "  <Red>1000,1000,1000,1000,1000,1000,1000,1000,1000,1000,1000,1000,"
            + "1000,1000,1000,985,970,955,945,935,925,915,905,895,885</Red>\n"
            + "  <Green>705,740,770,800,830,855,880,900,920,935,950,965,"
            + "975,985,1000,980,970,955,945,935,925,915,910,905,900</Green>\n"
            + "  <Blue>345,400,455,515,575,630,685,740,785,825,870,910,"
            + "940,970,1000,1000,1000,1000,1000,1000,1000,1000,1000,1000,1000</Blue>\n"
            + "  <Default>6899</Default>\n"
            + "</root>";

    // Exact stock p_7_a0020_cm2_vivid_standard_eyeprotect_data.xml (Natural mode 303).
    private static final String STOCK_MODE_303_XML =
            "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n"
            + "<root>\n"
            + "  <Color_Temp>2372,2649,2983,3304,3652,3995,4307,4649,4968,5310,5655,6036,"
            + "6440,6769,7073,7435,7735,8047,8451,8827,9223,9644,10152</Color_Temp>\n"
            + "  <Red>1000,1000,1000,1000,1000,1000,1000,1000,1000,1000,1000,1000,"
            + "1000,1000,1000,1000,980,965,950,935,925,910,900</Red>\n"
            + "  <Green>700,740,780,815,845,870,890,910,925,940,955,965,"
            + "975,985,990,1000,985,970,960,950,940,930,920</Green>\n"
            + "  <Blue>330,395,465,530,595,650,700,745,785,825,860,895,"
            + "930,955,975,1000,1000,1000,1000,1000,1000,1000,1000</Blue>\n"
            + "  <Default>7435</Default>\n"
            + "</root>";

    // Exact stock p_7_a0020_sensor_lock.xml excerpt.
    private static final String STOCK_SENSOR_LOCK_XML =
            "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n"
            + "<root>\n"
            + "  <Comfortable_Rhythm_Curve_Config>\n"
            + "    <Comfortable_Rhythm_Temperature_Day_Curve>\n"
            + "      <Lock_Lux>30</Lock_Lux>\n"
            + "      <Lock_Cct>5300</Lock_Cct>\n"
            + "    </Comfortable_Rhythm_Temperature_Day_Curve>\n"
            + "  </Comfortable_Rhythm_Curve_Config>\n"
            + "  <Intelligent_Temperature_Algorithm_Config>\n"
            + "    <Hbm_Lux>07775</Hbm_Lux>\n"
            + "    <Hbm_Cct>078</Hbm_Cct>\n"
            + "  </Intelligent_Temperature_Algorithm_Config>\n"
            + "</root>";

    @Test
    public void testDevInfoPanelIdParsing() {
        String stockDevInfo =
                "Device version:\t\tA0020\n"
                + "Device manufacture:\t\tP_7\n";
        assertEquals("p_7_a0020", OplusColorTemperatureMath.parsePanelIdFromDevInfo(stockDevInfo));
        assertEquals("boe_nt37705_v1", OplusColorTemperatureMath.parsePanelIdFromDevInfo(
                "Device manufacture: BOE\nDevice version: NT37705-V1\n"));
        assertEquals("p_7_a0020", OplusColorTemperatureMath.parsePanelIdFromDevInfo(
                "Device manufacture: P  7\r\nDevice version: A0020\r\n"));
        assertNull(OplusColorTemperatureMath.parsePanelIdFromDevInfo(null));
        assertNull(OplusColorTemperatureMath.parsePanelIdFromDevInfo(""));
        assertNull(OplusColorTemperatureMath.parsePanelIdFromDevInfo("Device version: A0020\n"));
        assertNull(OplusColorTemperatureMath.parsePanelIdFromDevInfo("Device manufacture: P_7\n"));
    }

    @Test
    public void testModeToEyeProtectFilenameMapping() {
        assertEquals("p_7_a0020_cm2_vivid_standard_eyeprotect_data.xml",
                OplusColorTemperatureMath.eyeProtectFilenameForMode("p_7_a0020", 303));
        assertEquals("p_7_a0020_cm2_standard_eyeprotect_data.xml",
                OplusColorTemperatureMath.eyeProtectFilenameForMode("p_7_a0020", 301));
        assertEquals("p_7_a0020_cm2_vivid_enhance_eyeprotect_data.xml",
                OplusColorTemperatureMath.eyeProtectFilenameForMode("p_7_a0020", 307));
        assertEquals("p_7_a0020_eyeprotect_data.xml",
                OplusColorTemperatureMath.eyeProtectFilenameForMode("p_7_a0020", 0));
        assertEquals("/my_product/vendor/etc/p_7_a0020_sensor_lock.xml",
                OplusColorTemperatureMath.sensorLockPathForPanel("p_7_a0020"));
    }

    @Test
    public void testEyeProtectXmlParsingAndSplineSelection() throws Exception {
        EyeProtectProfile p301 = OplusColorTemperatureMath.parseEyeProtectXml(STOCK_MODE_301_XML);
        assertEquals(6899, p301.defaultCct);
        assertEquals(25, p301.pointCount);
        // Stock AOSP Spline.createSpline(): Blue is non-decreasing -> MonotoneCubicSpline;
        // Red & Green decrease past Default -> LinearSpline.
        assertTrue(p301.blueSpline instanceof MonotoneCubicSpline);
        assertTrue(p301.redSpline instanceof LinearSpline);
        assertTrue(p301.greenSpline instanceof LinearSpline);

        assertArrayEquals(new int[]{1000, 1000, 1000}, p301.evaluateRgb(6899));
        assertArrayEquals(new int[]{1000, 950, 870}, p301.evaluateRgb(5465));

        EyeProtectProfile p303 = OplusColorTemperatureMath.parseEyeProtectXml(STOCK_MODE_303_XML);
        assertEquals(7435, p303.defaultCct);
        assertArrayEquals(new int[]{1000, 1000, 1000}, p303.evaluateRgb(7435));
        assertArrayEquals(new int[]{1000, 940, 825}, p303.evaluateRgb(5310));
        assertArrayEquals(new int[]{925, 940, 1000}, p303.evaluateRgb(9223));
        // Input clamped at 9500 K.
        assertArrayEquals(p303.evaluateRgb(9500), p303.evaluateRgb(12000));

        // Missing <Default> must throw rather than substituting a fallback constant.
        try {
            OplusColorTemperatureMath.parseEyeProtectXml(
                    "<root><Color_Temp>3000,6000</Color_Temp><Red>1000,1000</Red>"
                    + "<Green>900,1000</Green><Blue>800,1000</Blue></root>");
            fail("Expected exception for missing <Default>");
        } catch (IllegalArgumentException expected) {
            // expected
        }
    }

    @Test
    public void testSensorLockXmlParsingWithLeadingZeros() throws Exception {
        SensorLockConfig cfg =
                OplusColorTemperatureMath.parseSensorLockXml(STOCK_SENSOR_LOCK_XML);
        assertEquals(30.0f, cfg.lockLux, 1e-4f);
        assertEquals(70.0f, cfg.unlockLux, 1e-4f);
        assertEquals(5300, cfg.lockCct);
        assertEquals(7775, cfg.hbmLux);
        assertEquals(78, cfg.hbmCct);

        // Incomplete XML must throw rather than substituting defaults.
        try {
            OplusColorTemperatureMath.parseSensorLockXml("<root></root>");
            fail("Expected exception for incomplete sensor_lock XML");
        } catch (IllegalArgumentException expected) {
            // expected
        }
    }

    @Test
    public void testWarmCoolPresetsAndSliderLevel() throws Exception {
        assertArrayEquals(new int[]{944, 984, 1000},
                OplusColorTemperatureMath.parseEyeprotectRgb("944,984,1000,1,1"));
        assertArrayEquals(new int[]{1000, 1000, 1000},
                OplusColorTemperatureMath.parseEyeprotectRgb("1000,1000,1000,1,1"));
        assertArrayEquals(new int[]{1000, 980, 928},
                OplusColorTemperatureMath.parseEyeprotectRgb("1000,980,928,1,1"));
        // Out-of-range clamped to [900, 1000].
        assertArrayEquals(new int[]{900, 950, 1000},
                OplusColorTemperatureMath.parseEyeprotectRgb("500,950,1200"));
        assertNull(OplusColorTemperatureMath.parseEyeprotectRgb(null));
        assertNull(OplusColorTemperatureMath.parseEyeprotectRgb("bad"));

        assertEquals(OplusColorTemperatureMath.BALL_MODE_COOLER,
                OplusColorTemperatureMath.detectBallMode(new int[]{944, 984, 1000}));
        assertEquals(OplusColorTemperatureMath.BALL_MODE_DEFAULT,
                OplusColorTemperatureMath.detectBallMode(new int[]{1000, 1000, 1000}));
        assertEquals(OplusColorTemperatureMath.BALL_MODE_WARMER,
                OplusColorTemperatureMath.detectBallMode(new int[]{1000, 980, 928}));
        assertEquals(OplusColorTemperatureMath.BALL_MODE_CUSTOM,
                OplusColorTemperatureMath.detectBallMode(new int[]{970, 990, 960}));

        // levelToCct / cctToLevel round-trip.
        assertEquals(9500, OplusColorTemperatureMath.levelToCct(0.0f, 7435));
        assertEquals(7435, OplusColorTemperatureMath.levelToCct(0.17f, 7435));
        assertEquals(6465, OplusColorTemperatureMath.levelToCct(0.34f, 7435));
        assertEquals(0.17f, OplusColorTemperatureMath.cctToLevel(7435, 7435), 1e-4f);
        assertEquals(0.0f, OplusColorTemperatureMath.cctToLevel(9500, 7435), 1e-4f);
        assertEquals(0.34f, OplusColorTemperatureMath.cctToLevel(6465, 7435), 1e-4f);

        EyeProtectProfile p303 = OplusColorTemperatureMath.parseEyeProtectXml(STOCK_MODE_303_XML);
        // Default state -> identity.
        assertArrayEquals(new int[]{1000, 1000, 1000},
                OplusColorTemperatureMath.computeManualWarmCoolRgb(p303, null, 0.17f));
        // Preset only.
        assertArrayEquals(new int[]{1000, 980, 928},
                OplusColorTemperatureMath.computeManualWarmCoolRgb(
                        p303, "1000,980,928,1,1", 0.17f));
        // Slider only (warmer end -> 6465 K on mode 303).
        int[] warmSlider = OplusColorTemperatureMath.computeManualWarmCoolRgb(
                p303, "1000,1000,1000,1,1", 0.34f);
        assertEquals(1000, warmSlider[0]);
        assertTrue(warmSlider[2] < 950 && warmSlider[2] > 910);
    }

    @Test
    public void testAmbientToScreenCurveAndHbmOffset() throws Exception {
        SensorLockConfig cfg =
                OplusColorTemperatureMath.parseSensorLockXml(STOCK_SENSOR_LOCK_XML);

        // transX continuity at x = 36: sqrt(36) == 6.0 and (6 + 54)/10 == 6.0.
        assertEquals(6.0f, OplusColorTemperatureMath.transX(36f), 1e-5f);
        assertEquals(5.0f, OplusColorTemperatureMath.transX(25f), 1e-5f);

        // Exact stock curve anchors.
        assertEquals(5329, OplusColorTemperatureMath.mapAmbientToScreenCct(2500f, 500f, cfg));
        assertEquals(5329, OplusColorTemperatureMath.mapAmbientToScreenCct(1800f, 500f, cfg));
        assertEquals(5400, OplusColorTemperatureMath.mapAmbientToScreenCct(4000f, 500f, cfg));
        assertEquals(5888, OplusColorTemperatureMath.mapAmbientToScreenCct(5000f, 500f, cfg));
        assertEquals(6604, OplusColorTemperatureMath.mapAmbientToScreenCct(6000f, 500f, cfg));
        assertEquals(6901, OplusColorTemperatureMath.mapAmbientToScreenCct(6500f, 500f, cfg));
        assertEquals(7310, OplusColorTemperatureMath.mapAmbientToScreenCct(7500f, 500f, cfg));
        assertEquals(7515, OplusColorTemperatureMath.mapAmbientToScreenCct(9500f, 500f, cfg));
        assertEquals(7515, OplusColorTemperatureMath.mapAmbientToScreenCct(12000f, 500f, cfg));

        // HBM +78 K offset strictly above 7775 lux, clamped to 7515 K.
        assertEquals(6604, OplusColorTemperatureMath.mapAmbientToScreenCct(6000f, 7775f, cfg));
        assertEquals(6682, OplusColorTemperatureMath.mapAmbientToScreenCct(6000f, 7776f, cfg));
        assertEquals(7515, OplusColorTemperatureMath.mapAmbientToScreenCct(9500f, 12000f, cfg));
    }

    @Test
    public void testDualSensorSelectionAndLowLuxLockAndAntiShake() throws Exception {
        SensorLockConfig cfg =
                OplusColorTemperatureMath.parseSensorLockXml(STOCK_SENSOR_LOCK_XML);
        AmbientToneFilter filter = new AmbientToneFilter(cfg);

        // First valid sample triggers immediately with 2 s initial duration.
        AmbientToneFilter.Result r1 = filter.onFrontSample(6000f, 500f, 1000L);
        assertTrue(r1.shouldUpdate);
        assertEquals(6604, r1.targetCct);
        assertEquals(2000L, r1.durationMs);

        // Rear sensor brighter than front -> rear wins; large jump (>= 600 K) fast-tracks.
        // 3000 K -> 5329 K (delta = 1275 K >= 600 K), lux >= 300 -> 4 s duration.
        AmbientToneFilter.Result r2 = filter.onRearSample(3000f, 800f, 2000L);
        assertTrue(r2.shouldUpdate);
        assertEquals(5329, r2.targetCct);
        assertEquals(4000L, r2.durationMs);

        // Small jitter (< 60 K) suppressed.
        AmbientToneFilter.Result r3 = filter.onRearSample(3750f, 800f, 3000L);
        assertFalse(r3.shouldUpdate);

        // Transition durations check.
        assertEquals(30_000L, OplusColorTemperatureMath.resolveAmbientDurationMs(false, 200f));
        assertEquals(4_000L, OplusColorTemperatureMath.resolveAmbientDurationMs(false, 300f));
        assertEquals(2_000L, OplusColorTemperatureMath.resolveAmbientDurationMs(true, 100f));

        // Low-light lock: reset filter, establish bright baseline, then drop <= 30 lux.
        filter.reset();
        AmbientToneFilter.Result init = filter.onFrontSample(6500f, 200f, 10_000L);
        assertTrue(init.shouldUpdate);
        assertEquals(6901, init.targetCct);

        // Flush rolling window to <= 30 lux.
        AmbientToneFilter.Result dark = null;
        for (int i = 0; i < 10; i++) {
            dark = filter.onFrontSample(4000f, 10f, 11_000L + i * 200L);
        }
        assertNotNull(dark);
        assertTrue(filter.isInDarkZone());
        assertFalse(filter.isLowLuxLocked());
        assertFalse(dark.shouldUpdate);

        // Before 60 s -> still frozen.
        assertFalse(filter.onTimerCheck(70_000L).shouldUpdate);
        assertFalse(filter.isLowLuxLocked());

        // At >= 60 s after entering dark zone -> locks to 5300 K with 30 s ramp (<300 lux).
        AmbientToneFilter.Result locked = filter.onTimerCheck(75_000L);
        assertTrue(locked.shouldUpdate);
        assertTrue(locked.lowLuxLocked);
        assertEquals(5300, locked.targetCct);
        assertEquals(30_000L, locked.durationMs);

        // Middle hysteresis zone (50 lux, between 30 and 70) stays locked.
        for (int i = 0; i < 10; i++) {
            AmbientToneFilter.Result mid = filter.onFrontSample(7000f, 50f, 76_000L + i * 200L);
            assertFalse(mid.shouldUpdate);
        }
        assertTrue(filter.isLowLuxLocked());

        // Bright zone (>= 70 lux) unlocks immediately and jumps to 7000 K -> 7121 K (>= 600 K).
        AmbientToneFilter.Result unlocked = null;
        for (int i = 0; i < 10; i++) {
            AmbientToneFilter.Result u = filter.onFrontSample(7000f, 150f, 80_000L + i * 200L);
            if (u.shouldUpdate) unlocked = u;
        }
        assertNotNull(unlocked);
        assertFalse(filter.isLowLuxLocked());
        assertEquals(7121, unlocked.targetCct);
        assertEquals(30_000L, unlocked.durationMs);
    }

    @Test
    public void testMatrixCompositionWithNightLightExtraDimAndInversion() {
        float[] warm = OplusColorTemperatureMath.buildDiagonalMatrix(1000, 980, 928);
        // Black stays black; white gets tinted.
        assertArrayEquals(new float[]{0f, 0f, 0f},
                OplusColorTemperatureMath.transformRgb(warm, 0f, 0f, 0f), 1e-6f);
        assertArrayEquals(new float[]{1.0f, 0.98f, 0.928f},
                OplusColorTemperatureMath.transformRgb(warm, 1f, 1f, 1f), 1e-6f);

        // Composing with Extra Dim (level 250, 0.5x diagonal): DisplayTransformManager computes
        // result = level250 * level125 (later level left-multiplies earlier level).
        float[] extraDim = OplusColorTemperatureMath.buildDiagonalMatrix(500, 500, 500);
        float[] combinedDim = OplusColorTemperatureMath.multiplyMatrix4x4(extraDim, warm);
        assertArrayEquals(new float[]{0.5f, 0.49f, 0.464f},
                OplusColorTemperatureMath.transformRgb(combinedDim, 1f, 1f, 1f), 1e-6f);

        // Composing level 125 (warm) with Color Inversion (level 300) — SurfaceFlinger applies
        // level 125 first, then level 300 (or equivalently M_inv * M_warm in DTM order).
        // Verify neutral white (1,1,1) maps near dark and black (0,0,0) maps to (1,1,1)
        // without NaN or clipping corruption.
        float[] invert = new float[]{
                0.402f, -0.598f, -0.599f, 0f,
                -1.174f, -0.174f, -1.175f, 0f,
                -0.228f, -0.228f, 0.772f, 0f,
                1f, 1f, 1f, 1f
        };
        float[] combinedInv = OplusColorTemperatureMath.multiplyMatrix4x4(invert, warm);
        float[] blackInverted = OplusColorTemperatureMath.transformRgb(combinedInv, 0f, 0f, 0f);
        assertArrayEquals(new float[]{1f, 1f, 1f}, blackInverted, 1e-5f);
    }
}

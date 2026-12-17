/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.display.brightness.clamper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class OplusLowPowerBrightnessConfigTest {

    // Exact <PowerSaveBrightnessReduce> blocks from stock CPH2771
    // /system_ext/etc/display_brightness_config_common.xml:2803-2813.
    private static final String STOCK_XML =
            "<display_brightness_config>\n"
            + "  <PowerSaveBrightnessReduce id=\"0\" batteryLevelRange=\"0,20\" baseFactor=\"0.3\">\n"
            + "    <switch>1</switch>\n"
            + "  </PowerSaveBrightnessReduce>\n"
            + "  <PowerSaveBrightnessReduce id=\"1\" batteryLevelRange=\"20,100\" baseFactor=\"0.0\">\n"
            + "    <nit>70,88,200,210,2000</nit>\n"
            + "    <ratio>0.0,0.2,0.2,0.15,0.15</ratio>\n"
            + "    <switch>1</switch>\n"
            + "  </PowerSaveBrightnessReduce>\n"
            + "</display_brightness_config>\n";

    private static OplusLowPowerBrightnessConfig parse(String xml) throws IOException {
        return OplusLowPowerBrightnessConfig.parseXml(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void stockLowBatteryLevelAppliesFlatThirtyPercentReduction() throws Exception {
        OplusLowPowerBrightnessConfig cfg = parse(STOCK_XML);
        assertEquals(0, cfg.findLevelId(1));
        assertEquals(0, cfg.findLevelId(20));
        assertEquals(0.70f, cfg.computeBrightnessFactor(1, 20f), 1e-6f);
        assertEquals(0.70f, cfg.computeBrightnessFactor(15, 100f), 1e-6f);
        assertEquals(0.70f, cfg.computeBrightnessFactor(20, 1200f), 1e-6f);
    }

    @Test
    public void stockNormalBatteryLevelFollowsExactNitCurve() throws Exception {
        OplusLowPowerBrightnessConfig cfg = parse(STOCK_XML);
        assertEquals(1, cfg.findLevelId(21));
        assertEquals(1, cfg.findLevelId(100));

        // <= 70 nit: no dimming (dark-room readability preserved)
        assertEquals(1.00f, cfg.computeBrightnessFactor(50, 10f), 1e-6f);
        assertEquals(1.00f, cfg.computeBrightnessFactor(50, 70f), 1e-6f);

        // 70..88 nit: linear delta from 0 to 17.6 nit
        float expectedAt79 = 1.0f - (8.8f / 79.0f);
        assertEquals(expectedAt79, cfg.computeBrightnessFactor(50, 79f), 1e-6f);

        // 88..200 nit: 20% reduction (factor 0.80)
        assertEquals(0.80f, cfg.computeBrightnessFactor(50, 88f), 1e-6f);
        assertEquals(0.80f, cfg.computeBrightnessFactor(50, 150f), 1e-6f);
        assertEquals(0.80f, cfg.computeBrightnessFactor(50, 200f), 1e-6f);

        // 200..210 nit: linear delta from 40.0 to 31.5 nit
        float expectedAt205 = 1.0f - (35.75f / 205.0f);
        assertEquals(expectedAt205, cfg.computeBrightnessFactor(50, 205f), 1e-6f);

        // 210..2000 nit: 15% reduction (factor 0.85)
        assertEquals(0.85f, cfg.computeBrightnessFactor(50, 210f), 1e-6f);
        assertEquals(0.85f, cfg.computeBrightnessFactor(50, 500f), 1e-6f);
        assertEquals(0.85f, cfg.computeBrightnessFactor(50, 2000f), 1e-6f);

        // Outside [nits[0], nits[last]]: delta = 0 -> (1 - baseFactor) = 1.0
        assertEquals(1.00f, cfg.computeBrightnessFactor(50, 2500f), 1e-6f);
    }

    @Test
    public void disabledSwitchSkipsLevel() throws Exception {
        String xml =
                "<root><PowerSaveBrightnessReduce id=\"0\" batteryLevelRange=\"0,100\" baseFactor=\"0.3\">"
                + "<switch>0</switch>"
                + "</PowerSaveBrightnessReduce></root>";
        OplusLowPowerBrightnessConfig cfg = parse(xml);
        assertEquals(-1, cfg.findLevelId(50));
        assertEquals(1.0f, cfg.computeBrightnessFactor(50, 150f), 1e-6f);
    }

    @Test
    public void missingOrMalformedXmlThrowsWithoutFallback() {
        try {
            OplusLowPowerBrightnessConfig.loadFromFile(new File("/nonexistent/brightness.xml"));
            fail("Expected IOException for missing file");
        } catch (IOException expected) {
            // expected
        }
        try {
            parse("<root></root>");
            fail("Expected IOException for missing PowerSaveBrightnessReduce");
        } catch (IOException expected) {
            // expected
        }
        try {
            parse("<root><PowerSaveBrightnessReduce id=\"0\" batteryLevelRange=\"0,100\" baseFactor=\"0.0\">"
                    + "<nit>70,88</nit><ratio>0.1</ratio><switch>1</switch>"
                    + "</PowerSaveBrightnessReduce></root>");
            fail("Expected IOException for mismatched nit/ratio lengths");
        } catch (IOException expected) {
            // expected
        }
    }
}

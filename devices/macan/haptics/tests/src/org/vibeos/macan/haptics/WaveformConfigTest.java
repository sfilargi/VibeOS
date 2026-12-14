// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.haptics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import org.junit.Test;
import org.kxml2.io.KXmlParser;

import java.io.File;
import java.io.FileInputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;

public class WaveformConfigTest {

    @Test
    public void parsesInlineXmlAndOverrides() throws Exception {
        String baseXml = "<vibrator>"
                + "<effect effect_id=\"0\" waveform_id=\"1\" duration=\"35\" type=\"RAM\" usage=\"touch\" desc=\"weakest\"/>"
                + "<effect effect_id=\"185\" waveform_id=\"200\" duration=\"1000\" type=\"RTP\" usage=\"ringtone\" desc=\"cloud\"/>"
                + "<ringtone_effect ringtone_name=\"Cloud\" effect_id=\"185\"/>"
                + "</vibrator>";
        String overrideXml = "<vibrator>"
                + "<effect effect_id=\"185\" waveform_id=\"206\" duration=\"20150\" type=\"RTP\" usage=\"ringtone\" desc=\"cloud_ov\"/>"
                + "</vibrator>";

        WaveformConfig cfg = new WaveformConfig();
        KXmlParser parser = new KXmlParser();
        parser.setInput(new StringReader(baseXml));
        cfg.parse(parser);
        parser = new KXmlParser();
        parser.setInput(new StringReader(overrideXml));
        cfg.parse(parser);

        assertEquals(2, cfg.effectCount());
        assertEquals(1, cfg.ringtoneMappingCount());
        WaveformConfig.Entry e0 = cfg.getEffect(0);
        assertNotNull(e0);
        assertEquals(1, e0.waveformId);
        assertEquals(35L, e0.durationMs);
        assertFalse(e0.isRtp);

        WaveformConfig.Entry ov = cfg.getEffect(185);
        assertNotNull(ov);
        assertEquals(206, ov.waveformId);
        assertEquals(20150L, ov.durationMs);
        assertTrue(ov.isRtp);

        assertEquals(185, cfg.getRingtoneEffectId("Cloud"));
        assertEquals(185, cfg.getRingtoneEffectId("cloud"));
        assertEquals(-1, cfg.getRingtoneEffectId("Unknown"));
    }

    /** Parses the real stock XMLs staged by `vos blobs ports macan` when available. */
    @Test
    public void shippedStockXmlAndOverridesParseCleanly() throws Exception {
        String etcDir = System.getProperty("haptics.etc", "");
        File baseFile = new File(etcDir, "effect_waveform.xml");
        File overrideFile = new File(etcDir, "effect_waveform_override.xml");
        assumeTrue("staged stock vibrator XML not available in " + etcDir,
                baseFile.isFile() && overrideFile.isFile());

        WaveformConfig cfg = new WaveformConfig();
        try (FileInputStream fis = new FileInputStream(baseFile)) {
            KXmlParser parser = new KXmlParser();
            parser.setInput(fis, StandardCharsets.UTF_8.name());
            cfg.parse(parser);
        }
        try (FileInputStream fis = new FileInputStream(overrideFile)) {
            KXmlParser parser = new KXmlParser();
            parser.setInput(fis, StandardCharsets.UTF_8.name());
            cfg.parse(parser);
        }

        assertTrue("expected > 400 effects, got " + cfg.effectCount(), cfg.effectCount() > 400);
        assertTrue("expected > 200 ringtone mappings, got " + cfg.ringtoneMappingCount(),
                cfg.ringtoneMappingCount() > 200);

        // Core touch RAM waveforms
        WaveformConfig.Entry e0 = cfg.getEffect(0);
        assertNotNull(e0);
        assertEquals(1, e0.waveformId);
        assertEquals(35L, e0.durationMs);
        assertFalse(e0.isRtp);

        WaveformConfig.Entry e1 = cfg.getEffect(1);
        assertNotNull(e1);
        assertEquals(2, e1.waveformId);
        assertEquals(45L, e1.durationMs);
        assertFalse(e1.isRtp);

        WaveformConfig.Entry e68 = cfg.getEffect(68);
        assertNotNull(e68);
        assertEquals(7, e68.waveformId);
        assertEquals(30L, e68.durationMs);
        assertFalse(e68.isRtp);

        // Keyboard RTP waveforms (in-kernel arrays 110/111/112)
        for (int i = 0; i < 3; i++) {
            WaveformConfig.Entry kb = cfg.getEffect(157 + i);
            assertNotNull("missing keyboard effect " + (157 + i), kb);
            assertEquals(110 + i, kb.waveformId);
            assertTrue(kb.isRtp);
        }

        // Ringtone patterns 4..8 -> RTP waveforms 41..45
        for (int i = 0; i < 5; i++) {
            WaveformConfig.Entry rt = cfg.getEffect(4 + i);
            assertNotNull("missing ringtone pattern " + (4 + i), rt);
            assertEquals(41 + i, rt.waveformId);
            assertTrue(rt.isRtp);
        }

        // Default notification effect 399 -> RTP waveform 369
        WaveformConfig.Entry notif = cfg.getEffect(399);
        assertNotNull(notif);
        assertEquals(369, notif.waveformId);
        assertTrue(notif.isRtp);

        // Verify effect_waveform_override.xml took precedence (effect 185 -> wf 206, dur 20150)
        WaveformConfig.Entry ov185 = cfg.getEffect(185);
        assertNotNull(ov185);
        assertEquals(206, ov185.waveformId);
        assertEquals(20150L, ov185.durationMs);

        // Verify ringtone_effect lookup (exact & case-insensitive)
        assertEquals(185, cfg.getRingtoneEffectId("Cloud"));
        assertEquals(185, cfg.getRingtoneEffectId("cloud"));
        assertEquals(207, cfg.getRingtoneEffectId("Piano"));
    }
}

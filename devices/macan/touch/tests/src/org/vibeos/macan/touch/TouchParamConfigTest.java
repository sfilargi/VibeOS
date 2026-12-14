// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.kxml2.io.KXmlParser;
import org.xmlpull.v1.XmlPullParser;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;

public class TouchParamConfigTest {
    private static TouchParamConfig parseString(String xml) throws Exception {
        XmlPullParser p = new KXmlParser();
        p.setInput(new StringReader(xml));
        return TouchParamConfig.parse(p);
    }

    private static TouchParamConfig parseFile(File f) throws Exception {
        XmlPullParser p = new KXmlParser();
        try (InputStreamReader r = new InputStreamReader(
                new FileInputStream(f), StandardCharsets.UTF_8)) {
            p.setInput(r);
            return TouchParamConfig.parse(p);
        }
    }

    @Test
    public void incrementalRestoreActivityPrecedenceAndMultiGear() throws Exception {
        String xml = "<filter-conf>\n"
                + "  <version>2026010101</version>\n"
                + "  <device name=\"default\" gear=\"0\">\n"
                + "    <default>\n"
                + "      <command name=\"p1\" value=\"mod p1:10\"/>\n"
                + "      <command name=\"p2\" value=\"mod p2:20\"/>\n"
                + "    </default>\n"
                + "    <packages>\n"
                + "      <pkg_list><item name=\"com.app.a\"/></pkg_list>\n"
                + "      <default>\n"
                + "        <command name=\"p1\" value=\"mod p1:99\"/>\n"
                + "      </default>\n"
                + "      <activity pkg_name=\"com.app.a\" activity_name=\"com.app.a.Special\">\n"
                + "        <command name=\"p2\" value=\"mod p2:88\"/>\n"
                + "      </activity>\n"
                + "    </packages>\n"
                + "    <packages>\n"
                + "      <pkg_list><item name=\"com.app.b\"/></pkg_list>\n"
                + "      <default>\n"
                + "        <command name=\"p2\" value=\"mod p2:77\"/>\n"
                + "      </default>\n"
                + "    </packages>\n"
                + "  </device>\n"
                + "  <device name=\"default\" gear=\"1\">\n"
                + "    <default>\n"
                + "      <command name=\"p1\" value=\"mod p1:11\"/>\n"
                + "    </default>\n"
                + "  </device>\n"
                + "  <device name=\"default\" panel_id=\"999\">\n"
                + "    <default><command name=\"p1\" value=\"mod p1:ignored\"/></default>\n"
                + "  </device>\n"
                + "</filter-conf>";

        TouchParamConfig cfg = parseString(xml);
        assertEquals(2026010101, cfg.version());
        assertEquals(0, cfg.minGear());
        assertEquals(1, cfg.maxGear());
        assertTrue(cfg.hasMultipleGears());
        assertTrue(cfg.hasConfig());

        // Base defaults
        assertEquals("mod p1:10;mod p2:20", cfg.resetToDefaults());

        // Unmatched app while already at defaults produces no write
        assertNull(cfg.onForegroundChanged("com.other", "com.other.Main", true));

        // Enter com.app.a default rule
        assertEquals("mod p1:99", cfg.onForegroundChanged("com.app.a", "com.app.a.Main", true));

        // Switch to com.app.a.Special (activity rule takes precedence over package default):
        // restores p1:10 from previous rule, then applies p2:88
        assertEquals("mod p1:10;mod p2:88",
                cfg.onForegroundChanged("com.app.a", "com.app.a.Special", true));

        // Switch to com.app.b: restores p2:20, then applies p2:77
        assertEquals("mod p2:20;mod p2:77",
                cfg.onForegroundChanged("com.app.b", "com.app.b.Main", true));

        // Split-screen (non-fullscreen) resets to full defaults
        assertEquals("mod p1:10;mod p2:20",
                cfg.onForegroundChanged("com.app.b", "com.app.b.Main", false));
        // Staying non-fullscreen does not re-write defaults
        assertNull(cfg.onForegroundChanged("com.app.a", "com.app.a.Main", false));

        // Switching gear selects gear 1; out-of-range gear falls back to minGear (0)
        assertTrue(cfg.selectGear(1, 0));
        assertEquals("mod p1:11", cfg.resetToDefaults());
        assertTrue(cfg.selectGear(99, 0));
        assertEquals("mod p1:10;mod p2:20", cfg.resetToDefaults());

        // Unknown synthetic scene does nothing and preserves current rule state
        assertEquals("mod p1:99", cfg.onForegroundChanged("com.app.a", "com.app.a.Main", true));
        assertNull(cfg.applyScene("oplus.unknown_scene"));
        assertEquals("mod p1:10;mod p2:77",
                cfg.onForegroundChanged("com.app.b", "com.app.b.Main", true));
    }

    @Test
    public void stockMacanEdgeTouchXml() throws Exception {
        String path = System.getProperty("edge.xml");
        if (path == null || path.isEmpty()) {
            return;
        }
        File f = new File(path);
        if (!f.isFile()) {
            return;
        }
        TouchParamConfig cfg = parseFile(f);
        assertEquals(2025121901, cfg.version());
        assertFalse(cfg.hasMultipleGears());
        assertTrue(cfg.hasConfig());

        String defaults = cfg.resetToDefaults();
        assertNotNull(defaults);
        assertTrue(defaults.contains("mod para_V2 large_top_exit_distance:480"));
        assertTrue(defaults.contains("mod para_V2 edge_swipe_exit_distance:2080"));

        // Camera matches the first video/camera <packages> block
        String cam = cfg.onForegroundChanged("com.oplus.camera", "com.oplus.camera.Camera", true);
        assertNotNull(cam);
        assertTrue(cam.contains("mod para_V2 large_top_exit_distance:1500"));
        assertTrue(cam.contains("mod para_V2 aft_txdir_node_num_thd:5"));

        // Switching to Douyin restores camera's modified defaults and applies Douyin overrides
        String aweme = cfg.onForegroundChanged("com.ss.android.ugc.aweme", "Main", true);
        assertNotNull(aweme);
        assertTrue(aweme.contains("mod para_V2 large_top_exit_distance:480"));
        assertTrue(aweme.contains("mod para_V2 edge_swipe_exit_distance:3000"));
        assertTrue(aweme.indexOf("large_top_exit_distance:480")
                < aweme.indexOf("edge_swipe_exit_distance:3000"));

        // Leaving to an unmatched app restores full defaults
        assertEquals(defaults, cfg.onForegroundChanged("com.android.settings", "Settings", true));
    }

    @Test
    public void stockMacanEffectTouchXml() throws Exception {
        String path = System.getProperty("effect.xml");
        if (path == null || path.isEmpty()) {
            return;
        }
        File f = new File(path);
        if (!f.isFile()) {
            return;
        }
        TouchParamConfig cfg = parseFile(f);
        assertEquals(2025120301, cfg.version());
        assertFalse(cfg.hasMultipleGears());
        assertTrue(cfg.hasConfig());

        String defaults = cfg.resetToDefaults();
        assertEquals("mod para_effect sensitive_level:16;mod para_effect set_package_type:0",
                defaults);

        String calc = cfg.onForegroundChanged("com.oneplus.calculator", "Calc", true);
        assertEquals("mod para_effect sensitive_level:17;mod para_effect set_package_type:20480",
                calc);

        String pubg = cfg.onForegroundChanged("com.tencent.ig", "Game", true);
        assertEquals("mod para_effect sensitive_level:16;mod para_effect set_package_type:0;"
                + "mod para_effect set_package_type:4118", pubg);

        assertEquals(defaults, cfg.onForegroundChanged("com.android.settings", "Settings", true));

        // IME shown while in unmatched app (Settings): applies oplus.inputting_method scene
        assertEquals("mod para_effect sensitive_level:17;mod para_effect set_package_type:20480",
                cfg.applyScene(TouchNodeLogic.IME_EFFECT_SCENE_PKG));
        // IME hidden while still in Settings: restores base defaults
        assertEquals(defaults, cfg.onForegroundChanged("com.android.settings", "Settings", true));

        // IME shown while in matched app (PUBG): restores PUBG override then applies IME scene
        assertEquals("mod para_effect set_package_type:4118",
                cfg.onForegroundChanged("com.tencent.ig", "Game", true));
        assertEquals("mod para_effect set_package_type:0;"
                + "mod para_effect sensitive_level:17;mod para_effect set_package_type:20480",
                cfg.applyScene(TouchNodeLogic.IME_EFFECT_SCENE_PKG));
        // IME hidden while still in PUBG: restores IME defaults then re-applies PUBG override
        assertEquals("mod para_effect sensitive_level:16;mod para_effect set_package_type:0;"
                + "mod para_effect set_package_type:4118",
                cfg.onForegroundChanged("com.tencent.ig", "Game", true));
    }
}

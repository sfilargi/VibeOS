// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import java.io.File;
import java.io.FileReader;
import java.io.Reader;
import java.io.StringReader;

import org.junit.Test;
import org.kxml2.io.KXmlParser;
import org.xmlpull.v1.XmlPullParser;

public class ThermalPolicyTest {
    // The shape of the stock file, cut down.
    private static final String XML = String.join("\n",
            "<filter-conf>",
            "<version>2026092101</version>",
            "<featureConfigItem>",
            "  <feature_enable_item booleanVal=\"true\"/>",
            "  <powersave_mode_item intVal=\"1\"/>",
            "  <high_temp_safety_level_item intVal=\"15\"/>",
            "</featureConfigItem>",
            "<feature name=\"level\">",
            "  <config name=\"app_type\">",
            "    <item name=\"com.game\" type=\"4\"/>",
            "  </config>",
            "</feature>",
            "<thermalPolicyConfigItem>",
            "  <globalPolicy><globalPolicy>",
            "    <gear_config tempGear=\"10\" charge=\"0\" speedChargeAdd=\"0\" restrict=\"0\" disTorch=\"0\"/>",
            "    <gear_config tempGear=\"11\" charge=\"2\" speedChargeAdd=\"1\" restrict=\"0\" disTorch=\"0\"/>",
            "    <gear_config tempGear=\"12\" charge=\"2\" speedChargeAdd=\"0\" restrict=\"0\" disTorch=\"1\"/>",
            "    <gear_config tempGear=\"14\" charge=\"5\" speedChargeAdd=\"0\" restrict=\"0\""
                    + " disWifiHotSpot=\"1\" disTorch=\"1\" disFrameInsert=\"1\"/>",
            "    <gear_config tempGear=\"15\" charge=\"7\" restrict=\"5\" disWifiHotSpot=\"1\" disTorch=\"1\" disFrameInsert=\"1\"/>",
            "  </globalPolicy></globalPolicy>",
            "  <screenOff><screen_off>",
            "    <gear_config tempGear=\"11\" charge=\"0\"/>",
            "    <gear_config tempGear=\"12\" charge=\"0\" disTorch=\"0\"/>",
            "  </screen_off></screenOff>",
            "  <specific><com.a-com.b>",
            "    <gear_config tempGear=\"11\" charge=\"3\"/>",
            "  </com.a-com.b></specific>",
            "  <specificScene><com.a_scene_102>",
            "    <gear_config tempGear=\"11\" charge=\"4\"/>",
            "  </com.a_scene_102></specificScene>",
            "  <scene><scene_102>",
            "    <gear_config tempGear=\"10\" charge=\"1\"/>",
            "  </scene_102></scene>",
            "  <category><category_4>",
            "    <gear_config tempGear=\"11\" charge=\"6\"/>",
            "  </category_4></category>",
            "  <default><common_config>",
            "    <gear_config tempGear=\"11\"/>",
            "    <gear_config tempGear=\"14\"/>",
            "    <gear_config tempGear=\"15\"/>",
            "  </common_config></default>",
            "  <complexscene><x>",
            "    <gear_config tempGear=\"11\" restrict=\"1\"/>",
            "  </x></complexscene>",
            "</thermalPolicyConfigItem>",
            "</filter-conf>");

    private static ThermalPolicy parse(Reader r) throws Exception {
        XmlPullParser p = new KXmlParser();
        p.setInput(r);
        return ThermalPolicy.parse(p);
    }

    @Test
    public void itemsAndAppTypes() throws Exception {
        ThermalPolicy t = parse(new StringReader(XML));
        assertEquals("2026092101", t.version());
        assertTrue(t.enabled());
        assertEquals(1, t.modeOffset(true));
        assertEquals(0, t.modeOffset(false));
        assertEquals(15, t.safetyLevel());
        assertEquals(13, t.noticeLevel());     // not in the file: stock's built-in default
        assertEquals(15, t.keyguardCancelSeconds());
        assertEquals(4, t.appType("com.game"));
        assertEquals(0, t.appType("com.other"));
    }

    @Test
    public void rowsInheritFromTheGlobalRowOfTheirGear() throws Exception {
        ThermalPolicy t = parse(new StringReader(XML));
        ThermalPolicy.Decision d = t.decide(11, true, false, "com.x");
        assertEquals("common_config", d.table);
        assertEquals(2, d.charge);
        assertEquals(1, d.speedAdd);
        d = t.decide(14, true, false, "com.x");
        assertEquals(5, d.charge);
        assertEquals(1, d.disWifiHotSpot);
        assertEquals(1, d.disTorch);
        assertEquals(1, d.disFrameInsert);
        d = t.decide(15, true, false, "com.x");
        assertEquals(5, d.restrict);
        assertEquals(1, d.disTorch);
        assertEquals(1, d.disFrameInsert);
        assertEquals(0, d.speedAdd); // unset in both: 0
        // screen_off gear 12 overrides globalPolicy's disTorch=1 back to 0.
        assertEquals(0, t.decide(12, false, false, "com.x").disTorch);
        // complexscene: no charge means 0, not the global value.
        assertEquals(0, t.lookup("complexscene", "x", 11).charge);
    }

    @Test
    public void missingGearWalksDown() throws Exception {
        ThermalPolicy t = parse(new StringReader(XML));
        assertEquals(11, t.decide(13, true, false, "com.x").rowGear);
        assertEquals(2, t.decide(13, true, false, "com.x").charge);
        // Below every row: no policy, level 0.
        ThermalPolicy.Decision d = t.decide(9, true, false, "com.x");
        assertEquals(-1, d.rowGear);
        assertEquals(0, d.charge);
    }

    @Test
    public void tableOrder() throws Exception {
        ThermalPolicy t = parse(new StringReader(XML));
        assertEquals("screen_off", t.decide(11, false, false, "com.a").table);
        assertEquals("com.a_scene_102", t.decide(11, true, true, "com.a").table);
        assertEquals(4, t.decide(11, true, true, "com.a").charge);
        // Screen off in a call: the call scene, not screen_off.
        assertEquals("com.a_scene_102", t.decide(11, false, true, "com.a").table);
        assertEquals("scene_102", t.decide(11, false, true, "com.x").table);
        assertEquals(1, t.decide(11, false, true, "com.x").charge);
        // A tag that joins packages with '-' applies to each.
        assertEquals("com.b", t.decide(11, true, false, "com.b").table);
        assertEquals(3, t.decide(11, true, false, "com.b").charge);
        assertEquals("category_4", t.decide(11, true, false, "com.game").table);
        assertEquals(6, t.decide(11, true, false, "com.game").charge);
        assertEquals("common_config", t.decide(11, true, false, null).table);
    }

    @Test
    public void disabledFeature() throws Exception {
        ThermalPolicy t = parse(new StringReader(XML.replace("booleanVal=\"true\"", "booleanVal=\"false\"")));
        assertFalse(t.enabled());
        assertEquals("", t.decide(15, true, false, "com.x").table);
        assertEquals(0, t.decide(15, true, false, "com.x").charge);
    }

    /** The stock odm file, when it is unpacked on this machine. */
    @Test
    public void stockFile() throws Exception {
        File f = new File(System.getProperty("thermal.xml", ""));
        assumeTrue("stock xml not available", f.isFile());
        ThermalPolicy t;
        try (Reader r = new FileReader(f)) {
            t = parse(r);
        }
        assertTrue(t.enabled());
        assertEquals("2026092101", t.version());
        assertEquals(1, t.modeOffset(true));
        assertTrue(t.hasTable("default", ThermalPolicy.COMMON));
        assertTrue(t.hasTable("screenOff", ThermalPolicy.SCREEN_OFF));
        assertTrue(t.hasTable("scene", ThermalPolicy.SCENE_CALL));
        assertNotNull(t.lookup("globalPolicy", "globalPolicy", 15));
        // The hotspot, torch and restrict steps key on these attributes of the default table.
        assertEquals(0, t.decide(11, true, false, null).disTorch);
        assertEquals(1, t.decide(12, true, false, null).disTorch);
        assertEquals(1, t.decide(14, true, false, null).disWifiHotSpot);
        assertEquals(1, t.decide(14, true, false, null).disTorch);
        assertEquals(5, t.decide(15, true, false, null).restrict);
        // Section overrides in stock XML: screen_off keeps torch at gear 12, call disables at 10.
        assertEquals(0, t.decide(12, false, false, null).disTorch);
        assertEquals(1, t.decide(14, false, false, null).disTorch);
        assertEquals(1, t.decide(10, true, true, null).disTorch);
        // A cool device does not limit charging.
        assertEquals(0, t.decide(0, true, false, null).charge);
        // Stock macan sys_thermal_control_config.xml keeps disFrameInsert=0 across gears.
        assertEquals(0, t.decide(14, true, false, null).disFrameInsert);
    }

    @Test
    public void shutdownConfig() throws Exception {
        XmlPullParser p = new KXmlParser();
        p.setInput(new StringReader("<filter-conf><HighTemperatureShutdownSwitch>true</HighTemperatureShutdownSwitch>"
                + "<HighTemperatureShutdownUpdateTime>15</HighTemperatureShutdownUpdateTime>"
                + "<HighTemperatureProtectShutDown>700</HighTemperatureProtectShutDown></filter-conf>"));
        HighTempConfig c = HighTempConfig.parse(p);
        assertTrue(c.shutdownSwitch);
        assertEquals(700, c.shutdownTemp);
        assertEquals(15, c.shutdownSeconds);
        p = new KXmlParser();
        p.setInput(new StringReader("<filter-conf><HighTemperatureProtectShutDown>0</HighTemperatureProtectShutDown></filter-conf>"));
        c = HighTempConfig.parse(p);
        assertEquals(750, c.shutdownTemp);   // TM's built-in default
        assertEquals(15, c.shutdownSeconds);
    }
}

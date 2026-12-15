# SPDX-License-Identifier: Apache-2.0
import os
import re
import struct
import unittest

from vblobs.displayconfig import (
    THERMAL_STATUSES,
    build,
    level_to_float,
    parse_apollo,
    parse_lux_curve,
    parse_thermal_nit_table,
    parse_thermal_policy,
    parse_thermal_refresh_rate_policy,
    render_overlay,
)

HERE = os.path.dirname(os.path.abspath(__file__))
MACAN = os.path.join(HERE, "..", "..", "..", "devices", "macan", "display")


def f32(s):
    """As Android's resources and the display config parser hold the value."""
    return struct.unpack("f", struct.pack("f", float(s)))[0]


def check_floats(test, xml, overlay_xml):
    """AOSP's DisplayDeviceConfig throws (and system_server dies) unless
    map[0] <= min and map[-1] >= max."""
    vals = [f32(v) for v in re.findall(r"<value>([\d.]+)</value>", xml)]
    floats = dict(re.findall(r'name="(config_screenBrightnessSetting\w+Float)"[^>]*>([\d.]+)<', overlay_xml))
    lo, hi = f32(floats["config_screenBrightnessSettingMinimumFloat"]), f32(floats["config_screenBrightnessSettingMaximumFloat"])
    dflt = f32(floats["config_screenBrightnessSettingDefaultFloat"])
    test.assertLessEqual(vals[0], lo)
    test.assertGreaterEqual(vals[-1], hi)
    test.assertTrue(lo <= dflt <= hi)

TOP = 4675


def _apollo(top=TOP):
    rows = []
    for lv in range(top + 1):
        nit = 0.0 if lv == 0 else 2.0 + lv * (784.0 - 2.0) / 4095 if lv <= 4095 else 784.0 + (lv - 4095) * 1.7
        rows.append(f"<Level> {lv} ,{lv} ,{lv} ,1.0 ,1.0 ,1.0 ,1.0 ,1.0 ,1.0 ,{nit:.4f} </Level>")
    return "<filter-conf><Levels>" + "\n".join(rows) + "</Levels></filter-conf>"


CURVE = """<lux_table name="expressiveness">
<lux>0,2.5</lux><lux>100,87</lux><lux>10000,760</lux><lux>11667,800</lux><lux>90000,1500</lux>
</lux_table>"""

CFG = {"name": "P", "apollo_max_dbv": 4095, "panel_max": 4094, "curve": "expressiveness",
       "light_sensor": {"type": "t", "name": "n"}}

THERMAL_POLICY = """<sys_thermal_control_list><thermalPolicyConfigItem><globalPolicy><globalPolicy>
<gear_config tempGear="0" brightness="0" refreshRate="0" />
<gear_config tempGear="4" brightness="12" refreshRate="0" />
<gear_config tempGear="6" brightness="2" refreshRate="0" />
<gear_config tempGear="8" brightness="3" refreshRate="0" />
<gear_config tempGear="10" brightness="6" refreshRate="3" />
<gear_config tempGear="13" brightness="11" refreshRate="1" />
<gear_config tempGear="15" brightness="11" refreshRate="1" />
<gear_config tempGear="19" brightness="11" refreshRate="1" />
</globalPolicy></globalPolicy></thermalPolicyConfigItem></sys_thermal_control_list>"""

THERMAL_NITS = """<root><temperature_limit_nit>
<nits>9999</nits><nits>700</nits><nits>600</nits><nits>500</nits><nits>450</nits>
<nits>400</nits><nits>350</nits><nits>300</nits><nits>250</nits><nits>200</nits>
<nits>150</nits><nits>100</nits><nits>800</nits>
</temperature_limit_nit></root>"""


class DisplayConfig(unittest.TestCase):
    def test_parse(self):
        rows = parse_apollo(_apollo())
        self.assertEqual(len(rows), TOP + 1)
        self.assertEqual(parse_lux_curve(CURVE, "expressiveness")[0], (0.0, 2.5))
        with self.assertRaises(SystemExit):
            parse_lux_curve(CURVE, "other")
        with self.assertRaises(SystemExit):
            parse_apollo("<Level> 1 ,1 </Level>")

    def test_build(self):
        xml, ov = build(CFG, _apollo(), CURVE, "src")
        top = TOP - 1   # max = apolloMax + (panel_max - apollo_max_dbv)
        self.assertAlmostEqual(ov["transition"], (4095 - 1) / (top - 1))
        self.assertAlmostEqual(ov["min_float"], 1 / (top - 1))
        self.assertIn("<minimumLux>11667</minimumLux>", xml)
        vals = [float(v) for v in re.findall(r"<value>([\d.]+)</value>", xml)]
        nits = [float(v) for v in re.findall(r"<nits>([\d.]+)</nits>", xml)]
        self.assertEqual(vals, sorted(set(vals)))
        self.assertEqual(nits, sorted(set(nits)))
        self.assertAlmostEqual(vals[0], ov["min_float"])
        self.assertEqual(vals[-1], 1.0)
        auto = [float(v) for v in re.findall(r"<second>([\d.]+)</second>", xml)]
        self.assertEqual(auto, sorted(set(auto)))
        self.assertLessEqual(auto[-1], 1.0)

    def test_no_hbm_no_auto(self):
        cfg = dict(CFG, hbm=False, auto_brightness=False)
        xml, ov = build(cfg, _apollo(), CURVE, "src")
        self.assertNotIn("highBrightnessMode", xml)
        self.assertIn('<autoBrightness enabled="false">', xml)
        self.assertAlmostEqual(ov["max_float"], ov["transition"])
        auto = [float(v) for v in re.findall(r"<second>([\d.]+)</second>", xml)]
        self.assertLessEqual(max(auto), ov["transition"] + 1e-6)
        res = render_overlay(ov, "src")
        self.assertIn('<bool name="config_automatic_brightness_available">false</bool>', res)
        check_floats(self, xml, res)

    def test_floats_agree(self):
        xml, ov = build(CFG, _apollo(), CURVE, "src")
        check_floats(self, xml, render_overlay(ov, "src"))

    def test_thermal_throttling(self):
        self.assertEqual(parse_thermal_nit_table(THERMAL_NITS)[2], 600.0)
        self.assertEqual(parse_thermal_policy(THERMAL_POLICY)[6], 2)
        with self.assertRaises(SystemExit):
            parse_thermal_nit_table("<root/>")
        with self.assertRaises(SystemExit):
            parse_thermal_policy("<root/>")
        cfg = dict(CFG, hbm=False, thermal_throttling={
            "status_gears": {"none": 0, "light": 6, "moderate": 8, "severe": 10,
                             "critical": 13, "emergency": 15, "shutdown": 20},
        })
        xml, ov = build(cfg, _apollo(), CURVE, "src", THERMAL_POLICY, THERMAL_NITS)
        pts = ov["thermal"]
        # none (9999 nit) is uncapped; emergency/shutdown equal critical (100 nit) and are omitted.
        self.assertEqual([s for s, _ in pts], ["light", "moderate", "severe", "critical"])
        vals = [b for _, b in pts]
        self.assertTrue(all(vals[i] > vals[i + 1] for i in range(len(vals) - 1)))
        self.assertLess(vals[0], ov["max_float"])
        self.assertGreater(vals[-1], ov["min_float"])
        self.assertIn("<thermalThrottling>", xml)
        self.assertIn("<thermalStatus>light</thermalStatus>", xml)
        self.assertNotIn("<thermalStatus>emergency</thermalStatus>", xml)
        self.assertEqual(parse_thermal_refresh_rate_policy(THERMAL_POLICY)[10], 3)
        self.assertEqual(ov["thermal_rr"], [("severe", 90), ("critical", 60)])
        self.assertIn('<refreshRateThrottlingMap id="default">', xml)
        self.assertIn("<maximum>90</maximum>", xml)
        self.assertIn("<maximum>60</maximum>", xml)

    def test_macan_files_agree(self):
        # The committed files, whatever generated them.
        xml = open(os.path.join(MACAN, "display_port_147.xml")).read()
        res = open(os.path.join(MACAN, "framework-res", "res", "values", "brightness.xml")).read()
        check_floats(self, xml, res)
        other = open(os.path.join(MACAN, "framework-res", "res", "values", "config.xml")).read()
        self.assertNotIn("config_screenBrightnessSetting", other)
        # Thermal throttling points must be strictly increasing in status and strictly decreasing in float.
        tpts = re.findall(
            r"<brightnessThrottlingPoint>\s*<thermalStatus>(\w+)</thermalStatus>\s*<brightness>([\d.]+)</brightness>",
            xml,
        )
        self.assertEqual([s for s, _ in tpts], ["light", "moderate", "severe", "critical"])
        tidx = [THERMAL_STATUSES.index(s) for s, _ in tpts]
        tvals = [f32(b) for _, b in tpts]
        self.assertEqual(tidx, sorted(set(tidx)))
        self.assertTrue(all(tvals[i] > tvals[i + 1] for i in range(len(tvals) - 1)))
        rrpts = re.findall(
            r"<refreshRateThrottlingPoint>\s*<thermalStatus>(\w+)</thermalStatus>\s*"
            r"<refreshRateRange>\s*<minimum>(\d+)</minimum>\s*<maximum>(\d+)</maximum>",
            xml,
        )
        self.assertEqual([(s, int(mn), int(mx)) for s, mn, mx in rrpts],
                         [("severe", 0, 90), ("critical", 0, 60)])
        # Reduce bright colours overlay matches stock s(p) = (1 - 0.5*p)^(1/2.2) over 10..100%.
        for arr in ("config_reduceBrightColorsCoefficients", "config_reduceBrightColorsCoefficientsNonlinear"):
            m = re.search(rf'name="{arr}"[^>]*>(.*?)</string-array>', other, re.S)
            self.assertIsNotNone(m)
            a, b, c = [float(x) for x in re.findall(r"<item>([^<]+)</item>", m.group(1))]
            for pct in range(10, 101):
                p = pct / 100.0
                expected = (1.0 - 0.5 * p) ** 0.454545
                self.assertAlmostEqual(a * p * p + b * p + c, expected, delta=0.001)
        self.assertIn('<integer name="config_reduceBrightColorsStrengthMin">10</integer>', other)
        self.assertIn('<integer name="config_reduceBrightColorsStrengthMax">100</integer>', other)
        self.assertIn('<integer name="config_reduceBrightColorsStrengthDefault">60</integer>', other)

    def test_level_float(self):
        self.assertEqual(level_to_float(1, 4674), 0.0)
        self.assertEqual(level_to_float(4674, 4674), 1.0)


if __name__ == "__main__":
    unittest.main()

# SPDX-License-Identifier: Apache-2.0
import re
import unittest

from vblobs.displayconfig import build, level_to_float, parse_apollo, parse_lux_curve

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

    def test_level_float(self):
        self.assertEqual(level_to_float(1, 4674), 0.0)
        self.assertEqual(level_to_float(4674, 4674), 1.0)


if __name__ == "__main__":
    unittest.main()

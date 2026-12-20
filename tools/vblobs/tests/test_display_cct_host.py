# SPDX-License-Identifier: Apache-2.0
"""Host tests for macan DisplayWhiteBalance overlays, SurfaceFlinger intent pairing,
and zero Oplus colour-temperature code in frameworks/base."""

from __future__ import annotations

import os
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
VIBEOS = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
TREE = os.path.abspath(os.path.join(VIBEOS, "..", ".."))


def _read(rel_path: str) -> str:
    with open(os.path.join(TREE, rel_path), encoding="utf-8") as f:
        return f.read()


class DisplayColorOverlayHostTest(unittest.TestCase):
    def test_zero_oplus_cct_in_frameworks_base(self) -> None:
        cds = _read(
            "frameworks/base/services/core/java/com/android/server/display/color/ColorDisplayService.java"
        )
        self.assertNotIn("OplusColorTemperatureController", cds)
        sp = _read(
            "frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/SettingsProvider.java"
        )
        self.assertNotIn("maybeUpgradeOplusNaturalToneLocked", sp)
        self.assertFalse(
            os.path.exists(
                os.path.join(
                    TREE,
                    "frameworks/base/services/core/java/com/android/server/display/color/OplusColorTemperatureController.java",
                )
            )
        )

    def test_generic_sf_render_intent_pairing_and_macan_wiring(self) -> None:
        sf_out = _read(
            "frameworks/native/services/surfaceflinger/CompositionEngine/src/Output.cpp"
        )
        self.assertIn("ro.vibeos.sf.vendor_render_intent_pairs", sf_out)
        self.assertNotIn("oplus_intent_pairing", sf_out)
        self.assertNotIn("OnePlus", sf_out)

        device_mk = _read("vendor/vibeos/devices/macan/device.mk")
        self.assertIn("ro.vibeos.sf.vendor_render_intent_pairs=", device_mk)
        self.assertNotIn("ro.vibeos.sf.oplus_intent_pairing", device_mk)
        self.assertNotIn("ro.vibeos.display.oplus_cct", device_mk)

        prop_ctx = _read(
            "vendor/vibeos/devices/macan/sepolicy/local/private/property_contexts"
        )
        self.assertIn("ro.vibeos.display.", prop_ctx)
        self.assertIn("ro.vibeos.sf.", prop_ctx)

    def test_macan_display_white_balance_overlay(self) -> None:
        cfg_path = os.path.join(
            VIBEOS, "devices/macan/display/framework-res/res/values/config.xml"
        )
        root = ET.parse(cfg_path).getroot()
        bools = {e.attrib["name"]: e.text for e in root.findall("bool")}
        ints = {e.attrib["name"]: int(e.text) for e in root.findall("integer")}
        strings = {e.attrib["name"]: e.text for e in root.findall("string")}
        arrays = {
            e.attrib["name"]: [float(i.text) for i in e.findall("item")]
            for e in root.findall("array")
        }

        self.assertEqual(bools.get("config_displayWhiteBalanceAvailable"), "true")
        self.assertEqual(bools.get("config_displayWhiteBalanceEnabledDefault"), "true")
        self.assertEqual(strings.get("config_displayWhiteBalanceColorTemperatureSensorName"), "qti.sensor.rgb")
        self.assertEqual(ints.get("config_displayWhiteBalanceDisplayNominalWhiteCct"), 7435)
        self.assertEqual(ints.get("config_displayWhiteBalanceColorTemperatureMin"), 5300)
        self.assertEqual(ints.get("config_displayWhiteBalanceColorTemperatureMax"), 7515)

        amb = arrays["config_displayWhiteBalanceAmbientColorTemperatures"]
        disp = arrays["config_displayWhiteBalanceDisplayColorTemperatures"]
        self.assertEqual(len(amb), 31)
        self.assertEqual(len(disp), 31)
        self.assertEqual(amb, sorted(set(amb)))
        self.assertEqual(amb[0], 2500.0)
        self.assertEqual(amb[-1], 10000.0)
        self.assertEqual(disp[0], 5329.0)
        self.assertEqual(disp[-1], 7515.0)

        # Low-light spline must begin at bias 0.0 and end at bias 1.0 with strictly increasing lux.
        for suffix in ("", "Strong"):
            lux = arrays[f"config_displayWhiteBalanceLowLightAmbientBrightnesses{suffix}"]
            bias = arrays[f"config_displayWhiteBalanceLowLightAmbientBiases{suffix}"]
            self.assertEqual(lux, [30.0, 70.0])
            self.assertEqual(bias, [0.0, 1.0])


if __name__ == "__main__":
    unittest.main()

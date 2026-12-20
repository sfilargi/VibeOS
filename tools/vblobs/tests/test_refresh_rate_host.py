# SPDX-License-Identifier: Apache-2.0
"""Host tests verifying AOSP DisplayModeDirector overlays for macan and zero Oplus
refresh-rate code in frameworks/base."""

import os
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
VIBEOS = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
TOP = os.path.abspath(os.path.join(VIBEOS, "..", ".."))


class RefreshRateOverlayTests(unittest.TestCase):
    def test_zero_oplus_refresh_rate_in_frameworks_base(self):
        dmd_path = os.path.join(
            TOP,
            "frameworks/base/services/core/java/com/android/server/display/mode/DisplayModeDirector.java",
        )
        rrp_path = os.path.join(
            TOP,
            "frameworks/base/services/core/java/com/android/server/wm/RefreshRatePolicy.java",
        )
        with open(dmd_path, encoding="utf-8") as f:
            self.assertNotIn("OplusRefreshRate", f.read())
        with open(rrp_path, encoding="utf-8") as f:
            self.assertNotIn("OplusRefreshRate", f.read())
        self.assertFalse(
            os.path.exists(
                os.path.join(
                    TOP,
                    "frameworks/base/services/core/java/com/android/server/display/mode/OplusRefreshRateController.java",
                )
            )
        )

    def test_macan_refresh_rate_overlays(self):
        fw_cfg = os.path.join(
            VIBEOS, "devices/macan/refresh-rate/overlay/framework-res/res/values/config.xml"
        )
        root = ET.parse(fw_cfg).getroot()
        ints = {e.attrib["name"]: int(e.text) for e in root.findall("integer")}
        int_arrays = {
            e.attrib["name"]: [int(i.text) for i in e.findall("item")]
            for e in root.findall("integer-array")
        }
        self.assertEqual(ints.get("config_defaultRefreshRate"), 60)
        self.assertEqual(ints.get("config_defaultPeakRefreshRate"), 120)
        self.assertEqual(ints.get("config_defaultRefreshRateInZone"), 120)
        self.assertEqual(int_arrays.get("config_brightnessThresholdsOfPeakRefreshRate"), [105])
        self.assertEqual(int_arrays.get("config_ambientThresholdsOfPeakRefreshRate"), [-1])

        st_cfg = os.path.join(
            VIBEOS, "devices/macan/refresh-rate/overlay/settings-res/res/values/config.xml"
        )
        st_root = ET.parse(st_cfg).getroot()
        bools = {e.attrib["name"]: e.text for e in st_root.findall("bool")}
        self.assertEqual(bools.get("config_show_smooth_display"), "true")


if __name__ == "__main__":
    unittest.main()

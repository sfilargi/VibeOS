# SPDX-License-Identifier: Apache-2.0
"""Host tests for macan display warm/cool CCT and Adaptive/Natural tone."""

from __future__ import annotations

import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
VIBEOS = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
TREE = os.path.abspath(os.path.join(VIBEOS, "..", ".."))
RUN_SH = os.path.join(VIBEOS, "devices", "macan", "display", "tests", "run.sh")


def _read(rel_path: str) -> str:
    with open(os.path.join(TREE, rel_path), encoding="utf-8") as f:
        return f.read()


class DisplayCctHostTest(unittest.TestCase):
    def test_java_and_cpp_host_suites(self) -> None:
        res = subprocess.run(
            ["bash", RUN_SH],
            capture_output=True,
            text=True,
            check=False,
        )
        self.assertEqual(
            res.returncode,
            0,
            f"display CCT host tests failed:\nSTDOUT:\n{res.stdout}\nSTDERR:\n{res.stderr}",
        )

    def test_macan_gate_and_sepolicy_and_settings_wiring(self) -> None:
        device_mk = _read("vendor/vibeos/devices/macan/device.mk")
        self.assertIn("ro.vibeos.display.oplus_cct=true", device_mk)

        prop_ctx = _read(
            "vendor/vibeos/devices/macan/sepolicy/local/private/property_contexts"
        )
        self.assertIn("ro.vibeos.display.", prop_ctx)
        self.assertIn("exported_system_prop", prop_ctx)

        cds = _read(
            "frameworks/base/services/core/java/com/android/server/display/color/ColorDisplayService.java"
        )
        self.assertIn("OplusColorTemperatureController", cds)

        sp = _read(
            "frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/SettingsProvider.java"
        )
        self.assertIn("maybeUpgradeOplusNaturalToneLocked", sp)

        gateway = _read(
            "packages/apps/Settings/src/com/android/settings/core/gateway/SettingsGateway.java"
        )
        self.assertIn("OplusScreenColorTemperatureFragment", gateway)

        display_xml = _read("packages/apps/Settings/res/xml/display_settings.xml")
        self.assertIn("OplusAdaptiveTonePreferenceController", display_xml)
        self.assertIn("OplusScreenColorTemperaturePreferenceController", display_xml)

        rgb_cpp = _read("frameworks/native/services/sensorservice/OplusFusionRgbSensor.cpp")
        self.assertIn("SENSOR_FLAG_ON_CHANGE_MODE", rgb_cpp)
        self.assertIn("fusionRgbNeedsCwbPath(", rgb_cpp)
        self.assertNotIn("shouldSuppressFusionRgbRawLight(", rgb_cpp)
        self.assertNotIn("mLastRawCctTimestampNs", rgb_cpp)

        cct_ctrl = _read(
            "frameworks/base/services/core/java/com/android/server/display/color/OplusColorTemperatureController.java"
        )
        self.assertIn("IOPLUS_MISC_INSTANCE", cct_ctrl)
        self.assertIn("parsePanelIdFromDevInfo(", cct_ctrl)
        self.assertNotIn("mFrontIsRawFallback", cct_ctrl)
        self.assertNotIn("createFallbackProfile(", cct_ctrl)


if __name__ == "__main__":
    unittest.main()

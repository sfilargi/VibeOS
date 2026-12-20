# SPDX-License-Identifier: Apache-2.0
"""Host tests for the macan AIDL vibrator wrapper HAL (devices/macan/haptics)."""
import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
RUN = os.path.join(TOP, "vendor/vibeos/devices/macan/haptics/tests/run.sh")
HAL_BIN = os.path.join(
    TOP, "out/host/linux-x86/nativetest64/MacanVibratorHalTest/MacanVibratorHalTest"
)


class MacanVibratorHalHostTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(HAL_BIN) and os.path.exists(RUN),
                         "needs MacanVibratorHalTest built on host")
    def test_gtest_suite(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("PASSED", r.stdout)

    def test_no_oplus_haptics_in_frameworks_base(self):
        removed = [
            "frameworks/base/core/java/android/os/vibrator/OplusPrebakedSegment.java",
            "frameworks/base/services/core/java/com/android/server/vibrator/OplusVibratorHal.java",
            "frameworks/base/services/core/java/com/android/server/vibrator/OplusWaveformTable.java",
            "frameworks/base/services/core/java/com/android/server/vibrator/OplusHapticsController.java",
            "frameworks/base/services/core/java/com/android/server/vibrator/OplusLinearmotorService.java",
            "frameworks/base/services/core/java/com/android/server/vibrator/PerformOplusPrebakedStep.java",
            "frameworks/base/services/core/java/com/android/server/vibrator/OplusCompleteVibratorStep.java",
        ]
        for rel in removed:
            self.assertFalse(os.path.exists(os.path.join(TOP, rel)), f"unexpected file {rel}")

    def test_vintf_manifest_declares_vibrator_manager_v5(self):
        manifest = os.path.join(
            TOP,
            "vendor/vibeos/devices/macan/haptics/android.hardware.vibrator-manager.vibeos_macan.xml",
        )
        with open(manifest, "r", encoding="utf-8") as f:
            xml = f.read()
        self.assertIn('type="framework"', xml)
        self.assertIn("<name>android.hardware.vibrator</name>", xml)
        self.assertIn("<name>IVibratorManager</name>", xml)
        self.assertIn("<instance>default</instance>", xml)

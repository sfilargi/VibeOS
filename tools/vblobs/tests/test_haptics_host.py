# SPDX-License-Identifier: Apache-2.0
"""Runs the haptics app's Java host tests (devices/macan/haptics/tests) with the tree's JDK."""
import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
RUN = os.path.join(TOP, "vendor/vibeos/devices/macan/haptics/tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")


class HapticsJavaTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(JAVAC) and os.path.exists(RUN),
                         "needs the source tree's JDK")
    def test_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_vibrator_hal_prunes_dead_richtap_and_logs_remote_errors(self):
        hal_path = os.path.join(
            TOP,
            "frameworks/base/services/core/java/com/android/server/vibrator/OplusVibratorHal.java",
        )
        with open(hal_path, "r", encoding="utf-8") as f:
            hal = f.read()
        self.assertNotIn("RICHTAP_DESCRIPTOR", hal)
        self.assertNotIn("richtapPerform", hal)
        self.assertIn('Slog.w(TAG, "remoteInt(', hal)
        self.assertIn('Slog.w(TAG, "remoteString(', hal)

# SPDX-License-Identifier: Apache-2.0
"""Runs the trimmed touch HAL shim's Java host tests (devices/macan/touch/tests)."""
import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
TOUCH_DIR = os.path.join(TOP, "vendor/vibeos/devices/macan/touch")
RUN = os.path.join(TOUCH_DIR, "tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")


class TouchHostTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(JAVAC) and os.path.exists(RUN),
                         "needs the source tree's JDK")
    def test_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_thin_hal_shim_invariants(self):
        # OxygenOS drawn gestures, mistouch XML, rainstorm, and Settings UI removed.
        for deleted in (
            "rust",
            "robotests",
            "src/org/vibeos/macan/touch/DrawnGestures.java",
            "src/org/vibeos/macan/touch/TouchModes.java",
            "src/org/vibeos/macan/touch/LiftToWake.java",
            "src/org/vibeos/macan/touch/PalmToSleep.java",
            "src/org/vibeos/macan/touch/ScreenOffGesturesActivity.kt",
        ):
            self.assertFalse(os.path.exists(os.path.join(TOUCH_DIR, deleted)), deleted)

        with open(os.path.join(TOUCH_DIR, "Android.bp"), "r", encoding="utf-8") as f:
            bp = f.read()
        self.assertIn("VibeOSMacanTouch", bp)
        self.assertIn("VibeOSMacanTouchCore", bp)
        self.assertIn("VibeOSMacanTouchFrameworkRes", bp)
        self.assertNotIn("libvibeos_touch_jni", bp)

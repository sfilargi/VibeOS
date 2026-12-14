# SPDX-License-Identifier: Apache-2.0
"""Runs the camera-app W3.31 OplusCameraCompat Java host tests with the tree's JDK."""
import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
RUN = os.path.join(TOP, "vendor/vibeos/devices/macan/camera-app/tests/run.sh")
COMPAT = os.path.join(
    TOP, "frameworks/base/core/java/android/hardware/camera2/OplusCameraCompat.java"
)
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")


class CameraAppJavaTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVAC) and os.path.exists(RUN) and os.path.exists(COMPAT),
        "needs the source tree's JDK and applied frameworks/base W3.31 patch",
    )
    def test_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

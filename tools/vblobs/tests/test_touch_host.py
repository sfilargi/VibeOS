# SPDX-License-Identifier: Apache-2.0
"""Runs the touch app's Rust host tests (devices/macan/touch/tests) with the tree's rustc."""
import glob
import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
TOUCH_DIR = os.path.join(TOP, "vendor/vibeos/devices/macan/touch")
RUN = os.path.join(TOUCH_DIR, "tests/run.sh")
RUSTC = sorted(glob.glob(os.path.join(TOP, "prebuilts/rust-toolchain/linux-x86/*/bin/rustc")))


class TouchHostTests(unittest.TestCase):
    @unittest.skipUnless(RUSTC and os.path.exists(RUN),
                         "needs the source tree's rustc")
    def test_rust_core(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("test result: ok.", r.stdout)
        self.assertIn("0 failed", r.stdout)

    def test_rust_rewrite_invariants(self):
        # All four core Java files and their Java tests are removed; logic lives in Rust.
        self.assertFalse(os.path.exists(os.path.join(TOUCH_DIR, "core")))
        self.assertFalse(os.path.exists(os.path.join(TOUCH_DIR, "tests/src")))
        with open(os.path.join(TOUCH_DIR, "Android.bp"), "r", encoding="utf-8") as f:
            bp = f.read()
        self.assertIn("libvibeos_touch_jni", bp)
        self.assertIn("libvibeos_touch_core", bp)
        self.assertIn("libvibeos_touch_core_test", bp)
        self.assertNotIn("VibeOSMacanTouchCore", bp)

# SPDX-License-Identifier: Apache-2.0
"""Runs the refresh-rate framework & UI Java host tests with the tree's JDK."""
import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
RUN = os.path.join(TOP, "vendor/vibeos/devices/macan/refresh-rate/tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")


class RefreshRateJavaTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(JAVAC) and os.path.exists(RUN),
                         "needs the source tree's JDK")
    def test_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_framework_and_manifest_regression_invariants(self):
        rrp_path = os.path.join(
            TOP,
            "frameworks/base/services/core/java/com/android/server/wm/RefreshRatePolicy.java",
        )
        with open(rrp_path, "r", encoding="utf-8") as f:
            rrp = f.read()
        # B-2: traversal callback must bounce through mWmService.mH with mGlobalLock.
        self.assertNotIn("setRequestTraversalCallback(mWmService::requestTraversal)", rrp)
        self.assertIn("synchronized (mWmService.mGlobalLock)", rrp)
        # B-14: occluded keyguard activities must not be forced to 60 Hz.
        self.assertNotIn("mPolicy.isKeyguardShowing()", rrp)
        self.assertIn("isKeyguardShowingAndNotOccluded()", rrp)

        ctrl_path = os.path.join(
            TOP,
            "frameworks/base/services/core/java/com/android/server/display/mode/"
            "OplusRefreshRateController.java",
        )
        with open(ctrl_path, "r", encoding="utf-8") as f:
            ctrl = f.read()
        # B-12: horae IPCs must run on BackgroundThread, not DisplayThread.
        self.assertIn("BackgroundThread.getHandler()", ctrl)
        # B-15: observe Settings.Global.LOW_POWER_MODE for LTPS 60 Hz physical lock.
        self.assertIn("Settings.Global.LOW_POWER_MODE", ctrl)
        # W-04: horae subscribed via ServiceManager.registerForNotifications; no fallback trackers.
        self.assertIn("ServiceManager.registerForNotifications(", ctrl)
        self.assertIn("mThermalGear = -1;", ctrl)
        self.assertNotIn("HoraeGearTracker", ctrl)
        self.assertNotIn("NonShellThermalFallbackTracker", ctrl)

        manifest_path = os.path.join(
            TOP, "vendor/vibeos/devices/macan/refresh-rate/AndroidManifest.xml"
        )
        with open(manifest_path, "r", encoding="utf-8") as f:
            manifest = f.read()
        # B-29: RefreshRateSummaryProvider must not be singleUser=true.
        self.assertNotIn('android:singleUser="true"', manifest)

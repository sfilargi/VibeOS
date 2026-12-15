# SPDX-License-Identifier: Apache-2.0
"""Runs VibeOSNetworkLocation's Java host tests (apps/NetworkLocation/tests) with the tree's JDK."""
import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
RUN = os.path.join(TOP, "vendor/vibeos/apps/NetworkLocation/tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")


class NetworkLocationJavaTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(JAVAC) and os.path.exists(RUN),
                         "needs the source tree's JDK")
    def test_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_stale_scan_awaits_results_and_cache_guards_disabled_toggle(self):
        src_dir = os.path.join(
            TOP, "vendor/vibeos/apps/NetworkLocation/src/org/vibeos/location/network"
        )
        with open(os.path.join(src_dir, "RadioCollector.java")) as f:
            radio = f.read()
        self.assertIn("SCAN_RESULTS_AVAILABLE_ACTION", radio)
        self.assertIn("CountDownLatch", radio)
        self.assertIn("shouldTriggerBlockingWifiScan", radio)
        self.assertIn("sLastScanAttemptElapsedMs", radio)

        with open(os.path.join(src_dir, "BeaconDbLocationProvider.java")) as f:
            prov = f.read()
        # After mClient.geolocate(json), provider must check (!mStarted || !isAllowed())
        # before populating mCache.
        geo_idx = prov.index("mClient.geolocate(json)")
        guard_idx = prov.index("if (!mStarted || !isAllowed())", geo_idx)
        pos_idx = prov.index("mCache.putPositive", geo_idx)
        neg_idx = prov.index("mCache.putNegative", geo_idx)
        self.assertLess(guard_idx, pos_idx)
        self.assertLess(guard_idx, neg_idx)

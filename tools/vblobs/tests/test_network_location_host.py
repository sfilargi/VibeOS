# SPDX-License-Identifier: Apache-2.0
"""Runs VibeOSNetworkLocation's Rust host tests (apps/NetworkLocation/tests) with in-tree rustc/cargo."""
import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
APP_DIR = os.path.join(TOP, "vendor/vibeos/apps/NetworkLocation")
RUN = os.path.join(APP_DIR, "tests/run.sh")
RUSTC = os.path.join(TOP, "prebuilts/rust-toolchain/linux-x86/1.96.0/bin/rustc")


class NetworkLocationHostTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(RUSTC) and os.path.exists(RUN),
                         "needs the source tree's Rust toolchain")
    def test_rust_core_unit_tests(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("test result: ok.", r.stdout)
        self.assertIn("0 failed", r.stdout)

    def test_stale_scan_awaits_results_and_cache_guards_disabled_toggle(self):
        src_dir = os.path.join(APP_DIR, "src/org/vibeos/location/network")
        with open(os.path.join(src_dir, "RadioCollector.java"), encoding="utf-8") as f:
            radio = f.read()
        self.assertIn("SCAN_RESULTS_AVAILABLE_ACTION", radio)
        self.assertIn("CountDownLatch", radio)
        self.assertIn("shouldTriggerBlockingWifiScan", radio)
        self.assertIn("sLastScanAttemptElapsedMs", radio)

        with open(os.path.join(src_dir, "BeaconDbLocationProvider.java"), encoding="utf-8") as f:
            prov = f.read()
        # After mClient.geolocate(json), provider must check (!mStarted || !isAllowed())
        # before populating mCache.
        geo_idx = prov.index("mClient.geolocate(json)")
        guard_idx = prov.index("if (!mStarted || !isAllowed())", geo_idx)
        pos_idx = prov.index("mCache.putPositive", geo_idx)
        neg_idx = prov.index("mCache.putNegative", geo_idx)
        self.assertLess(guard_idx, pos_idx)
        self.assertLess(guard_idx, neg_idx)

    def test_rust_rewrite_invariants(self):
        core_dir = os.path.join(APP_DIR, "core/org/vibeos/location/network/core")
        for deleted in (
            "BeaconDbResponseParser.java",
            "BeaconDbRequestBuilder.java",
            "LocationCache.java",
            "RateLimiter.java",
        ):
            self.assertFalse(os.path.exists(os.path.join(core_dir, deleted)), deleted)
        self.assertTrue(os.path.exists(os.path.join(core_dir, "NetworkLocationNative.java")))
        self.assertTrue(os.path.exists(os.path.join(core_dir, "BeaconDbClient.java")))

        with open(os.path.join(APP_DIR, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn("libvibeos_netloc_jni", bp)
        self.assertIn("libvibeos_netloc_core", bp)
        self.assertIn("libvibeos_netloc_core_test", bp)
        self.assertIn("libserde_json", bp)

        # Ensure lookup-only: no geosubmit endpoint anywhere in Rust sources either.
        rust_dir = os.path.join(APP_DIR, "rust")
        for dirpath, _, filenames in os.walk(rust_dir):
            for fn in filenames:
                if fn.endswith(".rs"):
                    with open(os.path.join(dirpath, fn), encoding="utf-8") as fh:
                        self.assertNotIn("geosubmit", fh.read().lower())

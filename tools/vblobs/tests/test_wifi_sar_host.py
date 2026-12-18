# SPDX-License-Identifier: Apache-2.0
"""Runs the Wi-Fi SAR v2 app's Rust host tests (devices/macan/wifi-sar/tests)."""
import glob
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
WIFI_SAR = os.path.join(TOP, "vendor/vibeos/devices/macan/wifi-sar")
RUN = os.path.join(WIFI_SAR, "tests/run.sh")
RUSTC_CANDIDATES = glob.glob(
    os.path.join(TOP, "prebuilts/rust-toolchain/linux-x86/*/bin/rustc")
)
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class WifiSarHostTests(unittest.TestCase):
    @unittest.skipUnless(RUSTC_CANDIDATES and os.path.exists(RUN),
                         "needs the source tree's rustc")
    def test_rust_core(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("test result: ok.", r.stdout)
        self.assertIn("0 failed", r.stdout)

    def test_rust_rewrite_invariants(self):
        for removed in (
            "core/org/vibeos/macan/wifisar/WifiSarEngine.java",
            "core/org/vibeos/macan/wifisar/WifiSarConfig.java",
            "core/org/vibeos/macan/wifisar/DcSarTracker.java",
            "core/org/vibeos/macan/wifisar/WifiBand.java",
            "core/org/vibeos/macan/wifisar/CountryGroup.java",
            "tests/src/org/vibeos/macan/wifisar/WifiSarEngineTest.java",
        ):
            self.assertFalse(
                os.path.exists(os.path.join(WIFI_SAR, removed)),
                f"deleted Java file still present: {removed}",
            )
        with open(os.path.join(WIFI_SAR, "Android.bp"), "r", encoding="utf-8") as f:
            bp = f.read()
        self.assertIn("libvibeos_wifisar_jni", bp)
        self.assertIn("libvibeos_wifisar_core", bp)
        self.assertIn("libvibeos_wifisar_core_test", bp)
        self.assertNotIn("VibeOSMacanWifiSarCore", bp)

    def test_manifest_declares_protected_broadcast(self):
        root = ET.parse(os.path.join(WIFI_SAR, "AndroidManifest.xml")).getroot()
        protected = {
            el.get(ANDROID_NS + "name")
            for el in root.findall("protected-broadcast")
        }
        self.assertIn("oplus.sar.action.wifi.state.changed", protected)

    def test_controller_guards_bt_sar_and_test_broadcasts(self):
        with open(os.path.join(WIFI_SAR, "src/org/vibeos/macan/wifisar/WifiSarController.java")) as f:
            src = f.read()
        self.assertIn("Manifest.permission.BLUETOOTH_PRIVILEGED", src)
        self.assertIn("Manifest.permission.DUMP", src)
        self.assertIn("Build.IS_DEBUGGABLE", src)
        # Neither custom action may appear on the unguarded systemFilter.
        self.assertNotIn("systemFilter.addAction(ACTION_BT_SAR_TX_STATUS)", src)
        self.assertNotIn("systemFilter.addAction(ACTION_WIFI_SAR_TEST_CONFIG)", src)

    def test_app_guards_system_user(self):
        with open(os.path.join(WIFI_SAR, "src/org/vibeos/macan/wifisar/WifiSarApp.java")) as f:
            src = f.read()
        self.assertIn("UserHandle.USER_SYSTEM", src)

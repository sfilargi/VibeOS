# SPDX-License-Identifier: Apache-2.0
"""Runs the cellular SAR Java host tests (devices/macan/rfexposure/tests) with the tree's JDK."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
RFEXPOSURE = os.path.join(TOP, "vendor/vibeos/devices/macan/rfexposure")
CELLULAR_SAR = os.path.join(TOP, "vendor/vibeos/devices/macan/cellular-sar")
DEVICE_MK = os.path.join(TOP, "vendor/vibeos/devices/macan/device.mk")
RUN = os.path.join(RFEXPOSURE, "tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class CellularSarJavaTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(JAVAC) and os.path.exists(RUN),
                         "needs the source tree's JDK")
    def test_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_manifest_is_persistent_direct_boot_system_uid(self):
        root = ET.parse(os.path.join(RFEXPOSURE, "AndroidManifest.xml")).getroot()
        self.assertEqual(root.get(ANDROID_NS + "sharedUserId"), "android.uid.system")
        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.get(ANDROID_NS + "persistent"), "true")
        self.assertEqual(app.get(ANDROID_NS + "directBootAware"), "true")

    def test_app_guards_system_user(self):
        with open(os.path.join(RFEXPOSURE, "src/org/vibeos/rfexposure/RfExposureApp.java")) as f:
            src = f.read()
        self.assertIn("UserHandle.USER_SYSTEM", src)

    def test_ships_in_user_and_userdebug_builds(self):
        with open(os.path.join(CELLULAR_SAR, "cellular-sar.mk")) as f:
            mk = f.read()
        self.assertIn("PRODUCT_PACKAGES += VibeOSRfExposure", mk)
        self.assertNotIn("PRODUCT_PACKAGES_DEBUG", mk)

        with open(DEVICE_MK) as f:
            dmk = f.read()
        self.assertIn("devices/macan/cellular-sar/cellular-sar.mk", dmk)
        self.assertNotIn("PRODUCT_PACKAGES_DEBUG += VibeOSRfExposure", dmk)

    def test_nr_dualsim_msim_forwarding_removed(self):
        root = ET.parse(os.path.join(RFEXPOSURE, "AndroidManifest.xml")).getroot()
        app = root.find("application")
        recvs = [r.get(ANDROID_NS + "name") for r in app.findall("receiver")]
        self.assertNotIn(".MsimSubModeRequestReceiver", recvs)
        self.assertFalse(os.path.exists(
            os.path.join(RFEXPOSURE, "core/org/vibeos/rfexposure/MsimSubModeForwarder.java")
        ))

    def test_sar_broadcast_receivers_are_guarded(self):
        root = ET.parse(os.path.join(RFEXPOSURE, "AndroidManifest.xml")).getroot()
        protected = {
            pb.get(ANDROID_NS + "name")
            for pb in root.findall("protected-broadcast")
        }
        self.assertIn("oplus.intent.action.MCC_CHANGE", protected)
        self.assertIn("oplus.bluetooth.sar.TX_STATUS", protected)

        with open(os.path.join(
            RFEXPOSURE, "src/org/vibeos/rfexposure/CellularSarController.java"
        )) as f:
            src = f.read()
        self.assertIn("Manifest.permission.MODIFY_PHONE_STATE", src)
        self.assertIn("Manifest.permission.BLUETOOTH_PRIVILEGED", src)
        self.assertIn("ACTION_WIFI_SAR_STATE_CHANGED, null, Context.RECEIVER_NOT_EXPORTED", src)
        self.assertIn("ACTION_SIM_STATE_CHANGED, null, Context.RECEIVER_EXPORTED", src)

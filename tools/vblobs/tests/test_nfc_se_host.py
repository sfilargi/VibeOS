# SPDX-License-Identifier: Apache-2.0
"""Runs the nfc-se Java host tests and validates static nfc-se config assets."""
import os
import struct
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
NFC_SE = os.path.join(TOP, "vendor/vibeos/devices/macan/nfc-se")
RUN = os.path.join(NFC_SE, "tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")
NFCEE_XML = os.path.join(NFC_SE, "nfcee_access.xml")
DETECTION_PNG = os.path.join(
    NFC_SE, "overlay/settings-res/res/drawable-nodpi/nfc_detection_point.png"
)
PORTS_TXT = os.path.join(TOP, "vendor/vibeos/devices/macan/ports.txt")


class NfcSeHostTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(JAVAC) and os.path.exists(RUN),
                         "needs the source tree's JDK")
    def test_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_nfcee_access_xml_well_formed_and_clean(self):
        tree = ET.parse(NFCEE_XML)
        root = tree.getroot()
        self.assertEqual(root.tag, "resources")
        ns = "{http://schemas.android.com/apk/res/android}"
        signers = root.findall("signer")
        self.assertEqual(len(signers), 2)
        pkgs = []
        for s in signers:
            sig = s.attrib.get(ns + "signature", "")
            self.assertGreater(len(sig), 100)
            self.assertEqual(len(sig) % 2, 0)
            int(sig, 16)
            for p in s.findall("package"):
                pkgs.append(p.attrib.get(ns + "name", ""))
        self.assertEqual(sorted(pkgs), ["com.umpay.qingdaonfc", "com.unionpay.tsmservice"])

    def test_nfc_detection_point_png_valid(self):
        with open(DETECTION_PNG, "rb") as f:
            header = f.read(24)
        self.assertEqual(header[:8], b"\x89PNG\r\n\x1a\n")
        width, height = struct.unpack(">II", header[16:24])
        self.assertEqual((width, height), (720, 540))

    def test_ports_txt_has_libnfc_vendor_extn(self):
        with open(PORTS_TXT, "r", encoding="utf-8") as f:
            text = f.read()
        self.assertIn("system:/lib64/libnfc_vendor_extn.so", text)
        self.assertIn("to=system_ext", text)

    def test_multise_filters_sim1_slot_and_executors_shutdown(self):
        with open(os.path.join(NFC_SE, "src/org/vibeos/macan/nfcse/MultiSeController.java")) as f:
            multise = f.read()
        self.assertIn("EXTRA_SLOT_INDEX", multise)
        self.assertIn("if (slot != 0)", multise)

        with open(os.path.join(NFC_SE, "src/org/vibeos/macan/nfcse/OplusNfcAdapterService.java")) as f:
            svc = f.read()
        self.assertIn("executor.shutdownNow()", svc)

        with open(os.path.join(NFC_SE, "src/org/vibeos/macan/nfcse/NfcSeSettingsActivity.java")) as f:
            act = f.read()
        self.assertIn("mSuppressSwitchCallback", act)
        self.assertIn("mOmapiExecutor.shutdownNow()", act)
        self.assertIn("mBgExecutor.shutdownNow()", act)

    def test_secure_element_oplus_compat_pruned_and_narrow_catches(self):
        compat_path = os.path.join(
            TOP, "packages/apps/SecureElement/src/com/android/se/OplusSeCompat.java"
        )
        if not os.path.isfile(compat_path):
            self.skipTest("packages/apps/SecureElement not present")
        with open(compat_path, encoding="utf-8") as f:
            compat = f.read()
        self.assertNotIn("com.oplus.euicc", compat)
        self.assertNotIn("com.finshell.wallet", compat)
        self.assertNotIn("com.google.android.gms", compat)
        self.assertNotIn("catch (Throwable", compat)
        for kept in ("com.android.nfc", "com.android.se", "android.omapi.cts", "org.vibeos.macan.nfcse"):
            self.assertIn(f'"{kept}"', compat)

    def test_oplus_nfc_hal_no_hardcoded_sn220t_fallback(self):
        with open(os.path.join(NFC_SE, "src/org/vibeos/macan/nfcse/OplusNfcHal.java")) as f:
            hal = f.read()
        self.assertNotIn("CHIP_SN220T", hal)
        self.assertIn("probeChipVersionBlocking()", hal)
        self.assertIn("mHal.waitForService()", hal)
        self.assertIn("return -1;", hal)

        with open(os.path.join(NFC_SE, "src/org/vibeos/macan/nfcse/NfcSeApp.java")) as f:
            app = f.read()
        self.assertIn("mOplusNfcHal.probeChipVersionBlocking()", app)

    def test_nfc_se_no_blanket_throwable_catches_and_loud_security_errors(self):
        src_dir = os.path.join(NFC_SE, "src/org/vibeos/macan/nfcse")
        for fname in sorted(os.listdir(src_dir)):
            if not fname.endswith(".java"):
                continue
            with open(os.path.join(src_dir, fname), encoding="utf-8") as f:
                src = f.read()
            self.assertNotIn("catch (Throwable", src, f"Blanket Throwable catch in {fname}")

        with open(os.path.join(src_dir, "NfcSeApp.java"), encoding="utf-8") as f:
            app = f.read()
        self.assertIn("throw e;", app)

        with open(os.path.join(src_dir, "NfcSeSettingsActivity.java"), encoding="utf-8") as f:
            act = f.read()
        self.assertIn("Log.e(HalBinder.TAG, \"SEService bind permission denied\"", act)
        self.assertIn("mSeServiceError", act)

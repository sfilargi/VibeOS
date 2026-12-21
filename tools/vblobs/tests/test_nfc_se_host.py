# SPDX-License-Identifier: Apache-2.0
"""Host tests for macan NFC hardware antenna overlay and NXP vendor extension."""
import os
import struct
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
NFC_SE = os.path.join(TOP, "vendor/vibeos/devices/macan/nfc-se")
DETECTION_PNG = os.path.join(
    NFC_SE, "overlay/settings-res/res/drawable-nodpi/nfc_detection_point.png"
)
PORTS_TXT = os.path.join(TOP, "vendor/vibeos/devices/macan/ports.txt")


class NfcSeHostTests(unittest.TestCase):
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

    def test_oplus_nfc_se_apk_and_compat_removed(self):
        self.assertFalse(os.path.exists(os.path.join(NFC_SE, "AndroidManifest.xml")))
        self.assertFalse(os.path.exists(os.path.join(NFC_SE, "nfcee_access.xml")))
        compat_path = os.path.join(
            TOP, "packages/apps/SecureElement/src/com/android/se/OplusSeCompat.java"
        )
        self.assertFalse(os.path.exists(compat_path))
        for rel in (
            "packages/apps/SecureElement/src/com/android/se/SecureElementService.java",
            "packages/apps/SecureElement/src/com/android/se/Terminal.java",
        ):
            with open(os.path.join(TOP, rel), encoding="utf-8") as f:
                self.assertNotIn("OplusSeCompat", f.read(), rel)

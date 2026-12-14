# SPDX-License-Identifier: Apache-2.0
import os
import unittest

from browser.__main__ import LOCK, android_bp, parse

H = "ab" * 32
C = "cd" * 32


class TestBrowser(unittest.TestCase):
    def test_parse(self):
        e = parse(f"# c\n\n160.0.8195.35 819503504 /scratch/idium/apks/05/ChromePublic.apk {H} {C}\n")
        self.assertEqual((e["versionName"], e["versionCode"], e["sha256"], e["signer"]),
                         ("160.0.8195.35", 819503504, H, C))

    def test_parse_none_pinned(self):
        self.assertIsNone(parse("# only comments\n\n"))

    def test_parse_rejects(self):
        for bad in [f"1 2 p {H}\n", f"1 x p {H} {C}\n", f"1 2 p {H[:-1]} {C}\n", f"1 2 p {H} {C.upper()}\n",
                    f"1 2 p {H} {C}\n1 2 p {H} {C}\n"]:
            with self.assertRaises(ValueError, msg=bad):
                parse(bad)

    def test_android_bp(self):
        bp = android_bp()
        for want in ('name: "VibeOSBrowser"', "preprocessed: true", "product_specific: true"):
            self.assertIn(want, bp)
        self.assertNotIn("certificate", bp)

    def test_lock_parses(self):
        if os.path.exists(LOCK):
            with open(LOCK) as f:
                parse(f.read())


if __name__ == "__main__":
    unittest.main()

# SPDX-License-Identifier: Apache-2.0
import os
import pathlib
import sys
import unittest

from browser.__main__ import LOCK, android_bp, notice_txt, parse

VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
sys.path.insert(0, str(VIBEOS_ROOT / "tools" / "release"))
import source_bundle as sb  # noqa: E402

H = "ab" * 32
C = "cd" * 32

PINNED_VERSION_NAME = "160.0.8195.35"
PINNED_VERSION_CODE = 819503514
PINNED_DEV1_PATH = "/scratch/idium/apks/14-browser-v5-tabcard/ChromePublic.apk"
PINNED_INPUT_SHA256 = "4e7027f2e94820a914d382962b2bc114b8525c5a759d7d9e202e1a6a96016fef"
PINNED_SIGNER_SHA256 = "a12debcb46d249f7aaa669c9417ebf6d260044c23953d53f86e852490ca50ddd"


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
        for want in (
            'name: "vibeos_browser_license"',
            '"NOTICE.txt"',
            '"SPDX-license-identifier-BSD-3-Clause"',
            '"SPDX-license-identifier-LGPL-2.1"',
            'name: "VibeOSBrowser"',
            'licenses: ["vibeos_browser_license"]',
            "preprocessed: true",
            "product_specific: true",
        ):
            self.assertIn(want, bp)
        self.assertNotIn("certificate", bp)

    def test_notice_txt(self):
        notice = notice_txt()
        for want in (
            "VibeOS Browser (org.vibeos.browser)",
            "chrome://credits",
            "Chromium BSD-3-Clause",
            "LGPL-2.1",
            "MPL-1.1",
            "MPL-2.0",
        ):
            self.assertIn(want, notice)

    def test_lock_parses(self):
        lock_path = VIBEOS_ROOT / "prebuilts" / "browser.txt"
        self.assertTrue(lock_path.is_file(), f"missing {lock_path}")
        e = parse(lock_path.read_text(encoding="utf-8"))
        self.assertIsNotNone(e)
        self.assertEqual(e["versionName"], PINNED_VERSION_NAME)
        self.assertEqual(e["versionCode"], PINNED_VERSION_CODE)
        self.assertEqual(e["path"], PINNED_DEV1_PATH)
        self.assertEqual(e["sha256"], PINNED_INPUT_SHA256)
        self.assertEqual(e["signer"], PINNED_SIGNER_SHA256)

    def test_source_bundle_inputs_match_pinned_build(self):
        lock_path = VIBEOS_ROOT / "prebuilts" / "browser.txt"
        parsed = sb.parse_browser_lock(lock_path.read_text(encoding="utf-8"))
        self.assertIsNotNone(parsed)
        self.assertEqual(parsed["versionName"], PINNED_VERSION_NAME)
        self.assertEqual(parsed["versionCode"], str(PINNED_VERSION_CODE))
        self.assertEqual(parsed["sha256"], PINNED_INPUT_SHA256)
        self.assertEqual(
            sb.browser_source_filename(parsed["versionName"], parsed["sha256"]),
            f"source-{PINNED_VERSION_NAME}-{PINNED_INPUT_SHA256[:12]}.tar.gz",
        )
        fetch_script = (VIBEOS_ROOT / "tools" / "release" / "fetch-browser-source.sh").read_text(
            encoding="utf-8"
        )
        self.assertIn("/home/localadmin/scratch/idium", fetch_script)

    def test_privileged_allowlist_fingerprint_format(self):
        colon_fp = ":".join(
            PINNED_SIGNER_SHA256[i : i + 2].upper() for i in range(0, len(PINNED_SIGNER_SHA256), 2)
        )
        self.assertEqual(
            colon_fp,
            "A1:2D:EB:CB:46:D2:49:F7:AA:A6:69:C9:41:7E:BF:6D:26:00:44:C2:39:53:D5:3F:86:E8:52:49:0C:A5:0D:DD",
        )


if __name__ == "__main__":
    unittest.main()

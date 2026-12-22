# SPDX-License-Identifier: Apache-2.0
import os
import unittest

from apks.__main__ import (
    FDROID_REPOS,
    _cache_path,
    _download_url,
    bundle_modules,
    group_entries,
    module,
    parse,
)

H = "a" * 64
S = "b" * 64


class Apks(unittest.TestCase):
    def test_parse(self):
        e = parse(f"# c\nFennec org.mozilla.fennec_fdroid 1610020 f.apk {H} {H} arm64\n")[0]
        self.assertEqual((e["module"], e["versionCode"], e["abi"], e["source"]),
                         ("Fennec", 1610020, "arm64", "fdroid"))
        m = parse(f"StavMail com.stavmail.mail 11 com.stavmail.mail-1.apk {H} {S} any stavstore\n")[0]
        self.assertEqual((m["module"], m["abi"], m["source"]), ("StavMail", None, "stavstore"))
        with self.assertRaises(SystemExit):
            parse(f"X p 1 f.apk {H} {H} mips\n")
        with self.assertRaises(SystemExit):
            parse(f"X p 1 f.apk {H} {H} arm64 bogus\n")
        with self.assertRaises(SystemExit):
            parse(f"X p 1 f.apk {H} {H} arm64 grapheneos\n")
        with self.assertRaises(SystemExit):
            parse("X p 1 f.apk short short\n")

    def test_stavstore_is_an_fdroid_repo_with_its_own_key(self):
        e = parse(f"StavMail com.stavmail.mail 11 com.stavmail.mail-1.apk {H} {S} any stavstore\n")[0]
        self.assertEqual(_download_url(e),
                         "https://apk.lan.stavros.fi/fdroid/repo/com.stavmail.mail-1.apk")
        self.assertTrue(_cache_path(e).endswith(os.path.join("stavstore", "com.stavmail.mail-1.apk")))
        repo, key = FDROID_REPOS["stavstore"]
        self.assertEqual(key, "2f9c44a8723ffc0af49fadc2cd111746bdb9571a0fde05db0720d92af47225b4")
        self.assertNotEqual(key, FDROID_REPOS["fdroid"][1])
        f = parse(f"FDroid org.fdroid.fdroid 1 org.fdroid.fdroid_1.apk {H} {S}\n")[0]
        self.assertEqual(_download_url(f), "https://f-droid.org/repo/org.fdroid.fdroid_1.apk")

    def test_module_is_a_preinstall_file_not_an_apk(self):
        bp = module(parse(f"FDroid org.fdroid.fdroid 1 o.apk {H} {H}\n")[0])
        self.assertIn('name: "preinstall_FDroid"', bp)
        self.assertIn('filename: "FDroid.preinstall"', bp)
        self.assertIn('sub_dir: "preinstall"', bp)
        self.assertNotIn(".apk\",\n    sub_dir", bp.replace('src: "o.apk"', ""))

    def test_split_bundle_modules(self):
        entries = parse(
            f"Bundle org.example.bundle 7 base.apk {H} {S} arm64 fdroid\n"
            f"Bundle org.example.bundle 7 split_config.en.apk {H} {S} arm64 fdroid\n"
            f"Bundle org.example.bundle 7 split_config.arm64_v8a.apk {H} {S} arm64 fdroid\n"
        )
        groups = group_entries(entries)
        self.assertEqual(len(groups), 1)
        bp = bundle_modules(groups[0][1])
        self.assertIn('name: "preinstall_Bundle"', bp)
        self.assertIn('sub_dir: "preinstall/Bundle"', bp)
        self.assertIn('filename: "base.preinstall"', bp)
        self.assertIn('"preinstall_Bundle__split_config.en"', bp)
        self.assertIn('"preinstall_Bundle__split_config.arm64_v8a"', bp)
        self.assertIn('filename: "split_config.en.preinstall"', bp)
        self.assertNotIn('filename: "base.apk"', bp)


if __name__ == "__main__":
    unittest.main()

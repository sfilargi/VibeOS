# SPDX-License-Identifier: Apache-2.0
import unittest

from apks.__main__ import module, parse

H = "a" * 64


class Apks(unittest.TestCase):
    def test_parse(self):
        e = parse(f"# c\nFennec org.mozilla.fennec_fdroid 1610020 f.apk {H} {H} arm64\n")[0]
        self.assertEqual((e["module"], e["versionCode"], e["abi"]), ("Fennec", 1610020, "arm64"))
        with self.assertRaises(SystemExit):
            parse(f"X p 1 f.apk {H} {H} mips\n")
        with self.assertRaises(SystemExit):
            parse("X p 1 f.apk short short\n")

    def test_module_is_a_preinstall_file_not_an_apk(self):
        bp = module(parse(f"FDroid org.fdroid.fdroid 1 o.apk {H} {H}\n")[0])
        self.assertIn('name: "preinstall_FDroid"', bp)
        self.assertIn('filename: "FDroid.preinstall"', bp)
        self.assertIn('sub_dir: "preinstall"', bp)
        self.assertNotIn(".apk\",\n    sub_dir", bp.replace('src: "o.apk"', ""))


if __name__ == "__main__":
    unittest.main()

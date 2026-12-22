# SPDX-License-Identifier: Apache-2.0
"""Google apps the LineageOS way (gapps/gapps.txt, tools/vblobs/gapps.py) and the
stock build identity (PRODUCT_BUILD_PROP_OVERRIDES); GrapheneOS GmsCompat is gone."""

import json
import pathlib
import re
import unittest

from vblobs.ports import compare, installed_path, module, parse, presigned

VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]


def _read(rel: str) -> str:
    return (VIBEOS_ROOT / rel).read_text(encoding="utf-8")


class GappsListing(unittest.TestCase):
    def setUp(self):
        self.entries = parse(_read("gapps/gapps.txt"))
        self.by_path = {e["path"]: e for e in self.entries}

    def test_core_set(self):
        apex = self.by_path["/apex/com.google.android.gmssystem.prodvic.apex"]
        self.assertEqual((apex["image"], apex["kind"], apex["apps"]),
                         ("product", "apex", "PrebuiltGmsCoreVic"))
        for path, image in (("/priv-app/GoogleServicesFramework/GoogleServicesFramework.apk", "system_ext"),
                            ("/priv-app/Phonesky/Phonesky.apk", "product")):
            e = self.by_path[path]
            self.assertEqual(e["image"], image)
            self.assertTrue(presigned(e), path)
        for path in ("/etc/permissions/privapp-permissions-google-p.xml",
                     "/etc/permissions/privapp-permissions-google-se.xml",
                     "/etc/sysconfig/google.xml",
                     "/etc/sysconfig/allowed_apex_com.google.android.gmssystem.xml"):
            self.assertIn(path, self.by_path)

    def test_every_entry_pins_a_sha256(self):
        for e in self.entries:
            self.assertRegex(e["sha256"], r"^[0-9a-f]{64}$", e["path"])

    def test_presigned_app_module_keeps_googles_signature(self):
        e = self.by_path["/priv-app/Phonesky/Phonesky.apk"]
        name, bp = module(e)
        self.assertEqual(name, "Phonesky")
        self.assertIn("android_app_import", bp)
        self.assertIn("presigned: true", bp)
        self.assertIn("preprocessed: true", bp)
        self.assertIn("privileged: true", bp)
        self.assertNotIn("certificate", bp)

    def test_apex_module(self):
        e = self.by_path["/apex/com.google.android.gmssystem.prodvic.apex"]
        name, bp = module(e)
        self.assertEqual(name, "com.google.android.gmssystem.prodvic")
        self.assertIn("prebuilt_apex", bp)
        self.assertIn('apps: ["PrebuiltGmsCoreVic"]', bp)
        self.assertIn('filename: "com.google.android.gmssystem.prodvic.apex"', bp)
        self.assertEqual(installed_path(e), "/apex/com.google.android.gmssystem.prodvic.apex")

    def test_presigned_and_apex_must_be_byte_identical(self):
        self.assertEqual(compare("presigned", b"a", b"a"), [])
        self.assertEqual(compare("presigned", b"a", b"b"), ["content differs"])
        self.assertEqual(compare("apex", b"a", b"b"), ["content differs"])

    def test_parse_rejects_misplaced_apex_options(self):
        with self.assertRaises(SystemExit):
            parse("product:/etc/x.xml ab etc apps=Foo\n")
        with self.assertRaises(SystemExit):
            parse("product:/priv-app/x.apex ab apex\n")


class Wiring(unittest.TestCase):
    def test_common_mk_ships_gapps_not_gmscompat(self):
        common = _read("config/common.mk")
        self.assertIn("vendor/vibeos/gapps/gapps.mk", common)
        self.assertNotIn("grapheneos", common)
        self.assertNotIn("preinstall_GmsCore", common)
        self.assertNotIn("preinstall_PlayStore", common)
        self.assertIn("vendor/vibeos-gapps/gapps.mk", _read("gapps/gapps.mk"))
        self.assertFalse((VIBEOS_ROOT / "third_party" / "grapheneos").exists())

    def test_no_gmscompat_patches_left(self):
        for p in (VIBEOS_ROOT / "patches").rglob("*.patch"):
            text = p.read_text(encoding="utf-8", errors="replace")
            self.assertNotRegex(text, r"(?i)gmscompat", str(p))

    def test_release_stages_and_checks_gapps(self):
        vos = _read("vos")
        self.assertIn("for step in ports carrierconfig gapps; do", vos)
        self.assertIn("gapps-check", vos)
        self.assertIn("gapps-check", _read("tools/release/sign.sh"))

    def test_prop_override_patches_are_lineageos(self):
        soong = _read("patches/build/soong/0001-Add-support-for-prop-overrides.patch")
        make = _read("patches/build/make/0001-Export-PRODUCT_BUILD_PROP_OVERRIDES-to-soong.patch")
        self.assertIn("def override_config(config):", soong)
        self.assertIn("cherry picked from LineageOS/android_build_soong commit ce1cbac44a", soong)
        self.assertIn("add_json_list, PRODUCT_BUILD_PROP_OVERRIDES", make)
        self.assertIn("cherry picked from LineageOS/android_build commit 74630ce741", make)
        fp = _read("patches/build/soong/0002-gen_build_prop-Set-ro.build.fingerprint.patch")
        self.assertIn("+  print(f\"ro.build.fingerprint?={config['BuildFingerprint']}\")", fp)
        self.assertIn("commit a73ba9166c", fp)
        order = _read("patches/build/soong/0003-gen_build_prop-Fix-forced-system-partition-props-ove.patch")
        self.assertIn("commit 52b8d58d02", order)


class StockIdentity(unittest.TestCase):
    def _overrides(self, dev: str) -> str:
        mk = _read(f"products/vibeos_{dev}.mk")
        m = re.search(r"PRODUCT_BUILD_PROP_OVERRIDES \+= \\\n((?:    .*\n)+)", mk)
        self.assertIsNotNone(m, dev)
        return m.group(1)

    def test_fingerprint_is_the_stock_one(self):
        for dev, brand in (("macan", "OnePlus"), ("grizzly", "google")):
            stock = json.loads(_read(f"devices/{dev}/device.json"))["stock"]["fingerprint"]
            self.assertIn(f"BuildFingerprint={stock} ", self._overrides(dev) + " ")
            self.assertTrue(stock.endswith(":user/release-keys"), stock)
            self.assertIn(f"PRODUCT_BRAND := {brand}\n", _read(f"products/vibeos_{dev}.mk"))

    def test_description_matches_fingerprint(self):
        for dev in ("macan", "grizzly"):
            o = self._overrides(dev)
            desc = re.search(r'BuildDesc="([^"]+)"', o).group(1)
            fp = re.search(r"BuildFingerprint=(\S+)", o).group(1)
            build_id = fp.split(":")[1].split("/")[1]  # <brand>/<name>/<dev>:17/<id>/<inc>:user/..
            self.assertIn(f" 17 {build_id} ", desc)
            self.assertTrue(desc.endswith(" release-keys"), desc)
            self.assertTrue(desc.split()[0].endswith("-user"), desc)


if __name__ == "__main__":
    unittest.main()

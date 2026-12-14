# SPDX-License-Identifier: Apache-2.0
import io
import unittest
import zipfile

from vblobs.overlays import parse_dump, value_xml
from vblobs.ports import compare, image_path, installed, module, parse


def _zip(entries: dict, stored=()) -> bytes:
    b = io.BytesIO()
    with zipfile.ZipFile(b, "w") as z:
        for n, data in entries.items():
            z.writestr(n, data, zipfile.ZIP_STORED if n in stored else zipfile.ZIP_DEFLATED)
    return b.getvalue()


class Ports(unittest.TestCase):
    def test_parse(self):
        got = parse("# c\nsystem_ext:/priv-app/ims/ims.apk  ab  app  certificate=platform\n"
                    "system_ext:/priv-app/ims/lib/arm64/x.so - link target=/system_ext/lib64/x.so\n")
        self.assertEqual(got[0], {"image": "system_ext", "path": "/priv-app/ims/ims.apk",
                                  "sha256": "ab", "kind": "app", "certificate": "platform"})
        self.assertEqual(got[1]["target"], "/system_ext/lib64/x.so")
        with self.assertRaises(SystemExit):
            parse("vendor:/bin/x ab lib\n")

    def test_module_app_is_resigned(self):
        name, bp = module({"image": "system_ext", "path": "/priv-app/ims/ims.apk", "kind": "app",
                           "certificate": "platform"})
        self.assertEqual(name, "ims")
        self.assertIn('certificate: "platform"', bp)
        self.assertIn("privileged: true", bp)
        self.assertNotIn("presigned", bp)

    def test_module_bin_etc(self):
        name, bp = module({"image": "system_ext", "path": "/bin/horae", "kind": "bin"})
        self.assertEqual(name, "horae")
        self.assertIn("cc_prebuilt_binary", bp)
        self.assertIn("strip: { none: true }", bp)
        name, bp = module({"image": "system_ext", "path": "/etc/init/horae.rc", "kind": "etc"})
        self.assertEqual(name, "port_etc_init_horae.rc")
        self.assertIn('sub_dir: "init"', bp)
        self.assertIn('filename: "horae.rc"', bp)
        with self.assertRaises(SystemExit):
            module({"image": "system_ext", "path": "/xbin/horae", "kind": "bin"})
        with self.assertRaises(SystemExit):
            module({"image": "system_ext", "path": "/usr/x.conf", "kind": "etc"})

    def test_system_lib_to_system_ext(self):
        e = parse("system:/lib64/android.hardware.health-V1-ndk.so ab lib to=system_ext "
                  "name=port_android.hardware.health-V1-ndk\n")[0]
        self.assertEqual(image_path(e), "/system/lib64/android.hardware.health-V1-ndk.so")
        self.assertEqual(installed(e), "system_ext")
        name, bp = module(e)
        self.assertEqual(name, "port_android.hardware.health-V1-ndk")
        self.assertIn('stem: "android.hardware.health-V1-ndk"', bp)
        self.assertIn("system_ext_specific: true", bp)
        name, bp = module(parse("system:/lib64/libx.so ab lib\n")[0])
        self.assertNotIn("_specific", bp)
        with self.assertRaises(SystemExit):
            parse("system:/lib64/libx.so ab lib to=vendor\n")

    def test_apk_signature_ignored_content_not(self):
        stock = _zip({"classes.dex": b"dex", "AndroidManifest.xml": b"m", "META-INF/CERT.RSA": b"a"},
                     stored={"classes.dex"})
        resigned = _zip({"classes.dex": b"dex", "AndroidManifest.xml": b"m", "META-INF/OTHER.RSA": b"b"},
                        stored={"classes.dex"})
        self.assertEqual(compare("app", stock, resigned), [])
        recompressed = _zip({"classes.dex": b"dex", "AndroidManifest.xml": b"m"})
        self.assertEqual(compare("app", stock, recompressed), ["classes.dex: compression differs"])
        changed = _zip({"classes.dex": b"DEX", "AndroidManifest.xml": b"m"}, stored={"classes.dex"})
        self.assertEqual(compare("app", stock, changed), ["classes.dex: content differs"])

    def test_jar_compares_dex_only(self):
        a = _zip({"classes.dex": b"d", "META-INF/MANIFEST.MF": b"1"})
        self.assertEqual(compare("jar", a, _zip({"classes.dex": b"d"})), [])
        self.assertTrue(compare("jar", a, _zip({"classes.dex": b"e"})))
        self.assertTrue(compare("jar", _zip({"x": b""}), _zip({"x": b""})))   # no dex at all

    def test_lib_exact(self):
        self.assertEqual(compare("lib", b"x", b"x"), [])
        self.assertTrue(compare("lib", b"x", b"y"))


DUMP = """Binary APK
Package name=android id=7f
  type array id=01 entryCount=1
    resource 0x7f010000 array/config_tether_usb_regexs
      () (array) size=2
        ["usb\\d", "rndis\\d"]
  type bool id=02 entryCount=1
    resource 0x7f020000 bool/config_dual_bar
      (mcc310-mnc120) true
"""


class Overlays(unittest.TestCase):
    def test_array_stops_at_its_end(self):
        got = parse_dump(DUMP)
        self.assertEqual(got["array/config_tether_usb_regexs"], {"": '["usb\\d", "rndis\\d"]'})
        self.assertEqual(got["bool/config_dual_bar"], {"mcc310-mnc120": "true"})

    def test_string_escapes(self):
        x = value_xml("array", "r", '["usb\\d", "it\'s", "a&b"]')
        self.assertIn("<item>usb\\\\d</item>", x)
        self.assertIn("<item>it\\'s</item>", x)
        self.assertIn("<item>a&amp;b</item>", x)
        with self.assertRaises(SystemExit):
            value_xml("array", "r", '["a"b", "c"]')
        self.assertIn('<string name="q" translatable="false">a\\"b</string>', value_xml("string", "q", '"a"b"'))
        self.assertEqual(value_xml("string", "s", "@string/x"),
                         '    <string name="s" translatable="false">@string/x</string>')
        self.assertIn("<integer-array", value_xml("array", "i", "[1, -2]"))

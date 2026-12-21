# SPDX-License-Identifier: Apache-2.0
import io
import unittest
import zipfile

from vblobs.overlays import parse_dump, value_xml
from vblobs.ports import compare, image_path, installed, installed_path, module, parse, staged_rel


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
        self.assertNotIn("stem:", bp)
        renamed = parse("system_ext:/bin/horae ab bin name=port_horae\n")[0]
        name, bp = module(renamed)
        self.assertEqual(name, "port_horae")
        self.assertIn('stem: "horae"', bp)
        self.assertEqual(installed_path(renamed), "/bin/horae")
        name, bp = module({"image": "system_ext", "path": "/etc/init/horae.rc", "kind": "etc"})
        self.assertEqual(name, "port_etc_init_horae.rc")
        self.assertIn('sub_dir: "init"', bp)
        self.assertIn('filename: "horae.rc"', bp)
        with self.assertRaises(SystemExit):
            module({"image": "system_ext", "path": "/xbin/horae", "kind": "bin"})
        with self.assertRaises(SystemExit):
            module({"image": "system_ext", "path": "/usr/x.conf", "kind": "etc"})

    def test_module_bin_subdir(self):
        e = parse("system_ext:/bin/hw/vendor.google.whitechapel.audio.hal.parserservice ab bin\n")[0]
        self.assertEqual(installed_path(e), "/bin/hw/vendor.google.whitechapel.audio.hal.parserservice")
        name, bp = module(e)
        self.assertEqual(name, "vendor.google.whitechapel.audio.hal.parserservice")
        self.assertIn("cc_prebuilt_binary", bp)
        self.assertIn('relative_install_path: "hw"', bp)
        self.assertIn("system_ext_specific: true", bp)
        self.assertNotIn("stem:", bp)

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

    def test_my_product_etc_to_system_ext(self):
        e = parse("my_product:/etc/vibrator/effect_waveform.xml ab etc to=system_ext\n")[0]
        self.assertEqual(image_path(e), "/etc/vibrator/effect_waveform.xml")
        self.assertEqual(installed(e), "system_ext")
        name, bp = module(e)
        self.assertEqual(name, "port_etc_vibrator_effect_waveform.xml")
        self.assertIn("system_ext_specific: true", bp)
        self.assertIn('sub_dir: "vibrator"', bp)
        self.assertIn('filename: "effect_waveform.xml"', bp)
        self.assertIn('src: "my_product/etc/vibrator/effect_waveform.xml"', bp)
        # my_product cannot be installed directly; to=<partition> is required.
        with self.assertRaises(SystemExit):
            parse("my_product:/etc/vibrator/effect_waveform.xml ab etc\n")

    def test_my_stock_etc_with_sub_dir(self):
        e = parse("my_stock:/oplus/sys_alarm_filterpackages_list.xml ab etc to=system_ext sub_dir=oplus\n")[0]
        self.assertEqual(image_path(e), "/oplus/sys_alarm_filterpackages_list.xml")
        self.assertEqual(installed(e), "system_ext")
        self.assertEqual(installed_path(e), "/etc/oplus/sys_alarm_filterpackages_list.xml")
        name, bp = module(e)
        self.assertEqual(name, "port_etc_oplus_sys_alarm_filterpackages_list.xml")
        self.assertIn("system_ext_specific: true", bp)
        self.assertIn('sub_dir: "oplus"', bp)
        self.assertIn('filename: "sys_alarm_filterpackages_list.xml"', bp)
        self.assertIn('src: "my_stock/oplus/sys_alarm_filterpackages_list.xml"', bp)
        # my_stock cannot be installed directly; to=<partition> is required.
        with self.assertRaises(SystemExit):
            parse("my_stock:/oplus/sys_alarm_filterpackages_list.xml ab etc sub_dir=oplus\n")
        # sub_dir only allowed on etc and must be relative.
        with self.assertRaises(SystemExit):
            parse("system_ext:/lib64/libx.so ab lib sub_dir=oplus\n")
        with self.assertRaises(SystemExit):
            parse("my_stock:/oplus/a.xml ab etc to=system_ext sub_dir=/oplus\n")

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


    def test_renamed_jar_and_my_product_overlay_jar(self):
        e = parse("system_ext:/framework/androidx.camera.extensions.impl.jar ab jar "
                  "name=port_androidx.camera.extensions.impl\n")[0]
        name, bp = module(e)
        self.assertEqual(name, "port_androidx.camera.extensions.impl")
        self.assertIn('stem: "androidx.camera.extensions.impl"', bp)
        self.assertEqual(installed_path(e), "/framework/androidx.camera.extensions.impl.jar")

        e2 = parse("my_product:/product_overlay/framework/com.oplus.camera.unit.sdk.jar ab jar "
                   "to=system_ext\n")[0]
        name2, bp2 = module(e2)
        self.assertEqual(name2, "com.oplus.camera.unit.sdk")
        self.assertNotIn("stem:", bp2)
        self.assertIn("system_ext_specific: true", bp2)
        self.assertEqual(installed_path(e2), "/framework/com.oplus.camera.unit.sdk.jar")

        e3 = parse("system:/app/ExtensionsService/ExtensionsService.apk ab app to=system_ext "
                   "certificate=platform name=port_ExtensionsService\n")[0]
        name3, bp3 = module(e3)
        self.assertEqual(name3, "port_ExtensionsService")
        self.assertEqual(installed_path(e3), "/app/port_ExtensionsService/port_ExtensionsService.apk")

    def test_lib_exact(self):
        self.assertEqual(compare("lib", b"x", b"x"), [])
        self.assertTrue(compare("lib", b"x", b"y"))

    def test_zip_entry_lib_to_system_ext(self):
        e = parse("my_product:/app/OplusCamera/OplusCamera.apk ab lib to=system_ext "
                  "zip_entry=lib/arm64-v8a/libJniMetaTransform.so\n")[0]
        self.assertEqual(installed(e), "system_ext")
        self.assertEqual(installed_path(e), "/lib64/libJniMetaTransform.so")
        self.assertEqual(staged_rel(e), "my_product/lib64/libJniMetaTransform.so")
        name, bp = module(e)
        self.assertEqual(name, "libJniMetaTransform")
        self.assertIn("system_ext_specific: true", bp)
        self.assertIn('srcs: ["my_product/lib64/libJniMetaTransform.so"]', bp)
        self.assertNotIn("stem:", bp)
        with self.assertRaises(SystemExit):
            parse("my_product:/app/X/X.apk ab etc to=system_ext zip_entry=assets/x\n")
        with self.assertRaises(SystemExit):
            parse("my_product:/app/X/X.apk ab lib to=system_ext zip_entry=/abs.so\n")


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

    def test_unitless_float_dimen_and_unit_dimen(self):
        self.assertEqual(
            value_xml("dimen", "config_keyboardHapticFeedbackFixedAmplitude", "0.62"),
            '    <item name="config_keyboardHapticFeedbackFixedAmplitude" format="float" type="dimen">0.62</item>',
        )
        self.assertEqual(
            value_xml("dimen", "rounded_corner_radius", "157px"),
            '    <dimen name="rounded_corner_radius">157px</dimen>',
        )

    def test_overlay_target_map(self):
        from vblobs.config import Device
        from vblobs.overlays import overlay_target_map
        dev_no_map = Device({"codename": "macan", "oem": "oneplus", "overlays": {"sources": []}}, "/tmp")
        self.assertEqual(overlay_target_map(dev_no_map), {})
        dev_mapped = Device(
            {
                "codename": "grizzly",
                "oem": "google",
                "overlays": {
                    "target_map": {"com.google.android.wifi.resources": "com.android.wifi.resources"},
                },
            },
            "/tmp",
        )
        self.assertEqual(
            overlay_target_map(dev_mapped),
            {"com.google.android.wifi.resources": "com.android.wifi.resources"},
        )


class PortsCheckListing(unittest.TestCase):
    """ports-check reads the listing it is given (a release's snapshot), not the
    device's current ports.txt, which may already name files for the next release."""

    def test_snapshot_decides(self):
        import hashlib
        import os
        import tempfile
        from unittest import mock
        from vblobs import ports
        conf = b"x=1\n"
        sha = hashlib.sha256(conf).hexdigest()
        with tempfile.TemporaryDirectory() as d:
            dev = mock.Mock(dir=os.path.join(d, "dev"), oem="oem", codename="dev")
            os.makedirs(dev.dir)
            staged = os.path.join(d, "vendor", "oem", "dev", "ports", "system_ext", "etc")
            os.makedirs(staged)
            with open(os.path.join(staged, "a.conf"), "wb") as f:
                f.write(conf)
            tf = os.path.join(d, "tf", "SYSTEM_EXT", "etc")
            os.makedirs(tf)
            with open(os.path.join(tf, "a.conf"), "wb") as f:
                f.write(conf)
            old = f"system_ext:/etc/a.conf  {sha}  etc\n"
            snapshot = os.path.join(d, "snapshot.txt")
            with open(snapshot, "w") as f:
                f.write(old)
            with open(os.path.join(dev.dir, "ports.txt"), "w") as f:   # the tree moved on
                f.write(old + f"system_ext:/etc/b.conf  {'0' * 64}  etc\n")
            with mock.patch.object(ports, "SRC", d):
                self.assertTrue(ports.ports_check(dev, os.path.join(d, "tf"), "-", snapshot))
                with self.assertRaises(FileNotFoundError):   # b.conf was never staged
                    ports.ports_check(dev, os.path.join(d, "tf"))

    def test_my_product_to_system_ext_ports_check(self):
        import hashlib
        import os
        import tempfile
        from unittest import mock
        from vblobs import ports
        xml = b"<effects/>\n"
        sha = hashlib.sha256(xml).hexdigest()
        with tempfile.TemporaryDirectory() as d:
            dev = mock.Mock(dir=os.path.join(d, "dev"), oem="oem", codename="dev")
            os.makedirs(dev.dir)
            staged = os.path.join(d, "vendor", "oem", "dev", "ports", "my_product", "etc", "vibrator")
            os.makedirs(staged)
            with open(os.path.join(staged, "effect_waveform.xml"), "wb") as f:
                f.write(xml)
            tf = os.path.join(d, "tf", "SYSTEM_EXT", "etc", "vibrator")
            os.makedirs(tf)
            with open(os.path.join(tf, "effect_waveform.xml"), "wb") as f:
                f.write(xml)
            with open(os.path.join(dev.dir, "ports.txt"), "w") as f:
                f.write(f"my_product:/etc/vibrator/effect_waveform.xml  {sha}  etc  to=system_ext\n")
            with mock.patch.object(ports, "SRC", d):
                self.assertTrue(ports.ports_check(dev, os.path.join(d, "tf")))
                with open(os.path.join(tf, "effect_waveform.xml"), "wb") as f:
                    f.write(b"<modified/>\n")
                self.assertFalse(ports.ports_check(dev, os.path.join(d, "tf")))

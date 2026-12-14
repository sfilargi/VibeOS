# SPDX-License-Identifier: Apache-2.0
import io
import os
import stat
import tempfile
import unittest
import zipfile

from vblobs import carrierconfig as cc
from vblobs.tests.test_axml import carrier_config_xml

TEXT = b'<?xml version="1.0" encoding="utf-8"?>\n<carrier_config_list><carrier_config/></carrier_config_list>\n'
TEST_APK = ("system_ext", "/priv-app/TelephonyProvider/TelephonyProvider.apk")


def _zip(entries: dict) -> bytes:
    b = io.BytesIO()
    with zipfile.ZipFile(b, "w") as z:
        for n, data in entries.items():
            z.writestr(n, data)
    return b.getvalue()


def stock_images(extra_tree_file=None) -> tuple:
    """read(image, path) and tree(image, path) over a small fake stock."""
    apks = {apk: {} for apk in set(cc.ASSETS) | set(cc.RES_XML.values()) | set(cc.TEST)}
    apks[cc.APP].update({"assets/carrier_config_carrierid_1_T-Mobile-US.xml": TEXT,
                         "assets/satellite/sats.dat": b"\x00\x01",
                         "classes.dex": b"dex"})
    apks[cc.OPLUS_RRO]["assets/oplus_carrier_config_carrierid_1_T-Mobile-US.xml"] = TEXT
    for name, apk in cc.RES_XML.items():
        apks[apk][f"res/xml/{name}.xml"] = carrier_config_xml()
    apks[TEST_APK]["assets/latest_carrier_id/carrier_list.textpb"] = b"version: 1\n"
    files = {cc.source(apk): _zip(e) for apk, e in apks.items()}
    for image, path in cc.FILES:
        files[f"{image}:{path}"] = TEXT
    trees = {
        ("my_region", "/global/etc/extension"): {
            "oplus_carrier_config.xml": TEXT, "oplus_carrier_config_no_sim.xml": TEXT,
            "1165S1Y!Mobile_Softbank/carrierReady/oplus_carrier_config.xml": TEXT,
            "1165S1Y!Mobile_Softbank/carrierReady/app_feature.xml": b"x"},
        ("my_product", "/etc/extension"): {"1082_Telia-EE/carrierReady/oplus_carrier_config.xml": TEXT},
        ("my_region", "/etc/extension"): {},
    }
    if extra_tree_file:
        trees[("my_product", "/etc/extension")][extra_tree_file] = TEXT
    return (lambda image, path: files[f"{image}:{path}"]), (lambda image, path: trees[(image, path)])


class CarrierConfig(unittest.TestCase):
    def test_split_source(self):
        self.assertEqual(cc.split_source("system_ext:/priv-app/A/A.apk!assets/x!y.xml"),
                         ("system_ext", "/priv-app/A/A.apk", "assets/x!y.xml"))
        self.assertEqual(cc.split_source("my_region:/global/etc/extension/1165S1Y!Mobile_Softbank/x.xml"),
                         ("my_region", "/global/etc/extension/1165S1Y!Mobile_Softbank/x.xml", ""))

    def test_parse_list(self):
        sha = "ab" * 32
        got = cc.parse_list(f"# c\nmy_region:/global/etc/extension/1312_Lyca Mobile-TN/x.xml {sha}\n\n"
                            f"product:/overlay/O.apk!res/xml/v.xml {sha}\n")
        self.assertEqual(got, {"my_region:/global/etc/extension/1312_Lyca Mobile-TN/x.xml": sha,
                               "product:/overlay/O.apk!res/xml/v.xml": sha})
        for bad in (f"vendor:/x {sha}", f"product:x {sha}", f"product:/a/../b {sha}", "product:/x ab",
                    f"product:/x {sha}\nproduct:/x {sha}"):
            with self.assertRaises(SystemExit, msg=bad):
                cc.parse_list(bad + "\n")

    def test_dest(self):
        self.assertIsNone(cc.dest(cc.source(cc.APP)))
        self.assertEqual(cc.dest(cc.source(cc.APP, "assets/satellite/s.dat")), "aosp/satellite/s.dat")
        self.assertEqual(cc.dest(cc.source(cc.OPLUS_RRO, "assets/o.xml")), "oplus/o.xml")
        self.assertEqual(cc.dest(cc.source(cc.OPLUS_RRO, "res/xml/vendor_oplus_common.xml")),
                         "res/vendor_oplus_common.xml")
        self.assertEqual(cc.dest(cc.source(TEST_APK, "assets/latest_carrier_id/carrier_list.textpb")),
                         "test/carrier_list.textpb")
        self.assertEqual(cc.dest("my_product:/etc/extension/a/carrierReady/oplus_carrier_config.xml"),
                         "my_product/etc/extension/a/carrierReady/oplus_carrier_config.xml")
        with self.assertRaises(SystemExit):  # vendor.xml comes from the QTI overlay, not the app
            cc.dest(cc.source(cc.APP, "res/xml/vendor.xml"))

    def test_collect_check_write(self):
        read, tree = stock_images()
        files = cc.collect(read, tree)
        self.assertIn("my_region:/global/etc/extension/1165S1Y!Mobile_Softbank/carrierReady/oplus_carrier_config.xml",
                      files)
        self.assertNotIn("my_region:/global/etc/extension/1165S1Y!Mobile_Softbank/carrierReady/app_feature.xml",
                         files)
        self.assertNotIn(cc.source(cc.APP, "classes.dex"), files)
        listed = cc.parse_list(cc.render_list("B", files))
        self.assertEqual(cc.check(files, listed), [])

        changed = dict(files)
        changed["my_product:/etc/vendor_oplus_carriername.xml"] = b"other"
        del changed["my_region:/global/etc/extension/oplus_carrier_config.xml"]
        changed["my_region:/etc/extension/9_X/carrierReady/oplus_carrier_config.xml"] = TEXT
        errs = cc.check(changed, listed)
        self.assertEqual(len(errs), 3)
        self.assertTrue(any("not in carrierconfig.txt" in e for e in errs))
        self.assertTrue(any("not in the stock images" in e for e in errs))
        self.assertTrue(any("sha256" in e for e in errs))

        with tempfile.TemporaryDirectory() as out:
            n = cc.write(os.path.join(out, "cc"), "B", files)
            self.assertEqual(n, len([s for s in files if cc.dest(s)]))
            data = os.path.join(out, "cc", "data")
            with open(os.path.join(data, "res", "vendor.xml")) as f:
                text = f.read()
            self.assertIn('<int name="a_int" value="-2" />', text)
            self.assertIn("CarrierConfigResCommon_Sys.apk!res/xml/vendor.xml", text)
            with open(os.path.join(data, "aosp", "carrier_config_carrierid_1_T-Mobile-US.xml"), "rb") as f:
                self.assertEqual(f.read(), TEXT)
            p = os.path.join(data, "my_region/global/etc/extension/1165S1Y!Mobile_Softbank/carrierReady/"
                             "oplus_carrier_config.xml")
            self.assertEqual(stat.S_IMODE(os.stat(p).st_mode), 0o444)
            with open(os.path.join(out, "cc", "Android.bp")) as f:
                bp = f.read()
            self.assertIn("android_app {", bp)
            self.assertIn('name: "VibeOSCarrierConfig"', bp)
            self.assertIn('defaults: ["VibeOSCarrierConfig-defaults"]', bp)
            self.assertIn('asset_dirs: ["data"]', bp)
            self.assertTrue(os.path.exists(os.path.join(data, "aosp", "satellite", "sats.dat")))
            # The replay test's file is not an asset.
            self.assertTrue(os.path.exists(os.path.join(out, "cc", "test", "carrier_list.textpb")))
            self.assertFalse(os.path.exists(os.path.join(data, "test")))

    def test_unknown_carrier_config_file_in_a_tree_fails(self):
        read, tree = stock_images("1082_Telia-EE/oplus_carrier_config_x.xml")
        with self.assertRaises(SystemExit):
            cc.collect(read, tree)


if __name__ == "__main__":
    unittest.main()

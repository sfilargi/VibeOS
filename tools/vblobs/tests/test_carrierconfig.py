# SPDX-License-Identifier: Apache-2.0
import io
import os
import re
import tempfile
import unittest
import xml.etree.ElementTree as ET
import zipfile

from vblobs.vendors.oplus import carrierconfig as cc
from vblobs.config import SRC
from vblobs.tests.test_axml import carrier_config_xml

HERE = os.path.dirname(os.path.abspath(__file__))
VIBEOS = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
MACAN_CC = os.path.join(VIBEOS, "devices", "macan", "carrierconfig")
MACAN_MK = os.path.join(VIBEOS, "devices", "macan", "device.mk")

TEXT = b'<?xml version="1.0" encoding="utf-8"?>\n<carrier_config_list><carrier_config/></carrier_config_list>\n'

CARRIER_LIST_XML = b"""<?xml version="1.0" encoding="utf-8"?>
<carrier_list>
  <carrier carrier_id="1001_Alpha" country_region_code="US">
    <siminfo mccmnc="310260" />
  </carrier>
  <carrier carrier_id="1001S1Sub_Alpha" country_region_code="US">
    <siminfo mccmnc="310260" gid1="1A2B" />
  </carrier>
  <carrier carrier_id="1002_Beta" country_region_code="DE">
    <siminfo mccmnc="26201" />
  </carrier>
</carrier_list>
"""

ALPHA_EXT_XML = b"""<?xml version="1.0" encoding="utf-8"?>
<carrier_config_list>
  <carrier_config>
    <boolean name="carrier_volte_available_bool" value="true" />
    <boolean name="carrier_wfc_ims_available_bool" value="true" />
    <boolean name="vonr_enabled_bool" value="true" />
    <int name="volte_status" value="1" />
    <int name="volte_visible" value="1" />
    <int name="vowifi_status" value="1" />
    <int name="vowifi_preferred_mode" value="1" />
    <int name="vo5g_visible" value="1" />
    <boolean name="oplus_only_dummy_flag" value="true" />
  </carrier_config>
</carrier_config_list>
"""

SUB_ALPHA_EXT_XML = b"""<?xml version="1.0" encoding="utf-8"?>
<carrier_config_list>
  <carrier_config>
    <int name="vowifi_status" value="0" />
    <int name="volte_visible" value="0" />
  </carrier_config>
</carrier_config_list>
"""

BETA_EXT_XML = b"""<?xml version="1.0" encoding="utf-8"?>
<carrier_config_list>
  <carrier_config>
    <boolean name="carrier_volte_available_bool" value="true" />
    <int name="volte_status" value="1" />
    <int name="vowifi_status" value="0" />
    <string name="gps.nfw_proxy_apps">com.oplus.locationproxy</string>
  </carrier_config>
</carrier_config_list>
"""

GLOBAL_EXT_XML = b"""<?xml version="1.0" encoding="utf-8"?>
<carrier_config_list>
  <carrier_config>
    <string name="gps.supl_host">supl.google.com</string>
    <string name="gps.nfw_proxy_apps">com.oplus.locationproxy</string>
    <int name="volte_status" value="1" />
    <int name="volte_visible" value="1" />
    <int name="vo5g_visible" value="1" />
  </carrier_config>
</carrier_config_list>
"""

GLOBAL_NOSIM_XML = b"""<?xml version="1.0" encoding="utf-8"?>
<carrier_config_list>
  <carrier_config>
    <string name="gps.supl_host">supl.google.com</string>
    <string name="gps.nfw_proxy_apps">com.oplus.locationproxy</string>
  </carrier_config>
</carrier_config_list>
"""

FAKE_TEXTPB = """
carrier_id {
  canonical_id: 1
  carrier_name: "Alpha"
  carrier_attribute {
    mccmnc_tuple: "310260"
  }
}
carrier_id {
  canonical_id: 2001
  parent_canonical_id: 1
  carrier_name: "SubAlpha"
  carrier_attribute {
    mccmnc_tuple: "310260"
    gid1: "1A2B"
  }
}
carrier_id {
  canonical_id: 2395
  carrier_name: "Beta"
  carrier_attribute {
    mccmnc_tuple: "26201"
  }
}
"""


def _zip(entries: dict) -> bytes:
    b = io.BytesIO()
    with zipfile.ZipFile(b, "w") as z:
        for n, data in entries.items():
            z.writestr(n, data)
    return b.getvalue()


def stock_images(extra_tree_file=None) -> tuple:
    """read(image, path) and tree(image, path) over a synthetic stock dump."""
    apks = {apk: {} for apk in set(cc.ASSETS) | set(cc.RES_XML.values())}
    apks[cc.APP].update({
        "assets/carrier_config_carrierid_1_Alpha.xml": TEXT,
        "assets/carrier_config_no_sim.xml": TEXT,
        "classes.dex": b"dex",
    })
    apks[cc.OPLUS_RRO]["assets/oplus_carrier_config_carrierid_1_Alpha.xml"] = TEXT
    for name, apk in cc.RES_XML.items():
        apks[apk][f"res/xml/{name}.xml"] = carrier_config_xml()
    files = {cc.source(apk): _zip(e) for apk, e in apks.items()}
    files["my_region:/global/oplus_carrier_list.xml"] = CARRIER_LIST_XML
    files["my_product:/etc/vendor_oplus_carriername.xml"] = TEXT
    trees = {
        ("my_region", "/global/etc/extension"): {
            "oplus_carrier_config.xml": GLOBAL_EXT_XML,
            "oplus_carrier_config_no_sim.xml": GLOBAL_NOSIM_XML,
            "1001_Alpha/carrierReady/oplus_carrier_config.xml": ALPHA_EXT_XML,
            "1001S1Sub_Alpha/carrierReady/oplus_carrier_config.xml": SUB_ALPHA_EXT_XML,
            "1001_Alpha/carrierReady/app_feature.xml": b"ignored",
        },
        ("my_product", "/etc/extension"): {
            "1002_Beta/carrierReady/oplus_carrier_config.xml": BETA_EXT_XML,
        },
        ("my_region", "/etc/extension"): {},
    }
    if extra_tree_file:
        trees[("my_product", "/etc/extension")][extra_tree_file] = TEXT
    return (lambda image, path: files[f"{image}:{path}"]), (lambda image, path: trees[(image, path)])


class CarrierConfigExtractorTest(unittest.TestCase):
    def test_split_source(self):
        self.assertEqual(
            cc.split_source("system_ext:/priv-app/A/A.apk!assets/x!y.xml"),
            ("system_ext", "/priv-app/A/A.apk", "assets/x!y.xml"),
        )
        self.assertEqual(
            cc.split_source("my_region:/global/etc/extension/1165S1Y!Mobile_Softbank/x.xml"),
            ("my_region", "/global/etc/extension/1165S1Y!Mobile_Softbank/x.xml", ""),
        )

    def test_parse_list(self):
        sha = "ab" * 32
        got = cc.parse_list(
            f"# c\nmy_region:/global/etc/extension/1312_Lyca Mobile-TN/x.xml {sha}\n\n"
            f"product:/overlay/O.apk!res/xml/v.xml {sha}\n"
        )
        self.assertEqual(
            got,
            {
                "my_region:/global/etc/extension/1312_Lyca Mobile-TN/x.xml": sha,
                "product:/overlay/O.apk!res/xml/v.xml": sha,
            },
        )
        for bad in (
            f"vendor:/x {sha}",
            f"product:x {sha}",
            f"product:/a/../b {sha}",
            "product:/x ab",
            f"product:/x {sha}\nproduct:/x {sha}",
        ):
            with self.assertRaises(SystemExit, msg=bad):
                cc.parse_list(bad + "\n")

    def test_dest(self):
        self.assertIsNone(cc.dest(cc.source(cc.APP)))
        self.assertEqual(cc.dest(cc.source(cc.APP, "assets/satellite/s.dat")), "aosp/satellite/s.dat")
        self.assertEqual(cc.dest(cc.source(cc.OPLUS_RRO, "assets/o.xml")), "oplus/o.xml")
        self.assertEqual(
            cc.dest(cc.source(cc.OPLUS_RRO, "res/xml/vendor_oplus_common.xml")),
            "res/vendor_oplus_common.xml",
        )
        self.assertEqual(
            cc.dest("my_product:/etc/extension/a/carrierReady/oplus_carrier_config.xml"),
            "my_product/etc/extension/a/carrierReady/oplus_carrier_config.xml",
        )
        with self.assertRaises(SystemExit):
            cc.dest(cc.source(cc.APP, "res/xml/vendor.xml"))

    def test_collect_and_check(self):
        read, tree = stock_images()
        files = cc.collect(read, tree)
        self.assertIn("my_region:/global/etc/extension/1001_Alpha/carrierReady/oplus_carrier_config.xml", files)
        self.assertNotIn("my_region:/global/etc/extension/1001_Alpha/carrierReady/app_feature.xml", files)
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

    def test_unknown_carrier_config_file_in_a_tree_fails(self):
        read, tree = stock_images("1082_Telia-EE/oplus_carrier_config_x.xml")
        with self.assertRaises(SystemExit):
            cc.collect(read, tree)

    def test_imsi_regex_helpers(self):
        pat = cc.imsi_prefix_to_regex("31026012xx")
        self.assertIsNotNone(re.fullmatch(pat, "310260129912345"))
        self.assertIsNone(re.fullmatch(pat, "310260139912345"))
        self.assertIsNone(re.fullmatch(pat, "31026012"))

        rpat = cc.range_to_regex("262021915688022", "262021915689721")
        for ok in ("262021915688022", "262021915689000", "262021915689721"):
            self.assertIsNotNone(re.fullmatch(rpat, ok), ok)
        for bad in ("262021915688021", "262021915689722", "26202191568802"):
            self.assertIsNone(re.fullmatch(rpat, bad), bad)

    def test_translate_stock_bundle_strips_oplus_and_translates_voice(self):
        allowed = set(cc.AOSP_VOICE_DEFAULTS) | {"gps.supl_host", "gps.nfw_proxy_apps"}
        raw = {
            "carrier_volte_available_bool": {"t": "boolean", "v": True},
            "carrier_wfc_ims_available_bool": {"t": "boolean", "v": True},
            "volte_status": {"t": "int", "v": 1},
            "volte_visible": {"t": "int", "v": 0},
            "vowifi_status": {"t": "int", "v": 1},
            "vowifi_preferred_mode": {"t": "int", "v": 1},
            "vo5g_visible": {"t": "int", "v": 0},
            "oplus_private_key": {"t": "boolean", "v": True},
            "gps.nfw_proxy_apps": {"t": "string", "v": "com.oplus.locationproxy"},
            "gps.supl_host": {"t": "string", "v": "supl.google.com"},
        }
        got = cc.translate_stock_bundle(raw, allowed)
        self.assertEqual(got["enhanced_4g_lte_on_by_default_bool"]["v"], True)
        self.assertEqual(got["hide_enhanced_4g_lte_bool"]["v"], True)
        self.assertEqual(got["carrier_default_wfc_ims_enabled_bool"]["v"], True)
        self.assertEqual(got["carrier_default_wfc_ims_mode_int"]["v"], 1)
        self.assertEqual(got["vonr_setting_visibility_bool"]["v"], False)
        self.assertEqual(got["gps.supl_host"]["v"], "supl.google.com")
        self.assertNotIn("volte_status", got)
        self.assertNotIn("oplus_private_key", got)
        self.assertNotIn("gps.nfw_proxy_apps", got)

        # CAF mode 10 is not a standard AOSP mode and must not overwrite mode_int.
        mode10 = dict(raw, vowifi_preferred_mode={"t": "int", "v": 10})
        got10 = cc.translate_stock_bundle(mode10, allowed)
        self.assertNotIn("carrier_default_wfc_ims_mode_int", got10)

    def test_convert_and_write_rro_end_to_end(self):
        read, tree = stock_images()
        decoded = cc.decode_stock_files(cc.collect(read, tree))
        rules = cc.load_aosp_carrier_rules(FAKE_TEXTPB)
        aosp_keys = set(cc.AOSP_VOICE_DEFAULTS) | {"gps.supl_host", "gps.nfw_proxy_apps"}

        with tempfile.TemporaryDirectory() as tmp:
            aosp_dir = os.path.join(tmp, "aosp_assets")
            os.makedirs(aosp_dir)
            with open(os.path.join(aosp_dir, "carrier_config_no_sim.xml"), "wb") as f:
                f.write(TEXT)
            assets = cc.AospCarrierAssets(aosp_dir)

            v_def, v_blocks, v_nosim = cc.convert_to_aosp_rro(decoded, assets, rules, aosp_keys)
            out_dir = os.path.join(tmp, "out")
            cc.write_rro(out_dir, "macan", "TESTBUILD", v_def, v_blocks, v_nosim)

            with open(os.path.join(out_dir, "Android.bp"), encoding="utf-8") as f:
                bp = f.read()
            self.assertIn("runtime_resource_overlay {", bp)
            self.assertIn('name: "VibeOSMacanCarrierConfigRes"', bp)
            self.assertIn('aaptflags: ["--keep-raw-values"]', bp)

            with open(os.path.join(out_dir, "AndroidManifest.xml"), encoding="utf-8") as f:
                manifest = f.read()
            self.assertIn('android:targetPackage="com.android.carrierconfig"', manifest)
            self.assertIn('android:isStatic="true"', manifest)

            with open(os.path.join(out_dir, "res/xml/vendor_defaults.xml"), "rb") as f:
                vdef_bytes = f.read()
            with open(os.path.join(out_dir, "res/xml/vendor.xml"), "rb") as f:
                vxml_bytes = f.read()
            with open(os.path.join(out_dir, "res/xml/vendor_no_sim.xml"), "rb") as f:
                vnosim_bytes = f.read()

            # Forbidden Oplus package and Oplus-only keys stripped everywhere.
            for blob in (vdef_bytes, vxml_bytes, vnosim_bytes):
                self.assertNotIn(b"com.oplus.", blob)
                self.assertNotIn(b"oplus_only_dummy_flag", blob)
                self.assertNotIn(b"volte_status", blob)

            # Evaluate through pure AOSP DefaultCarrierConfigService semantics.
            rules_by_mm = cc.index_aosp_carrier_rules(rules)

            def eval_aosp(sim):
                cc.resolve_aosp_carrier_id(sim, rules_by_mm)
                b = cc.read_aosp_xml_bytes(vdef_bytes, sim)
                b.update(assets.load_sim(sim))
                b.update(cc.read_aosp_xml_bytes(vxml_bytes, sim))
                return cc.aosp_effective_voice(b)

            alpha = eval_aosp(cc.Sim("310260", imsi="310260000000000"))
            self.assertTrue(alpha["volte_avail"] and alpha["volte_on"])
            self.assertTrue(alpha["wfc_avail"] and alpha["wfc_on"])
            self.assertEqual(alpha["wfc_mode"], 1)
            self.assertTrue(alpha["vonr_enabled"])

            sub_alpha = eval_aosp(cc.Sim("310260", gid1="1A2B", imsi="310260000000000"))
            self.assertTrue(sub_alpha["volte_avail"])
            self.assertFalse(sub_alpha["volte_visible"])
            self.assertFalse(sub_alpha["wfc_on"])

            beta = eval_aosp(cc.Sim("26201", imsi="262010000000000"))
            self.assertTrue(beta["volte_avail"] and beta["volte_on"])
            self.assertFalse(beta["wfc_avail"])


class MacanCarrierConfigOverlayTest(unittest.TestCase):
    """Validates the generated AOSP RRO committed in devices/macan/carrierconfig/."""

    def test_no_oxygen_merge_engine_and_product_wiring(self):
        self.assertFalse(os.path.exists(os.path.join(MACAN_CC, "core")))
        self.assertFalse(os.path.exists(os.path.join(MACAN_CC, "src")))
        with open(MACAN_MK, encoding="utf-8") as f:
            mk = f.read()
        self.assertIn("VibeOSMacanCarrierConfigRes", mk)
        self.assertNotIn("VibeOSCarrierConfig", mk)

        with open(os.path.join(MACAN_CC, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn("runtime_resource_overlay {", bp)
        self.assertIn('name: "VibeOSMacanCarrierConfigRes"', bp)
        self.assertIn('aaptflags: ["--keep-raw-values"]', bp)

        with open(os.path.join(MACAN_CC, "AndroidManifest.xml"), encoding="utf-8") as f:
            manifest = f.read()
        self.assertIn('android:targetPackage="com.android.carrierconfig"', manifest)
        self.assertIn('android:isStatic="true"', manifest)

    def test_generated_xmls_use_only_aosp_filters_and_no_oplus_junk(self):
        for fn in ("vendor_defaults.xml", "vendor.xml", "vendor_no_sim.xml"):
            p = os.path.join(MACAN_CC, "res", "xml", fn)
            self.assertTrue(os.path.isfile(p), f"missing {p}")
            with open(p, "rb") as f:
                raw = f.read()
            text = raw.decode("utf-8")
            for bad in cc.FORBIDDEN_PKG_PREFIXES:
                self.assertNotIn(bad, text, f"{fn} contains forbidden package {bad}")
            root = ET.fromstring(raw)
            self.assertEqual(root.tag, "carrier_config_list")
            for el in root:
                self.assertEqual(el.tag, "carrier_config")
                for attr in el.attrib:
                    self.assertIn(
                        attr,
                        cc.AOSP_FILTER_ATTRS,
                        f"{fn} uses non-AOSP filter attribute {attr!r}",
                    )
                for child in el:
                    k = child.attrib.get("name", "")
                    self.assertFalse(
                        k.startswith(("oplus_", "carrier_oplus_", "config_oplus_", "mtk_", "smart5g_")),
                        f"{fn} leaks OEM key {k!r}",
                    )
                    self.assertNotIn(
                        k,
                        ("volte_status", "volte_visible", "vowifi_status", "vowifi_preferred_mode", "vo5g_visible"),
                        f"{fn} leaks untranslated OxygenOS voice key {k!r}",
                    )

    def test_sample_global_carriers_through_unchanged_aosp_carrierconfig(self):
        aosp_assets_dir = os.path.join(SRC, "packages/apps/CarrierConfig/assets")
        tp_path = os.path.join(
            SRC, "packages/providers/TelephonyProvider/assets/latest_carrier_id/carrier_list.textpb"
        )
        if not (os.path.isdir(aosp_assets_dir) and os.path.isfile(tp_path)):
            self.skipTest("AOSP tree assets not present at VBLOBS_SRC")

        assets = cc.AospCarrierAssets(aosp_assets_dir)
        with open(tp_path, encoding="utf-8") as f:
            rules = cc.index_aosp_carrier_rules(cc.load_aosp_carrier_rules(f.read()))
        with open(os.path.join(MACAN_CC, "res/xml/vendor_defaults.xml"), "rb") as f:
            vdef = f.read()
        with open(os.path.join(MACAN_CC, "res/xml/vendor.xml"), "rb") as f:
            vxml = f.read()

        # Sample of major global carriers (US, Europe, APAC) verified against stock CPH2771.
        # (name, mccmnc, expected_volte, expected_vowifi, expected_vonr)
        samples = [
            ("T-Mobile US", "310260", True, True, False),
            ("AT&T US", "310410", True, False, False),
            ("Verizon US", "311480", True, False, False),
            ("Cosmote GR", "20201", True, True, False),
            ("Vodafone GR", "20205", True, False, False),
            ("Telekom DE", "26201", True, True, False),
            ("Vodafone DE", "26202", True, False, False),
            ("Orange FR", "20801", True, False, False),
            ("TIM IT", "22201", True, True, False),
            ("EE UK", "23430", True, False, True),
            ("Telia SE", "24001", True, True, False),
            ("Rogers CA", "302720", True, False, True),
            ("Telstra AU", "50501", True, True, True),
            ("SoftBank JP", "44020", True, False, True),
            ("Jio IN", "405872", True, True, True),
            ("Airtel IN", "40410", True, True, True),
        ]
        for label, mm, want_volte, want_wfc, want_vonr in samples:
            sim = cc.Sim(mm, imsi=mm + "0" * (15 - len(mm)))
            cc.resolve_aosp_carrier_id(sim, rules)
            b = cc.read_aosp_xml_bytes(vdef, sim)
            b.update(assets.load_sim(sim))
            b.update(cc.read_aosp_xml_bytes(vxml, sim))
            e = cc.aosp_effective_voice(b)
            self.assertEqual(e["volte_avail"] and e["volte_on"], want_volte, f"{label} ({mm}) VoLTE")
            self.assertEqual(e["wfc_avail"] and e["wfc_on"], want_wfc, f"{label} ({mm}) VoWiFi")
            self.assertEqual(e["vonr_enabled"] and e["nr_sa"], want_vonr, f"{label} ({mm}) VoNR")


if __name__ == "__main__":
    unittest.main()

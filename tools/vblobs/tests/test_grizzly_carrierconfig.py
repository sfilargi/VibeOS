# SPDX-License-Identifier: Apache-2.0
"""Host tests for Google Pixel CarrierSettings (*.pb) -> AOSP CarrierConfig RRO."""

import os
import re
import struct
import tempfile
import unittest
import xml.etree.ElementTree as ET

from vblobs.config import SRC
from vblobs.vendors.google import carrierconfig as gcc

HERE = os.path.dirname(os.path.abspath(__file__))
VIBEOS = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
GRIZZLY_CC = os.path.join(VIBEOS, "devices", "grizzly", "carrierconfig")
GRIZZLY_CC_LIST = os.path.join(VIBEOS, "devices", "grizzly", "carrierconfig.txt")

AOSP_FILTER_ATTRS = frozenset({
    "mcc", "mnc", "gid1", "gid2", "spn", "imsi",
    "device", "vendorSku", "hardwareSku", "board", "cid", "name", "sku",
})


# ---- Minimal protobuf wire encoder helpers for synthetic tests ----

def _varint(v: int) -> bytes:
    if v < 0:
        v &= (1 << 64) - 1
    out = bytearray()
    while True:
        b = v & 0x7F
        v >>= 7
        if v:
            out.append(b | 0x80)
        else:
            out.append(b)
            return bytes(out)


def _tag(fn: int, wt: int) -> bytes:
    return _varint((fn << 3) | wt)


def _ld(fn: int, payload: bytes) -> bytes:
    return _tag(fn, 2) + _varint(len(payload)) + payload


def _vi(fn: int, val: int) -> bytes:
    return _tag(fn, 0) + _varint(val)


def _f64(fn: int, val: float) -> bytes:
    return _tag(fn, 1) + struct.pack("<d", val)


def _cfg_item(key: str, field_num: int, raw_val: bytes | int | float | list) -> bytes:
    body = _ld(1, key.encode("utf-8"))
    if field_num == 2:
        body += _ld(2, raw_val.encode("utf-8"))
    elif field_num in (3, 4):
        body += _vi(field_num, raw_val)
    elif field_num == 5:
        body += _vi(5, 1 if raw_val else 0)
    elif field_num == 6:
        arr = b"".join(_ld(1, s.encode("utf-8")) for s in raw_val)
        body += _ld(6, arr)
    elif field_num == 7:
        arr = b"".join(_vi(1, i) for i in raw_val)
        body += _ld(7, arr)
    elif field_num == 8:
        body += _ld(8, raw_val)
    elif field_num == 9:
        body += _f64(9, raw_val)
    return _ld(2, body)


def _carrier_settings(cname: str, configs_bytes: bytes) -> bytes:
    return _ld(1, cname.encode("utf-8")) + _vi(2, 1) + _ld(4, configs_bytes)


def _carrier_map(cname: str, cids: list[dict[str, str]]) -> bytes:
    fn_map = {"mcc_mnc": 1, "spn": 2, "imsi": 3, "gid1": 4, "iccid_prefix": 6}
    body = _ld(1, cname.encode("utf-8"))
    for cid in cids:
        cb = b"".join(_ld(fn_map[k], v.encode("utf-8")) for k, v in cid.items())
        body += _ld(2, cb)
    return _ld(1, body)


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
  carrier_name: "AlphaMVNO"
  carrier_attribute {
    mccmnc_tuple: "310260"
    gid1: "BAE0"
  }
}
"""


class GoogleCarrierSettingsProtoTest(unittest.TestCase):
    def test_decode_all_config_types_and_nested_bundle(self):
        sub = _cfg_item("imsvoice.amr_codec_attribute_payload_format_int", 3, 1)
        cfg_raw = b"".join([
            _cfg_item("carrier_eri_file_name_string", 2, "eri.xml"),
            _cfg_item("imsvoice.mo_call_request_timeout_millis_int", 3, -1),
            _cfg_item("data_warning_threshold_bytes_long", 4, -2),
            _cfg_item("carrier_volte_available_bool", 5, True),
            _cfg_item("iwlan_handover_policy_string_array", 6, ["a", "b"]),
            _cfg_item("5g_nr_ssrsrp_thresholds_int_array", 7, [-128, -118, -108]),
            _cfg_item("imsvoice.amrnb_payload_description_bundle", 8, sub),
            _cfg_item("opportunistic.entry_threshold_ss_rsrq_double", 9, -35.0),
        ])
        cname, cfg = gcc.decode_carrier_settings(_carrier_settings("alpha_us", cfg_raw))
        self.assertEqual(cname, "alpha_us")
        self.assertEqual(cfg["carrier_eri_file_name_string"], {"t": "string", "v": "eri.xml"})
        self.assertEqual(cfg["imsvoice.mo_call_request_timeout_millis_int"], {"t": "int", "v": -1})
        self.assertEqual(cfg["data_warning_threshold_bytes_long"], {"t": "long", "v": -2})
        self.assertEqual(cfg["carrier_volte_available_bool"], {"t": "boolean", "v": True})
        self.assertEqual(cfg["iwlan_handover_policy_string_array"], {"t": "string-array", "v": ["a", "b"]})
        self.assertEqual(cfg["5g_nr_ssrsrp_thresholds_int_array"], {"t": "int-array", "v": [-128, -118, -108]})
        self.assertEqual(
            cfg["imsvoice.amrnb_payload_description_bundle"],
            {"t": "bundle", "v": {"imsvoice.amr_codec_attribute_payload_format_int": {"t": "int", "v": 1}}},
        )
        self.assertEqual(cfg["opportunistic.entry_threshold_ss_rsrq_double"], {"t": "double", "v": -35.0})

    def test_decode_multi_carrier_settings_and_carrier_list(self):
        cs1 = _carrier_settings("one_us", _cfg_item("carrier_volte_available_bool", 5, True))
        cs2 = _carrier_settings("two_de", _cfg_item("vonr_enabled_bool", 5, True))
        multi = _vi(1, 42) + _ld(2, cs1) + _ld(2, cs2)
        parsed = gcc.decode_multi_carrier_settings(multi)
        self.assertEqual(set(parsed.keys()), {"one_us", "two_de"})
        self.assertTrue(parsed["one_us"]["carrier_volte_available_bool"]["v"])

        cl_raw = (
            _carrier_map("one_us", [{"mcc_mnc": "310260"}, {"mcc_mnc": "310260", "gid1": "BAE0"}])
            + _carrier_map("two_de", [{"mcc_mnc": "26201", "imsi": "26201x84"}])
            + _carrier_map("roam_fr", [{"mcc_mnc": "20801", "iccid_prefix": "894936"}])
            + _carrier_map("spn_nl", [{"mcc_mnc": "20404", "spn": "C Spire\r"}])
        )
        entries = gcc.decode_carrier_list(cl_raw)
        self.assertEqual(len(entries), 4)
        self.assertEqual(entries[2][1][0]["iccid_prefix"], "894936")
        self.assertEqual(entries[3][1][0]["spn"], "C Spire\r")

    def test_malformed_protobuf_raises(self):
        with self.assertRaises(gcc.ProtoError):
            gcc.decode_carrier_config(b"\x80")  # truncated varint

    def test_convert_filters_forbidden_pkgs_and_keeps_iwlan(self):
        default_pb = _carrier_settings(
            "default",
            b"".join([
                _cfg_item("carrier_cross_sim_ims_available_bool", 5, True),
                _cfg_item("config_ims_rcs_package_override_string", 2, "com.google.android.ims"),
                _cfg_item("gps.nfw_proxy_apps", 2, "com.google.android.carrierlocation"),
                _cfg_item("gps.lpp_profile", 2, "2"),
                _cfg_item("rilext.pcscf_reselection_support", 3, -1),
            ]),
        )
        alpha_pb = _carrier_settings(
            "alpha_us",
            b"".join([
                _cfg_item("carrier_volte_available_bool", 5, True),
                _cfg_item("vonr_enabled_bool", 5, True),
                _cfg_item("wfc_emergency_address_carrier_app_string", 2, "com.google.android.wfcactivation/.Act"),
                _cfg_item(
                    "carrier_app_wake_signal_config",
                    6,
                    [
                        "com.google.android.carriersetup/.Vzw:ACTION",
                        "com.google.android.iwlan/.IwlanBroadcastReceiver:PCO",
                    ],
                ),
            ]),
        )
        mvno_pb = _carrier_settings(
            "alpha_mvno_us",
            _cfg_item("carrier_volte_available_bool", 5, True) + _cfg_item("vonr_enabled_bool", 5, False),
        )
        roam_pb = _carrier_settings("roam_us", _cfg_item("carrier_volte_available_bool", 5, False))
        cl_pb = (
            _carrier_map("default", [{"mcc_mnc": "000000"}])
            + _carrier_map("alpha_us", [{"mcc_mnc": "310260"}])
            + _carrier_map("alpha_mvno_us", [{"mcc_mnc": "310260", "gid1": "BAE0"}])
            # ICCID-only roaming SIM sharing bare 310260 must NOT overwrite alpha_us.
            + _carrier_map("roam_us", [{"mcc_mnc": "310260", "iccid_prefix": "894999"}])
        )
        pb_files = {
            f"product:{gcc.CARRIER_SETTINGS_DIR}/carrier_list.pb": cl_pb,
            f"product:{gcc.CARRIER_SETTINGS_DIR}/default.pb": default_pb,
            f"product:{gcc.CARRIER_SETTINGS_DIR}/alpha_us.pb": alpha_pb,
            f"product:{gcc.CARRIER_SETTINGS_DIR}/others.pb": _vi(1, 1) + _ld(2, mvno_pb) + _ld(2, roam_pb),
        }
        allowed = {
            "carrier_cross_sim_ims_available_bool",
            "config_ims_rcs_package_override_string",
            "gps.nfw_proxy_apps",
            "gps.lpp_profile",
            "carrier_volte_available_bool",
            "vonr_enabled_bool",
            "wfc_emergency_address_carrier_app_string",
            "carrier_app_wake_signal_config",
        }
        with tempfile.TemporaryDirectory() as tmp:
            assets_dir = os.path.join(tmp, "assets")
            os.makedirs(assets_dir)
            with open(os.path.join(assets_dir, "carrier_config_no_sim.xml"), "w", encoding="utf-8") as f:
                f.write('<?xml version="1.0" encoding="utf-8"?><carrier_config_list><carrier_config/></carrier_config_list>')
            assets = gcc.AospCarrierAssets(assets_dir)
            rules = gcc.load_aosp_carrier_rules(FAKE_TEXTPB)

            vdef, vblocks, vnosim = gcc.convert_to_aosp_rro(pb_files, assets, rules, allowed)

            # Forbidden Google packages and rilext.* are stripped from defaults
            self.assertIn("carrier_cross_sim_ims_available_bool", vdef)
            self.assertNotIn("config_ims_rcs_package_override_string", vdef)
            self.assertNotIn("gps.nfw_proxy_apps", vdef)
            self.assertNotIn("rilext.pcscf_reselection_support", vdef)
            self.assertEqual(vnosim, {"gps.lpp_profile": {"t": "string", "v": "2"}})

            out_dir = os.path.join(tmp, "out")
            gcc.write_rro(out_dir, "grizzly", "TESTBUILD", vdef, vblocks, vnosim)
            with open(os.path.join(out_dir, "res", "xml", "vendor.xml"), "rb") as f:
                vendor_xml = f.read()
            text = vendor_xml.decode("utf-8")
            self.assertIn("com.google.android.iwlan/.IwlanBroadcastReceiver:PCO", text)
            self.assertNotIn("com.google.android.carriersetup", text)
            self.assertNotIn("com.google.android.wfcactivation", text)

            # Bare 310260 keeps alpha_us VoLTE=True, VoNR=True (roam_us did NOT overwrite)
            rules_idx = gcc.index_aosp_carrier_rules(rules)
            home = gcc.Sim("310260", imsi="310260000000000")
            gcc.resolve_aosp_carrier_id(home, rules_idx)
            home_cfg = {**vdef, **gcc.read_aosp_xml_bytes(vendor_xml, home)}
            self.assertTrue(home_cfg["carrier_volte_available_bool"]["v"])
            self.assertTrue(home_cfg["vonr_enabled_bool"]["v"])

            # MVNO with gid1=BAE0 matches cid=2001 and gets VoNR=False
            mvno = gcc.Sim("310260", imsi="310260000000000", gid1="BAE0")
            gcc.resolve_aosp_carrier_id(mvno, rules_idx)
            mvno_cfg = {**vdef, **gcc.read_aosp_xml_bytes(vendor_xml, mvno)}
            self.assertTrue(mvno_cfg["carrier_volte_available_bool"]["v"])
            self.assertFalse(mvno_cfg["vonr_enabled_bool"]["v"])

    def test_parse_list_and_check(self):
        files = {
            f"product:{gcc.CARRIER_SETTINGS_DIR}/carrier_list.pb": b"abc",
            f"product:{gcc.CARRIER_SETTINGS_DIR}/default.pb": b"def",
        }
        rendered = gcc.render_list("CP4A.TEST", files)
        listed = gcc.parse_list(rendered)
        self.assertEqual(gcc.check(files, listed), [])

        tampered = dict(files)
        tampered[f"product:{gcc.CARRIER_SETTINGS_DIR}/default.pb"] = b"xyz"
        errs = gcc.check(tampered, listed)
        self.assertEqual(len(errs), 1)
        self.assertIn("sha256", errs[0])


class GrizzlyCarrierConfigRroTest(unittest.TestCase):
    """Validates the generated AOSP RRO committed in devices/grizzly/carrierconfig/."""

    def test_list_and_rro_files_present_and_well_formed(self):
        self.assertTrue(os.path.isfile(GRIZZLY_CC_LIST))
        with open(GRIZZLY_CC_LIST, encoding="utf-8") as f:
            listed = gcc.parse_list(f.read())
        self.assertGreater(len(listed), 600)
        self.assertIn(f"product:{gcc.CARRIER_SETTINGS_DIR}/carrier_list.pb", listed)
        self.assertIn(f"product:{gcc.CARRIER_SETTINGS_DIR}/default.pb", listed)

        with open(os.path.join(GRIZZLY_CC, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "VibeOSGrizzlyCarrierConfigRes"', bp)
        self.assertIn('aaptflags: ["--keep-raw-values"]', bp)

        with open(os.path.join(GRIZZLY_CC, "AndroidManifest.xml"), encoding="utf-8") as f:
            manifest = f.read()
        self.assertIn('android:targetPackage="com.android.carrierconfig"', manifest)
        self.assertIn('package="org.vibeos.overlay.grizzly.carrierconfig"', manifest)

        for fn in ("vendor_defaults.xml", "vendor.xml", "vendor_no_sim.xml"):
            path = os.path.join(GRIZZLY_CC, "res", "xml", fn)
            with open(path, "rb") as f:
                raw = f.read()
            text = raw.decode("utf-8")
            for forbidden in gcc.FORBIDDEN_PKG_SUBSTRINGS:
                self.assertNotIn(forbidden, text, f"forbidden package {forbidden} leaked into {fn}")
            root = ET.fromstring(raw)
            self.assertEqual(root.tag, "carrier_config_list")
            for blk in root:
                self.assertEqual(blk.tag, "carrier_config")
                for attr in blk.attrib:
                    self.assertIn(attr, AOSP_FILTER_ATTRS, f"unsupported attr {attr} in {fn}")
                if "imsi" in blk.attrib:
                    re.compile(blk.attrib["imsi"])
                if "spn" in blk.attrib:
                    re.compile(blk.attrib["spn"])

    def test_major_carriers_through_unchanged_aosp_carrierconfig(self):
        assets_dir = os.path.join(SRC, "packages/apps/CarrierConfig/assets")
        tp_path = os.path.join(
            SRC, "packages/providers/TelephonyProvider/assets/latest_carrier_id/carrier_list.textpb"
        )
        if not (os.path.isdir(assets_dir) and os.path.isfile(tp_path)):
            self.skipTest("AOSP telephony assets not present")
        assets = gcc.AospCarrierAssets(assets_dir)
        with open(tp_path, encoding="utf-8") as f:
            rules = gcc.index_aosp_carrier_rules(gcc.load_aosp_carrier_rules(f.read()))
        with open(os.path.join(GRIZZLY_CC, "res", "xml", "vendor_defaults.xml"), "rb") as f:
            vdef = gcc.read_aosp_xml_bytes(f.read(), None)
        with open(os.path.join(GRIZZLY_CC, "res", "xml", "vendor.xml"), "rb") as f:
            vraw = f.read()

        for mm, expect_vonr in (("310260", True), ("311480", True), ("310410", None), ("26201", True)):
            sim = gcc.Sim(mm, imsi=mm + "0" * (15 - len(mm)))
            gcc.resolve_aosp_carrier_id(sim, rules)
            cfg = dict(vdef)
            cfg.update(assets.load_sim(sim))
            cfg.update(gcc.read_aosp_xml_bytes(vraw, sim))
            self.assertTrue(cfg.get("carrier_volte_available_bool", {}).get("v"), f"VoLTE missing for {mm}")
            self.assertTrue(cfg.get("carrier_wfc_ims_available_bool", {}).get("v"), f"VoWiFi missing for {mm}")
            if expect_vonr is True:
                self.assertTrue(cfg.get("vonr_enabled_bool", {}).get("v"), f"VoNR missing for {mm}")


class GrizzlyTelephonyWiringTest(unittest.TestCase):
    """Validates grizzly telephony, IMS, eSIM, permissions, and SELinux wiring."""

    def test_telephony_esim_overlays_and_permissions(self):
        gdir = os.path.join(VIBEOS, "devices", "grizzly")
        with open(os.path.join(gdir, "device.mk"), encoding="utf-8") as f:
            dev_mk = f.read()
        self.assertIn("devices/grizzly/telephony/telephony.mk", dev_mk)
        self.assertIn("devices/grizzly/esim/esim.mk", dev_mk)

        with open(os.path.join(gdir, "telephony", "telephony.mk"), encoding="utf-8") as f:
            tel_mk = f.read()
        for pkg in (
            "ImsStack",
            "ImsMediaService",
            "libimsmedia",
            "GbaService",
            "Iwlan",
            "QualifiedNetworksService",
            "VibeOSGrizzlyCarrierConfigRes",
            "VibeOSGrizzlyTelephonyTeleServiceRes",
            "VibeOSGrizzlyImsStackRes",
            "VibeOSGrizzlyTelephonyFrameworkRes",
            "vibeos-grizzly-biometrics-face.xml",
        ):
            self.assertIn(pkg, tel_mk)

        ts_cfg = os.path.join(gdir, "telephony", "overlay", "TeleServiceRes", "res", "values", "config.xml")
        with open(ts_cfg, encoding="utf-8") as f:
            ts_xml = f.read()
        self.assertIn('name="config_ims_mmtel_package" translatable="false">com.android.imsstack<', ts_xml)
        self.assertIn('name="config_ims_rcs_package" translatable="false">com.android.imsstack<', ts_xml)
        self.assertIn('name="config_gba_package" translatable="false">com.android.gbaservice<', ts_xml)
        self.assertNotIn("com.shannon", ts_xml.split("<resources>", 1)[1])
        self.assertNotIn("platform_carrier_config_package", ts_xml.split("<resources>", 1)[1])

        fw_cfg = os.path.join(gdir, "telephony", "overlay", "FrameworkRes", "res", "values", "config.xml")
        with open(fw_cfg, encoding="utf-8") as f:
            fw_xml = f.read()
        self.assertIn(
            'name="config_qualified_networks_service_package" translatable="false">com.android.telephony.qns<',
            fw_xml,
        )

        with open(os.path.join(gdir, "esim", "esim.mk"), encoding="utf-8") as f:
            esim_mk = f.read()
        for tok in (
            "OpenEUICC",
            "privapp_whitelist_im.angry.openeuicc.xml",
            "vibeos-grizzly-euicc-feature.xml",
            "vibeos-grizzly-euicc-mep-feature.xml",
            "masterclear.allow_retain_esim_profiles_after_fdr=true",
        ):
            self.assertIn(tok, esim_mk)

        with open(os.path.join(gdir, "sepolicy", "system_ext", "private", "seapp_contexts"), encoding="utf-8") as f:
            seapp = f.read()
        self.assertIn("name=com.android.imsstack domain=imsstack_app", seapp)
        self.assertTrue(os.path.isfile(os.path.join(gdir, "sepolicy", "system_ext", "public", "imsstack_app.te")))
        self.assertTrue(os.path.isfile(os.path.join(gdir, "sepolicy", "system_ext", "private", "face_camera.te")))


if __name__ == "__main__":
    unittest.main()

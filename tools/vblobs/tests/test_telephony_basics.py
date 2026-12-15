# SPDX-License-Identifier: Apache-2.0
"""Host tests for macan telephony-basics (W1.9, W1.10, W2.14)."""

import os
import re
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
VIBEOS = os.path.normpath(os.path.join(HERE, "..", "..", ".."))
MACAN = os.path.join(VIBEOS, "devices", "macan")
TRACK = os.path.join(MACAN, "telephony-basics")

EXPECTED_HIDDEN_API_PACKAGES = {
    "com.qualcomm.qti.cne",
    "com.qualcomm.qti.qms.service.trustzoneaccess",
    "com.qualcomm.timeservice",
    "vendor.qti.data.txpwradmin",
    "vendor.qti.hardware.cacert.server",
    "vendor.qti.iwlan",
}

EXPECTED_MAINLINE_NETSTACK_PACKAGES = {
    "com.qualcomm.qti.cne",
    "vendor.qti.data.txpwradmin",
}

SHA256_RE = re.compile(r"^[0-9a-f]{64}$")


def _parse_vendor_platform_apps(xml_path: str) -> dict[str, tuple[str, set[str]]]:
    root = ET.parse(xml_path).getroot()
    out: dict[str, tuple[str, set[str]]] = {}
    for el in root.findall("vendor-platform-app"):
        pkg = el.get("package")
        cert = el.get("certificate")
        perms = {p.get("name") for p in el.findall("permission")}
        out[pkg] = (cert, perms)
    return out


class TelephonyBasicsConfigTest(unittest.TestCase):
    def test_hidden_api_whitelist_covers_all_stock_vendor_platform_apps(self):
        root = ET.parse(os.path.join(TRACK, "vibeos-vendor-data-sysconfig.xml")).getroot()
        pkgs = [el.get("package") for el in root.findall("hidden-api-whitelisted-app")]
        self.assertEqual(len(pkgs), len(set(pkgs)), "duplicate hidden-api-whitelisted-app entries")
        self.assertEqual(set(pkgs), EXPECTED_HIDDEN_API_PACKAGES)

    def test_vendor_platform_app_entries_merge_cleanly_with_generated_file(self):
        base = _parse_vendor_platform_apps(os.path.join(MACAN, "vendor-platform-apps.xml"))
        extra = _parse_vendor_platform_apps(os.path.join(TRACK, "vibeos-vendor-data-sysconfig.xml"))

        self.assertEqual(set(extra.keys()), EXPECTED_MAINLINE_NETSTACK_PACKAGES)
        for pkg, (cert, perms) in extra.items():
            self.assertRegex(cert, SHA256_RE)
            self.assertIn(pkg, base)
            base_cert, base_perms = base[pkg]
            # SystemConfig.readVendorPlatformApp rejects a second entry with a different cert.
            self.assertEqual(cert, base_cert)
            self.assertEqual(perms, {"android.permission.MAINLINE_NETWORK_STACK"})
            self.assertTrue(perms.isdisjoint(base_perms))

    def test_android_bp_installs_sysconfig_in_system_ext(self):
        with open(os.path.join(TRACK, "Android.bp")) as f:
            bp = f.read()
        self.assertIn('name: "vibeos-vendor-data-sysconfig.xml"', bp)
        self.assertIn("system_ext_specific: true", bp)
        self.assertIn('sub_dir: "sysconfig"', bp)

    def test_makefile_sets_stock_properties_and_installs_sysconfig(self):
        with open(os.path.join(TRACK, "telephony-basics.mk")) as f:
            mk = f.read()
        self.assertIn("vibeos-vendor-data-sysconfig.xml", mk)
        self.assertIn("ro.com.android.dataroaming=false", mk)
        self.assertIn("ro.telephony.sim_slots.count=2", mk)
        self.assertIn("telephony.active_modems.max_count=2", mk)
        # Never set ro.vendor.qti.va_aosp.support globally; it alters >80 vendor HAL libs.
        self.assertNotIn("ro.vendor.qti.va_aosp.support", mk)

    def test_device_mk_inherits_telephony_basics(self):
        with open(os.path.join(MACAN, "device.mk")) as f:
            device_mk = f.read()
        self.assertIn(
            "$(call inherit-product, vendor/vibeos/devices/macan/telephony-basics/telephony-basics.mk)",
            device_mk,
        )

    def test_framework_patch_allows_system_defined_signature_permissions(self):
        patch_path = os.path.join(
            VIBEOS,
            "patches",
            "frameworks",
            "base",
            "0011-permission-allow-vendor-platform-app-to-keep-system-.patch",
        )
        self.assertTrue(os.path.isfile(patch_path), f"missing {patch_path}")
        with open(patch_path) as f:
            patch = f.read()
        self.assertIn("isVendorPlatformAppPermission", patch)
        self.assertIn("sourcePackageState.isSystem", patch)

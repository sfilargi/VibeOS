# SPDX-License-Identifier: Apache-2.0
"""Host tests for macan eSIM / OpenEUICC configuration and manifest entries."""

import os
import re
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
VIBEOS = os.path.normpath(os.path.join(HERE, "..", "..", ".."))
TREE = os.path.normpath(os.path.join(VIBEOS, "..", ".."))
MACAN = os.path.join(VIBEOS, "devices", "macan")
TRACK = os.path.join(MACAN, "esim")
OPENEUICC_DIR = os.path.join(TREE, "packages", "apps", "OpenEUICC")

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
SHA1_RE = re.compile(r"^[0-9a-f]{40}$")

REQUIRED_PRIV_PERMS = {
    "android.permission.READ_PRIVILEGED_PHONE_STATE",
    "android.permission.WRITE_EMBEDDED_SUBSCRIPTIONS",
    "android.permission.MODIFY_PHONE_STATE",
    "android.permission.SECURE_ELEMENT_PRIVILEGED_OPERATION",
}

EXPECTED_DEFAULT_RUNTIME_PERMS = {
    "android.permission.READ_PHONE_STATE",
    "android.permission.POST_NOTIFICATIONS",
    "android.permission.CAMERA",
}


class EsimOpenEuiccConfigTest(unittest.TestCase):
    def test_vibeos_manifest_pins_openeuicc_and_zxing_sources(self):
        root = ET.parse(os.path.join(VIBEOS, "vibeos.xml")).getroot()
        remotes = {el.get("name"): el.get("fetch") for el in root.findall("remote")}
        projects = {el.get("path"): el for el in root.findall("project")}

        self.assertIn("packages/apps/OpenEUICC", projects)
        openeuicc = projects["packages/apps/OpenEUICC"]
        self.assertEqual(openeuicc.get("name"), "PeterCxy/OpenEUICC")
        self.assertEqual(remotes.get(openeuicc.get("remote")), "https://gitea.angry.im")
        self.assertRegex(openeuicc.get("revision", ""), SHA1_RE)
        self.assertEqual(openeuicc.get("sync-s"), "true")

        self.assertIn("external/zxing-android-embedded", projects)
        zxing = projects["external/zxing-android-embedded"]
        self.assertEqual(zxing.get("name"), "journeyapps/zxing-android-embedded")
        self.assertEqual(remotes.get(zxing.get("remote")), "https://github.com")
        self.assertRegex(zxing.get("revision", ""), SHA1_RE)

    def test_zxing_in_tree_patch_builds_from_source(self):
        patch_path = os.path.join(
            VIBEOS,
            "patches",
            "external",
            "zxing-android-embedded",
            "0001-Add-Android.bp-for-AOSP-in-tree-build.patch",
        )
        self.assertTrue(os.path.isfile(patch_path), f"missing {patch_path}")
        with open(patch_path) as f:
            patch = f.read()
        self.assertIn('name: "OpenEUICC_com.journeyapps_zxing-android-embedded"', patch)
        self.assertIn('"zxing-core"', patch)
        self.assertIn("android_library {", patch)
        self.assertNotIn("android_library_import", patch)
        self.assertNotIn(".aar", patch)
        self.assertNotIn(".jar", patch)

    def test_euicc_feature_xml_matches_stock(self):
        root = ET.parse(os.path.join(TRACK, "android.hardware.telephony.euicc.xml")).getroot()
        features = [el.get("name") for el in root.findall("feature")]
        self.assertEqual(features, ["android.hardware.telephony.euicc"])

    def test_default_permissions_xml_grants_runtime_permissions(self):
        root = ET.parse(os.path.join(TRACK, "default-permissions-im.angry.openeuicc.xml")).getroot()
        exceptions = root.findall("exception")
        self.assertEqual([e.get("package") for e in exceptions], ["im.angry.openeuicc"])
        perms = {
            p.get("name"): p.get("fixed")
            for p in exceptions[0].findall("permission")
        }
        self.assertEqual(set(perms.keys()), EXPECTED_DEFAULT_RUNTIME_PERMS)
        for name, fixed in perms.items():
            self.assertEqual(fixed, "false", f"{name} should be fixed=false")

    def test_sysconfig_xml_exempts_stopped_state_and_power_save(self):
        root = ET.parse(os.path.join(TRACK, "sysconfig-im.angry.openeuicc.xml")).getroot()
        initial = [
            (e.get("package"), e.get("stopped"))
            for e in root.findall("initial-package-state")
        ]
        self.assertEqual(initial, [("im.angry.openeuicc", "false")])
        power_save = [e.get("package") for e in root.findall("allow-in-power-save")]
        self.assertEqual(power_save, ["im.angry.openeuicc"])

    def test_android_bp_installs_configs_in_system_ext(self):
        with open(os.path.join(TRACK, "Android.bp")) as f:
            bp = f.read()
        self.assertIn('name: "vibeos-macan-euicc-feature.xml"', bp)
        self.assertIn('filename: "android.hardware.telephony.euicc.xml"', bp)
        self.assertIn('relative_install_path: "permissions"', bp)
        self.assertIn('name: "default-permissions-im.angry.openeuicc.xml"', bp)
        self.assertIn('relative_install_path: "default-permissions"', bp)
        self.assertIn('name: "sysconfig-im.angry.openeuicc.xml"', bp)
        self.assertIn('relative_install_path: "sysconfig"', bp)
        self.assertEqual(bp.count("system_ext_specific: true"), 3)
        self.assertNotIn("soc_specific: true", bp)

    def test_esim_mk_and_device_mk_wiring(self):
        with open(os.path.join(TRACK, "esim.mk")) as f:
            mk = f.read()
        for pkg in (
            "OpenEUICC",
            "privapp_whitelist_im.angry.openeuicc.xml",
            "vibeos-macan-euicc-feature.xml",
            "default-permissions-im.angry.openeuicc.xml",
            "sysconfig-im.angry.openeuicc.xml",
        ):
            self.assertIn(pkg, mk)
        with open(os.path.join(MACAN, "device.mk")) as f:
            device_mk = f.read()
        self.assertIn(
            "$(call inherit-product, vendor/vibeos/devices/macan/esim/esim.mk)",
            device_mk,
        )

    def test_no_prebuilt_binaries_in_track(self):
        for root_dir, _, files in os.walk(TRACK):
            for fname in files:
                self.assertFalse(
                    fname.endswith((".apk", ".aar", ".jar", ".so")),
                    f"unexpected prebuilt binary in git track: {fname}",
                )

    def test_openeuicc_source_tree_manifest_privapp_and_signing(self):
        if not os.path.isdir(OPENEUICC_DIR):
            self.skipTest("packages/apps/OpenEUICC not fetched in this checkout")

        # 1. Android.bp: privileged system_ext app signed with platform cert
        #    (remapped to VibeOS's release platform key by sign.sh).
        with open(os.path.join(OPENEUICC_DIR, "Android.bp")) as f:
            bp = f.read()
        self.assertIn('name: "OpenEUICC"', bp)
        self.assertIn("privileged: true", bp)
        self.assertIn("platform_apis: true", bp)
        self.assertIn("system_ext_specific: true", bp)
        self.assertIn('certificate: "platform"', bp)
        self.assertIn('required: ["privapp_whitelist_im.angry.openeuicc.xml"]', bp)

        # 2. Privapp allowlist covers all privileged permissions declared by OpenEUICC.
        wl_root = ET.parse(
            os.path.join(OPENEUICC_DIR, "privapp_whitelist_im.angry.openeuicc.xml")
        ).getroot()
        wl_pkgs = wl_root.findall("privapp-permissions")
        self.assertEqual([e.get("package") for e in wl_pkgs], ["im.angry.openeuicc"])
        wl_perms = {p.get("name") for p in wl_pkgs[0].findall("permission")}
        self.assertTrue(
            REQUIRED_PRIV_PERMS.issubset(wl_perms),
            f"missing privapp perms: {REQUIRED_PRIV_PERMS - wl_perms}",
        )

        # 3. Manifest declares EuiccService and LUI activities with BIND_EUICC_SERVICE
        #    and non-zero priority so EuiccConnector.isValidEuiccComponent accepts them.
        man = ET.parse(
            os.path.join(OPENEUICC_DIR, "app", "src", "main", "AndroidManifest.xml")
        ).getroot()
        self.assertEqual(man.get("package"), "im.angry.openeuicc")
        declared_perms = {
            e.get(f"{ANDROID_NS}name") for e in man.findall("uses-permission")
        }
        self.assertTrue(REQUIRED_PRIV_PERMS.issubset(declared_perms))

        app = man.find("application")
        self.assertIsNotNone(app)
        services = {s.get(f"{ANDROID_NS}name"): s for s in app.findall("service")}
        self.assertIn(".service.OpenEuiccService", services)
        svc = services[".service.OpenEuiccService"]
        self.assertEqual(
            svc.get(f"{ANDROID_NS}permission"), "android.permission.BIND_EUICC_SERVICE"
        )
        svc_filter = svc.find("intent-filter")
        self.assertIsNotNone(svc_filter)
        self.assertGreater(int(svc_filter.get(f"{ANDROID_NS}priority", "0")), 0)
        svc_actions = {
            a.get(f"{ANDROID_NS}name") for a in svc_filter.findall("action")
        }
        self.assertIn("android.service.euicc.EuiccService", svc_actions)

        activities = {a.get(f"{ANDROID_NS}name"): a for a in app.findall("activity")}
        self.assertIn(".ui.LuiActivity", activities)
        lui = activities[".ui.LuiActivity"]
        self.assertEqual(
            lui.get(f"{ANDROID_NS}permission"), "android.permission.BIND_EUICC_SERVICE"
        )
        lui_filter = lui.find("intent-filter")
        self.assertIsNotNone(lui_filter)
        self.assertGreater(int(lui_filter.get(f"{ANDROID_NS}priority", "0")), 0)
        lui_actions = {
            a.get(f"{ANDROID_NS}name") for a in lui_filter.findall("action")
        }
        self.assertIn(
            "android.service.euicc.action.PROVISION_EMBEDDED_SUBSCRIPTION",
            lui_actions,
        )
        self.assertIn(
            "android.service.euicc.action.MANAGE_EMBEDDED_SUBSCRIPTIONS",
            lui_actions,
        )

        # 4. Hardening patches (A-4, A-5, A-9):
        #    - allowBackup="false" on privileged platform-signed app
        #    - DownloadWizardActivity and DirectProfileDownloadActivity not exported
        #    - DownloadWizardActivity guards LPAString.parse() with runCatching
        #    - OpenEuiccService.shouldIgnoreSlot() checks internal eUICC dynamically without !!
        #    - PrivilegedMainActivity hides 3-arg SlotMappingFragment on Oplus muxed SEP
        self.assertEqual(app.get(f"{ANDROID_NS}allowBackup"), "false")

        common_man = ET.parse(
            os.path.join(OPENEUICC_DIR, "app-common", "src", "main", "AndroidManifest.xml")
        ).getroot()
        common_app = common_man.find("application")
        self.assertIsNotNone(common_app)
        common_acts = {
            a.get(f"{ANDROID_NS}name"): a for a in common_app.findall("activity")
        }
        self.assertEqual(
            common_acts["im.angry.openeuicc.ui.wizard.DownloadWizardActivity"].get(
                f"{ANDROID_NS}exported"
            ),
            "false",
        )
        common_aliases = {
            a.get(f"{ANDROID_NS}name"): a for a in common_app.findall("activity-alias")
        }
        self.assertEqual(
            common_aliases["im.angry.openeuicc.ui.DirectProfileDownloadActivity"].get(
                f"{ANDROID_NS}exported"
            ),
            "false",
        )

        with open(
            os.path.join(
                OPENEUICC_DIR,
                "app-common/src/main/java/im/angry/openeuicc/ui/wizard/DownloadWizardActivity.kt",
            )
        ) as f:
            wizard_src = f.read()
        self.assertIn("runCatching { LPAString.parse(", wizard_src)

        with open(
            os.path.join(
                OPENEUICC_DIR,
                "app/src/main/java/im/angry/openeuicc/service/OpenEuiccService.kt",
            )
        ) as f:
            svc_src = f.read()
        self.assertNotIn("hasInternalEuicc by lazy", svc_src)
        self.assertNotIn("!!.isRemovable", svc_src)
        self.assertIn("?.isRemovable ?: true", svc_src)

        with open(
            os.path.join(
                OPENEUICC_DIR,
                "app/src/main/java/im/angry/openeuicc/ui/PrivilegedMainActivity.kt",
            )
        ) as f:
            main_src = f.read()
        self.assertNotIn("ro.vendor.oplus.esim.support", main_src)
        self.assertIn("config_forceSingleEuiccSlot", main_src)
        self.assertIn("FEATURE_TELEPHONY_EUICC_MEP", main_src)

        macan_cfg = os.path.join(
            VIBEOS, "devices/macan/esim/overlay/res/values/config.xml"
        )
        with open(macan_cfg) as f:
            self.assertIn(
                '<bool name="config_forceSingleEuiccSlot">true</bool>', f.read()
            )

        patch_path = os.path.join(
            VIBEOS,
            "patches",
            "packages",
            "apps",
            "OpenEUICC",
            "0001-OpenEUICC-fix-slot-switch-NPE-export-surface-and-sin.patch",
        )
        self.assertTrue(os.path.isfile(patch_path), f"missing {patch_path}")

        # 5. sign.sh signs platform-key apps via -d "$KEYS" and check_apk_certs.py
        #    forbids leaving any APK on build/make/target/product/security/platform.
        with open(os.path.join(VIBEOS, "tools", "release", "sign.sh")) as f:
            sign_sh = f.read()
        self.assertIn('args=(-o -d "$KEYS")', sign_sh)
        self.assertIn("check_apk_certs.py", sign_sh)

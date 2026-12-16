# SPDX-License-Identifier: Apache-2.0
"""Host tests for stavfido2 (packages/apps/StavFido2) VibeOS integration and Kotlin unit tests."""

from __future__ import annotations

import json
import os
import re
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
VIBEOS = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
TREE = os.path.abspath(os.path.join(VIBEOS, "..", ".."))
STAVFIDO2_DIR = os.path.join(TREE, "packages", "apps", "StavFido2")
INTEGRATION_DIR = os.path.join(VIBEOS, "stavfido2")
PATCH_DIR = os.path.join(VIBEOS, "patches", "packages", "apps", "StavFido2")
FW_PATCH_DIR = os.path.join(VIBEOS, "patches", "frameworks", "base")
RUN_KOTLIN_TESTS = os.path.join(INTEGRATION_DIR, "tests", "run.sh")
RUN_UPGRADE_TESTS = os.path.join(INTEGRATION_DIR, "tests", "run_upgrade_tests.sh")
UPGRADE_PROD_SRC = os.path.join(
    TREE,
    "frameworks",
    "base",
    "packages",
    "SettingsProvider",
    "src",
    "com",
    "android",
    "providers",
    "settings",
    "CredentialServiceDefaultUpgrade.java",
)
KOTLINC = os.path.join(TREE, "external", "kotlinc", "bin", "kotlinc")
JDK = os.path.join(TREE, "prebuilts", "jdk", "jdk21", "linux-x86", "bin", "java")
JAVAC = os.path.join(TREE, "prebuilts", "jdk", "jdk21", "linux-x86", "bin", "javac")

EXPECTED_REV = "82973b012b15cb0995a868eecbc23390c82cbcc2"
EXPECTED_COMPONENT = "org.stavkey.fido2/org.stavkey.fido2.provider.StavCredentialService"


def _read(path: str) -> str:
    with open(path, encoding="utf-8") as f:
        return f.read()


class StavFido2IntegrationTest(unittest.TestCase):
    def test_vibeos_manifest_pins_stavfido2(self) -> None:
        root = ET.parse(os.path.join(VIBEOS, "vibeos.xml")).getroot()
        remotes = {el.get("name"): el.get("fetch") for el in root.findall("remote")}
        self.assertEqual(remotes.get("github"), "https://github.com/sfilargi")

        projects = {el.get("path"): el for el in root.findall("project")}
        self.assertIn("packages/apps/StavFido2", projects)
        proj = projects["packages/apps/StavFido2"]
        self.assertEqual(proj.get("name"), "stavfido2")
        self.assertEqual(proj.get("remote"), "github")
        self.assertEqual(proj.get("revision"), EXPECTED_REV)

    def test_gpl_sources_lists_stavfido2(self) -> None:
        text = _read(os.path.join(VIBEOS, "tools", "release", "gpl-sources.txt"))
        entries = {}
        for raw in text.splitlines():
            line = raw.split("#", 1)[0].strip()
            if not line:
                continue
            parts = line.split(None, 1)
            entries[parts[0]] = parts[1] if len(parts) > 1 else ""
        self.assertIn("packages/apps/StavFido2", entries)
        self.assertIn("GPL-3.0-only", entries["packages/apps/StavFido2"])

    def test_patches_present_and_unprivileged_non_platform(self) -> None:
        p1 = os.path.join(
            PATCH_DIR,
            "0001-Add-Android.bp-and-Soong-manifest-attributes-for-AOS.patch",
        )
        p2 = os.path.join(
            PATCH_DIR,
            "0002-Allowlist-VibeOS-Browser-in-privileged_apps.json.patch",
        )
        self.assertTrue(os.path.isfile(p1), f"missing {p1}")
        self.assertTrue(os.path.isfile(p2), f"missing {p2}")

        patch1 = _read(p1)
        self.assertIn('name: "StavFido2"', patch1)
        self.assertIn("SPDX-license-identifier-GPL-3.0-only", patch1)
        self.assertIn("product_specific: true", patch1)
        self.assertIn('package="org.stavkey.fido2"', patch1)
        self.assertNotIn('certificate: "platform"', patch1)
        self.assertNotIn("privileged: true", patch1)
        self.assertNotIn("platform_apis: true", patch1)

        patch2 = _read(p2)
        self.assertIn('"package_name": "org.vibeos.browser"', patch2)

    def test_default_provider_overlay_and_sysconfig(self) -> None:
        manifest_root = ET.parse(
            os.path.join(INTEGRATION_DIR, "framework-res", "AndroidManifest.xml")
        ).getroot()
        overlay = manifest_root.find("overlay")
        self.assertIsNotNone(overlay)
        ns = "{http://schemas.android.com/apk/res/android}"
        self.assertEqual(overlay.get(ns + "targetPackage"), "android")
        self.assertEqual(overlay.get(ns + "isStatic"), "true")

        cfg_root = ET.parse(
            os.path.join(INTEGRATION_DIR, "framework-res", "res", "values", "config.xml")
        ).getroot()
        arrays = {
            el.get("name"): [item.text for item in el.findall("item")]
            for el in cfg_root.findall("string-array")
        }
        self.assertEqual(
            arrays.get("config_enabledCredentialProviderService"),
            [EXPECTED_COMPONENT],
        )
        self.assertEqual(
            arrays.get("config_primaryCredentialProviderService"),
            [EXPECTED_COMPONENT],
        )
        self.assertEqual(
            arrays.get("vendor_required_apps_managed_profile"),
            ["org.stavkey.fido2"],
        )

        sysconfig_root = ET.parse(
            os.path.join(INTEGRATION_DIR, "sysconfig-org.stavkey.fido2.xml")
        ).getroot()
        states = [
            (el.get("package"), el.get("stopped"))
            for el in sysconfig_root.findall("initial-package-state")
        ]
        self.assertIn(("org.stavkey.fido2", "false"), states)

    def test_product_wiring_in_common_mk(self) -> None:
        common_mk = _read(os.path.join(VIBEOS, "config", "common.mk"))
        self.assertIn("vendor/vibeos/stavfido2/stavfido2.mk", common_mk)
        stav_mk = _read(os.path.join(INTEGRATION_DIR, "stavfido2.mk"))
        for mod in (
            "StavFido2",
            "VibeOSStavFido2FrameworkRes",
            "sysconfig-org.stavkey.fido2.xml",
            "ro.vibeos.credman.default_upgrade=true",
        ):
            self.assertIn(mod, stav_mk)

    def test_settings_provider_upgrade_patch(self) -> None:
        patches = sorted(
            f
            for f in os.listdir(FW_PATCH_DIR)
            if f.endswith(".patch")
            and "CredentialServiceDefaultUpgrade" in _read(os.path.join(FW_PATCH_DIR, f))
        )
        self.assertGreaterEqual(
            len(patches), 2, f"expected base + fix credman upgrade patches in {FW_PATCH_DIR}, got {patches}"
        )
        combined = "\n".join(_read(os.path.join(FW_PATCH_DIR, p)) for p in patches)
        for needle in (
            "ro.vibeos.credman.default_upgrade",
            "vibeos_credman_default_upgrade_v1",
            "vibeos_credman_default_upgrade_v2",
            "CredentialServiceDefaultUpgrade",
            "insertSettingOverrideableByRestoreLocked",
            "config_enabledCredentialProviderService",
            "config_primaryCredentialProviderService",
            "Settings.Secure.AUTOFILL_SERVICE",
            "config_defaultCredentialManagerAutofillService",
        ):
            self.assertIn(needle, combined, f"missing {needle!r} across {patches}")
        # Must never bump AOSP SETTINGS_VERSION (avoids collision with upstream AOSP upgrades).
        self.assertNotIn("SETTINGS_VERSION =", combined)

    def test_checkout_manifest_and_browser_allowlist_sync(self) -> None:
        if not os.path.isdir(STAVFIDO2_DIR):
            self.skipTest("packages/apps/StavFido2 not fetched in this checkout")

        manifest = ET.parse(
            os.path.join(STAVFIDO2_DIR, "app", "src", "main", "AndroidManifest.xml")
        ).getroot()
        ns = "{http://schemas.android.com/apk/res/android}"
        self.assertEqual(manifest.get("package"), "org.stavkey.fido2")
        perms = {
            el.get(ns + "name") for el in manifest.findall("uses-permission")
        }
        self.assertEqual(
            perms,
            {"android.permission.NFC", "android.permission.INTERNET"},
        )

        allowlist_path = os.path.join(
            STAVFIDO2_DIR, "app", "src", "main", "res", "raw", "privileged_apps.json"
        )
        data = json.loads(_read(allowlist_path))
        by_pkg = {
            app["info"]["package_name"]: app["info"]["signatures"]
            for app in data["apps"]
            if app.get("type") == "android"
        }
        self.assertIn("org.mozilla.firefox", by_pkg)
        self.assertIn("app.vanadium.browser", by_pkg)
        self.assertIn("org.vibeos.browser", by_pkg)

        # Verify org.vibeos.browser's allowlisted fingerprint matches prebuilts/browser.txt.
        browser_txt = _read(os.path.join(VIBEOS, "prebuilts", "browser.txt"))
        rows = [
            line.split("#", 1)[0].strip().split()
            for line in browser_txt.splitlines()
            if line.split("#", 1)[0].strip()
        ]
        self.assertEqual(len(rows), 1)
        signer_hex = rows[0][4]
        self.assertRegex(signer_hex, r"^[0-9a-f]{64}$")
        expected_fp = ":".join(
            signer_hex[i : i + 2].upper() for i in range(0, 64, 2)
        )
        vibeos_sigs = by_pkg["org.vibeos.browser"]
        self.assertTrue(
            any(
                sig.get("build") == "release"
                and sig.get("cert_fingerprint_sha256") == expected_fp
                for sig in vibeos_sigs
            ),
            f"org.vibeos.browser fingerprint mismatch: expected {expected_fp}, got {vibeos_sigs}",
        )

    @unittest.skipUnless(
        os.path.isdir(STAVFIDO2_DIR)
        and os.path.exists(KOTLINC)
        and os.path.exists(JDK)
        and os.path.exists(RUN_KOTLIN_TESTS),
        "needs packages/apps/StavFido2, kotlinc, and JDK in tree",
    )
    def test_upstream_kotlin_unit_tests(self) -> None:
        r = subprocess.run(
            ["bash", RUN_KOTLIN_TESTS],
            capture_output=True,
            text=True,
            check=False,
        )
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertRegex(r.stdout, r"OK \(6[7-9] tests\)|OK \([7-9]\d tests\)")


    @unittest.skipUnless(
        os.path.exists(UPGRADE_PROD_SRC)
        and os.path.exists(JAVAC)
        and os.path.exists(JDK)
        and os.path.exists(RUN_UPGRADE_TESTS),
        "needs SettingsProvider CredentialServiceDefaultUpgrade.java and JDK in tree",
    )
    def test_credential_service_default_upgrade_unit_tests(self) -> None:
        r = subprocess.run(
            ["bash", RUN_UPGRADE_TESTS],
            capture_output=True,
            text=True,
            check=False,
        )
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertRegex(r.stdout, r"OK \(1[3-9] tests\)|OK \([2-9]\d tests\)")


if __name__ == "__main__":
    unittest.main()

# SPDX-License-Identifier: Apache-2.0
"""Host tests for VibePass (vendor/vibeos/apps/VibePass): integration, rename migration, Kotlin unit tests."""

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
APP_DIR = os.path.join(VIBEOS, "apps", "VibePass")
FW_PATCH_DIR = os.path.join(VIBEOS, "patches", "frameworks", "base")
RUN_KOTLIN_TESTS = os.path.join(APP_DIR, "tests", "run.sh")
RUN_UPGRADE_TESTS = os.path.join(APP_DIR, "tests", "upgrade", "run.sh")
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

PACKAGE = "org.vibeos.vibepass"
EXPECTED_COMPONENT = "org.vibeos.vibepass/org.vibeos.vibepass.provider.VibePassCredentialService"
LEGACY_COMPONENT = "org.stavkey.fido2/org.stavkey.fido2.provider.StavCredentialService"


def _read(path: str) -> str:
    with open(path, encoding="utf-8") as f:
        return f.read()


class VibePassIntegrationTest(unittest.TestCase):
    def test_folded_into_vibeos_no_external_project(self) -> None:
        root = ET.parse(os.path.join(VIBEOS, "vibeos.xml")).getroot()
        paths = {el.get("path") for el in root.findall("project")}
        self.assertNotIn("packages/apps/StavFido2", paths)
        self.assertFalse(os.path.exists(os.path.join(VIBEOS, "stavfido2")))
        self.assertFalse(
            os.path.exists(os.path.join(VIBEOS, "patches", "packages", "apps", "StavFido2"))
        )

    def test_gpl_sources_lists_vibepass(self) -> None:
        text = _read(os.path.join(VIBEOS, "tools", "release", "gpl-sources.txt"))
        entries = {}
        for raw in text.splitlines():
            line = raw.split("#", 1)[0].strip()
            if not line:
                continue
            parts = line.split(None, 1)
            entries[parts[0]] = parts[1] if len(parts) > 1 else ""
        self.assertIn("vendor/vibeos/apps/VibePass", entries)
        self.assertIn("GPL-3.0-only", entries["vendor/vibeos/apps/VibePass"])
        self.assertNotIn("packages/apps/StavFido2", entries)

    def test_app_build_is_gpl_unprivileged_non_platform(self) -> None:
        bp = _read(os.path.join(APP_DIR, "Android.bp"))
        self.assertIn('name: "VibePass"', bp)
        self.assertIn("SPDX-license-identifier-GPL-3.0-only", bp)
        app = bp[bp.index('android_app {'):bp.index('runtime_resource_overlay {')]
        app = "\n".join(l for l in app.splitlines() if not l.strip().startswith("//"))
        self.assertIn("product_specific: true", app)
        self.assertNotIn("certificate:", app)
        self.assertNotIn("privileged: true", app)
        self.assertNotIn("platform_apis: true", app)
        self.assertTrue(os.path.isfile(os.path.join(APP_DIR, "LICENSE")))

    def test_default_provider_overlay_and_sysconfig(self) -> None:
        manifest_root = ET.parse(
            os.path.join(APP_DIR, "overlay", "framework-res", "AndroidManifest.xml")
        ).getroot()
        overlay = manifest_root.find("overlay")
        self.assertIsNotNone(overlay)
        ns = "{http://schemas.android.com/apk/res/android}"
        self.assertEqual(overlay.get(ns + "targetPackage"), "android")
        self.assertEqual(overlay.get(ns + "isStatic"), "true")

        cfg_root = ET.parse(
            os.path.join(APP_DIR, "overlay", "framework-res", "res", "values", "config.xml")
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
            [PACKAGE],
        )

        sysconfig_root = ET.parse(
            os.path.join(APP_DIR, "sysconfig-org.vibeos.vibepass.xml")
        ).getroot()
        states = [
            (el.get("package"), el.get("stopped"))
            for el in sysconfig_root.findall("initial-package-state")
        ]
        self.assertIn((PACKAGE, "false"), states)

    def test_product_wiring_in_common_mk(self) -> None:
        common_mk = _read(os.path.join(VIBEOS, "config", "common.mk"))
        self.assertIn("vendor/vibeos/apps/VibePass/vibepass.mk", common_mk)
        mk = _read(os.path.join(APP_DIR, "vibepass.mk"))
        for mod in (
            "VibePass",
            "VibeOSVibePassFrameworkRes",
            "sysconfig-org.vibeos.vibepass.xml",
            "ro.vibeos.credman.default_upgrade=true",
        ):
            self.assertIn(mod, mk)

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
            "renameLegacyProvider",
            "maybeRenameLegacyCredentialProviderLocked",
            EXPECTED_COMPONENT,
            LEGACY_COMPONENT,
        ):
            self.assertIn(needle, combined, f"missing {needle!r} across {patches}")
        # Must never bump AOSP SETTINGS_VERSION (avoids collision with upstream AOSP upgrades).
        self.assertNotIn("SETTINGS_VERSION =", combined)

    def test_manifest_and_browser_allowlist_sync(self) -> None:
        manifest = ET.parse(os.path.join(APP_DIR, "AndroidManifest.xml")).getroot()
        ns = "{http://schemas.android.com/apk/res/android}"
        self.assertEqual(manifest.get("package"), PACKAGE)
        services = [el.get(ns + "name") for el in manifest.find("application").findall("service")]
        self.assertEqual(services, [".provider.VibePassCredentialService", ".autofill.VibePassAutofillService"])
        perms = {
            el.get(ns + "name") for el in manifest.findall("uses-permission")
        }
        # NFC keys, Digital Asset Links, vault unlock, QR scanning, and the signing certificate of the app being
        # filled (anti-spoofing). Nothing else: no storage, no accounts, no network beyond the DAL check.
        self.assertEqual(
            perms,
            {
                "android.permission.NFC",
                "android.permission.INTERNET",
                "android.permission.USE_BIOMETRIC",
                "android.permission.CAMERA",
                "android.permission.QUERY_ALL_PACKAGES",
            },
        )
        app = manifest.find("application")
        self.assertEqual(app.get(ns + "allowBackup"), "false")

        allowlist_path = os.path.join(APP_DIR, "res", "raw", "privileged_apps.json")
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
        os.path.exists(KOTLINC)
        and os.path.exists(JDK)
        and os.path.exists(RUN_KOTLIN_TESTS),
        "needs kotlinc and JDK in tree",
    )
    def test_kotlin_unit_tests(self) -> None:
        r = subprocess.run(
            ["bash", RUN_KOTLIN_TESTS],
            capture_output=True,
            text=True,
            check=False,
        )
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertRegex(r.stdout, r"OK \((9[6-9]|1\d\d) tests\)")
        # Three JUnit runs: the unit tests, the passkey tests (Conscrypt signs, JDK 25 ML-DSA / SunEC verify), then
        # sync (Conscrypt X-Wing, against the real vibepass-sync server binary).
        runs = [int(n) for n in re.findall(r"^OK \((\d+) tests\)", r.stdout, re.M)]
        self.assertEqual(len(runs), 3, r.stdout)
        self.assertGreaterEqual(runs[1], 15)
        self.assertGreaterEqual(runs[2], 8)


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
        self.assertRegex(r.stdout, r"OK \(2[4-9] tests\)|OK \([3-9]\d tests\)")


if __name__ == "__main__":
    unittest.main()

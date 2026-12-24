# SPDX-License-Identifier: Apache-2.0
"""Host tests for Passwords (Bitwarden Android) build pin, module, overlay, upgrade, and source bundle."""

from __future__ import annotations

import hashlib
import os
import pathlib
import re
import subprocess
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET
import zipfile

from bitwarden.__main__ import (
    APP_LABEL,
    LOCK,
    MODULE,
    PACKAGE,
    PENDING_SHA,
    PENDING_SIGNER,
    android_bp,
    notice_txt,
    parse,
    source_filename,
)

VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
TREE_ROOT = VIBEOS_ROOT.parents[1]
BITWARDEN_DIR = VIBEOS_ROOT / "bitwarden"
PATCHES_DIR = BITWARDEN_DIR / "patches"
SDK_PATCHES_DIR = BITWARDEN_DIR / "sdk-patches"
FW_PATCH_DIR = VIBEOS_ROOT / "patches" / "frameworks" / "base"
RUN_UPGRADE_TESTS = BITWARDEN_DIR / "tests" / "run_upgrade_tests.sh"
UPGRADE_PROD_SRC = (
    TREE_ROOT
    / "frameworks"
    / "base"
    / "packages"
    / "SettingsProvider"
    / "src"
    / "com"
    / "android"
    / "providers"
    / "settings"
    / "CredentialServiceDefaultUpgrade.java"
)
JDK = TREE_ROOT / "prebuilts" / "jdk" / "jdk21" / "linux-x86" / "bin" / "java"
JAVAC = TREE_ROOT / "prebuilts" / "jdk" / "jdk21" / "linux-x86" / "bin" / "javac"
VIBE_ICONS_KT = VIBEOS_ROOT / "ui" / "design" / "src" / "com" / "vibeos" / "ui" / "icons" / "VibeIcons.kt"

sys.path.insert(0, str(VIBEOS_ROOT / "tools" / "release"))
import source_bundle as sb  # noqa: E402

C40 = "a" * 40
S40 = "b" * 40
H64 = "c" * 64
K64 = "d" * 64

PINNED_VERSION_NAME = "2026.12.0"
PINNED_VERSION_CODE = 22118
PINNED_TAG = "v2026.12.0-bwpm"
PINNED_COMMIT = "ea356b94ff090bde8329fd0a73589deeff7b8d0e"
PINNED_SDK_COMMIT = "569e77563934bc7ad4a2d685c5bce2ed0e95c398"

EXPECTED_AUTOFILL = "com.x8bit.bitwarden/com.x8bit.bitwarden.Autofill.AutofillService"
EXPECTED_CREDMAN = "com.x8bit.bitwarden/com.x8bit.bitwarden.Autofill.CredentialProviderService"
EXPECTED_VIBEPASS = "org.vibeos.vibepass/org.vibeos.vibepass.provider.VibePassCredentialService"


def _extract_vibe_icon_paths(icon_name: str) -> list[str]:
    lines = VIBE_ICONS_KT.read_text(encoding="utf-8").splitlines()
    for i, line in enumerate(lines):
        if f"val {icon_name}: ImageVector" in line:
            paths = []
            j = i + 1
            while j < len(lines):
                s = lines[j].strip()
                m = re.match(r'(?:stroke|fill|both)\("([^"]+)"\)', s)
                if m:
                    paths.append(m.group(1))
                if s == "}" and j > i + 2 and lines[j - 1].strip() == "}":
                    return paths
                j += 1
    raise AssertionError(f"VibeIcons.{icon_name} not found in {VIBE_ICONS_KT}")


class TestBitwarden(unittest.TestCase):
    def test_parse(self) -> None:
        e = parse(f"# c\n\n2026.12.0 22118 v2026.12.0-bwpm {C40} {S40} {H64} {K64}\n")
        self.assertIsNotNone(e)
        self.assertEqual(
            (e["versionName"], e["versionCode"], e["tag"], e["commit"], e["sdkCommit"], e["sha256"], e["signer"]),
            ("2026.12.0", 22118, "v2026.12.0-bwpm", C40, S40, H64, K64),
        )

    def test_parse_none_pinned(self) -> None:
        self.assertIsNone(parse("# comments only\n\n"))

    def test_parse_rejects_malformed(self) -> None:
        for bad in [
            f"2026.12.0 22118 tag {C40} {S40} {H64}\n",
            f"2026.12.0 xxx tag {C40} {S40} {H64} {K64}\n",
            f"2026.12.0 22118 tag {C40[:-1]} {S40} {H64} {K64}\n",
            f"2026.12.0 22118 tag {C40} {S40} {H64[:-1]} {K64}\n",
            f"2026.12.0 22118 tag {C40} {S40} {H64} {K64.upper()}\n",
            f"2026.12.0 22118 tag {C40} {S40} {H64} {K64}\n2026.12.0 22118 tag {C40} {S40} {H64} {K64}\n",
        ]:
            with self.assertRaises(ValueError, msg=bad):
                parse(bad)

    def test_android_bp(self) -> None:
        bp = android_bp()
        for want in (
            'name: "vibeos_bitwarden_license"',
            '"NOTICE.txt"',
            '"SPDX-license-identifier-GPL-3.0-only"',
            f'name: "{MODULE}"',
            'licenses: ["vibeos_bitwarden_license"]',
            "preprocessed: true",
            "product_specific: true",
        ):
            self.assertIn(want, bp)
        self.assertNotIn("certificate", bp)

    def test_notice_txt(self) -> None:
        notice = notice_txt()
        for want in (
            f"VibeOS {APP_LABEL} ({PACKAGE})",
            "https://github.com/bitwarden/android",
            "https://github.com/bitwarden/sdk-internal",
            "GPL-3.0-only",
            "Bitwarden Inc.",
            "bitwarden/",
        ):
            self.assertIn(want, notice)

    def test_lock_file_pins_upstream_and_apk(self) -> None:
        lock_path = VIBEOS_ROOT / "prebuilts" / "bitwarden.txt"
        self.assertTrue(lock_path.is_file(), f"missing {lock_path}")
        e = parse(lock_path.read_text(encoding="utf-8"))
        self.assertIsNotNone(e)
        self.assertEqual(e["versionName"], PINNED_VERSION_NAME)
        self.assertEqual(e["versionCode"], PINNED_VERSION_CODE)
        self.assertEqual(e["tag"], PINNED_TAG)
        self.assertEqual(e["commit"], PINNED_COMMIT)
        self.assertEqual(e["sdkCommit"], PINNED_SDK_COMMIT)
        self.assertNotEqual(e["sha256"], PENDING_SHA, "built unsigned APK sha256 must be pinned")
        self.assertRegex(e["sha256"], r"^[0-9a-f]{64}$")
        self.assertTrue(
            e["signer"] == PENDING_SIGNER or re.fullmatch(r"[0-9a-f]{64}", e["signer"]),
            f"unexpected signer value: {e['signer']}",
        )

    def test_default_provider_overlay_and_sysconfig(self) -> None:
        manifest_root = ET.parse(BITWARDEN_DIR / "framework-res" / "AndroidManifest.xml").getroot()
        overlay = manifest_root.find("overlay")
        self.assertIsNotNone(overlay)
        ns = "{http://schemas.android.com/apk/res/android}"
        self.assertEqual(overlay.get(ns + "targetPackage"), "android")
        self.assertEqual(overlay.get(ns + "isStatic"), "true")
        self.assertGreater(int(overlay.get(ns + "priority")), 955)

        cfg_root = ET.parse(BITWARDEN_DIR / "framework-res" / "res" / "values" / "config.xml").getroot()
        strings = {el.get("name"): el.text for el in cfg_root.findall("string")}
        arrays = {
            el.get("name"): [item.text for item in el.findall("item")]
            for el in cfg_root.findall("string-array")
        }
        self.assertEqual(strings.get("config_defaultAutofillService"), EXPECTED_AUTOFILL)
        self.assertEqual(arrays.get("config_primaryCredentialProviderService"), [EXPECTED_CREDMAN])
        self.assertEqual(
            arrays.get("config_enabledCredentialProviderService"),
            [EXPECTED_CREDMAN, EXPECTED_VIBEPASS],
        )
        self.assertEqual(
            arrays.get("vendor_required_apps_managed_profile"),
            ["org.vibeos.vibepass", PACKAGE],
        )

        sysconfig_root = ET.parse(BITWARDEN_DIR / "sysconfig-com.x8bit.bitwarden.xml").getroot()
        states = [
            (el.get("package"), el.get("stopped"))
            for el in sysconfig_root.findall("initial-package-state")
        ]
        self.assertIn((PACKAGE, "false"), states)

    def test_patches_branding_icon_telemetry_and_browser_allowlist(self) -> None:
        patches = sorted(p for p in PATCHES_DIR.glob("*.patch"))
        self.assertEqual(len(patches), 9, f"expected 9 patches in {PATCHES_DIR}, got {patches}")
        sdk_patches = sorted(p for p in SDK_PATCHES_DIR.glob("*.patch"))
        self.assertGreaterEqual(len(sdk_patches), 1)

        combined = "\n".join(p.read_text(encoding="utf-8") for p in patches)
        # Patch 0001: F-Droid build hygiene & arm64 preprocessed packaging
        for needle in (
            'appVersionCode = "22118"',
            'appVersionName = "2026.12.0"',
            'abiFilters += listOf("arm64-v8a")',
            "useLegacyPackaging = false",
            "includeInApk = false",
        ):
            self.assertIn(needle, combined)

        # Patch 0002: no Google DAL API, no background org events, no default favicon phone-home
        self.assertIn("https://$host/.well-known/assetlinks.json", combined)
        self.assertIn("followRedirects(false)", combined)
        self.assertIn("settingsDiskSource.isIconLoadingDisabled ?: true", combined)

        # Patch 0003: Passwords name, v5 Key icon matching VibeIcons.Key, GPL-3.0 About line
        self.assertIn('<string name="app_name" translatable="false">Passwords</string>', combined)
        self.assertIn('android:label="@string/app_name"', combined)
        self.assertIn("#FF000000", combined)
        self.assertIn("#FFF4ECDB", combined)
        self.assertIn("Based on Bitwarden (GPL-3.0)", combined)
        for key_path in _extract_vibe_icon_paths("Key"):
            self.assertIn(key_path, combined, f"missing VibeIcons.Key path {key_path}")

        # Patch 0004: org.vibeos.browser allowlisted with exact fingerprint from prebuilts/browser.txt
        browser_txt = (VIBEOS_ROOT / "prebuilts" / "browser.txt").read_text(encoding="utf-8")
        rows = [
            l.split("#", 1)[0].strip().split()
            for l in browser_txt.splitlines()
            if l.split("#", 1)[0].strip()
        ]
        self.assertEqual(len(rows), 1)
        signer_hex = rows[0][4]
        expected_fp = ":".join(signer_hex[i : i + 2].upper() for i in range(0, 64, 2))
        self.assertIn('"package_name": "org.vibeos.browser"', combined)
        self.assertIn(expected_fp, combined)
        self.assertIn('android:name="org.vibeos.browser"', combined)

    def test_patches_v5_restyle_tokens_components_icons_and_screenshots(self) -> None:
        patches = sorted(p for p in PATCHES_DIR.glob("000[5-8]-*.patch"))
        self.assertEqual(len(patches), 4, f"expected 4 v5 restyle patches in {PATCHES_DIR}, got {patches}")
        combined = "\n".join(p.read_text(encoding="utf-8") for p in patches)

        # Patch 0005: VibeOS v5 tokens, colors, Inter typography, no ripple, dark edge-to-edge
        for needle in (
            "object VibePalette",
            "0xFF000000",
            "0xFFF4ECDB",
            "0xFFF26B1F",
            "fun Modifier.vibeOutline",
            "fun Modifier.blackHalo",
            "val vibeBitwardenColorScheme",
            "interVariableFont(weight = FontWeight.ExtraLight)",
            "LocalRippleConfiguration provides null",
        ):
            self.assertIn(needle, combined)

        # Patch 0006: v5 components (floating pill bottom bar, VibeSwitch, outlined header circles, FAB)
        for needle in (
            "BitwardenBottomAppBar.kt",
            "BitwardenSwitch.kt",
            "BitwardenTopAppBar.kt",
            "BitwardenFloatingActionButton.kt",
            "LocalHeaderIconOutlined provides true",
            "VibeDimens.pageMargin",
        ):
            self.assertIn(needle, combined)

        # Patch 0007: VibeIcons stroke drawables, v5 illustrations, and pure-black Autofill RemoteViews
        self.assertIn("autofill_remote_view.xml", combined)
        self.assertIn("ill_authenticator.xml", combined)
        for icon_name in ("ArrowLeft", "Close", "Search", "Plus", "Copy", "Eye", "Lock", "Trash"):
            for path_data in _extract_vibe_icon_paths(icon_name):
                self.assertIn(path_data, combined, f"missing VibeIcons.{icon_name} path {path_data}")

        # Patch 0008: updated UI unit tests and 30-screen Robolectric screenshot suite
        self.assertIn("VibeV5ScreenshotsTest.kt", combined)
        self.assertIn("VIBEOS_SCREENSHOTS_DIR", combined)

        # Patch 0009: hide dead Theme and Dynamic colors rows in Settings > Appearance
        patch_0009 = sorted(PATCHES_DIR.glob("0009-*.patch"))
        self.assertEqual(len(patch_0009), 1, f"expected 1 patch 0009 in {PATCHES_DIR}, got {patch_0009}")
        text_0009 = patch_0009[0].read_text(encoding="utf-8")
        for needle in (
            "AppearanceScreen.kt",
            "AppearanceViewModel.kt",
            "AppearanceScreenTest.kt",
            "isThemeSupported = false",
            "isDynamicColorsSupported = false",
            "if (state.isThemeSupported)",
        ):
            self.assertIn(needle, text_0009)

    def test_framework_v3_upgrade_patch_and_product_wiring(self) -> None:
        # The patch that introduces the v3 marker (later patches may show it as context).
        v3_patches = sorted(
            p
            for p in FW_PATCH_DIR.glob("*.patch")
            if '+    static final String MARKER_SETTING_V3 = "vibeos_credman_default_upgrade_v3";'
            in p.read_text(encoding="utf-8")
        )
        self.assertEqual(len(v3_patches), 1, f"expected 1 v3 upgrade patch in {FW_PATCH_DIR}")
        text = v3_patches[0].read_text(encoding="utf-8")
        for needle in (
            "vibeos_credman_default_upgrade_v3",
            "config_defaultAutofillService",
            "Settings.Secure.AUTOFILL_SERVICE",
            "LEGACY_DEFAULT_CREDMAN_PROVIDER",
        ):
            self.assertIn(needle, text)
        self.assertNotIn("SETTINGS_VERSION =", text)

        bw_mk = (BITWARDEN_DIR / "bitwarden.mk").read_text(encoding="utf-8")
        for mod in (
            "VibeOSBitwarden",
            "VibeOSBitwardenFrameworkRes",
            "sysconfig-com.x8bit.bitwarden.xml",
            "ro.vibeos.credman.default_upgrade=true",
        ):
            self.assertIn(mod, bw_mk)

        # Not shipped since 2026-12-24 (owner): no product inherits it, VibePass holds the defaults
        # and the upgrade gate, and patch v4 moves phones' Bitwarden settings to VibePass.
        for mk_path in (
            VIBEOS_ROOT / "devices" / "macan" / "device.mk",
            VIBEOS_ROOT / "devices" / "grizzly" / "device.mk",
            VIBEOS_ROOT / "products" / "vibeos_gsi_arm64.mk",
        ):
            self.assertNotIn(
                "$(call inherit-product, vendor/vibeos/bitwarden/bitwarden.mk)",
                mk_path.read_text(encoding="utf-8"),
            )
        vibepass_mk = (VIBEOS_ROOT / "apps" / "VibePass" / "vibepass.mk").read_text(encoding="utf-8")
        self.assertIn("ro.vibeos.credman.default_upgrade=true", vibepass_mk)
        vibepass_overlay = (
            VIBEOS_ROOT / "apps" / "VibePass" / "overlay" / "framework-res" / "res" / "values" / "config.xml"
        ).read_text(encoding="utf-8")
        self.assertIn("org.vibeos.vibepass/org.vibeos.vibepass.autofill.VibePassAutofillService",
                      vibepass_overlay)
        v4_patches = [
            p for p in FW_PATCH_DIR.glob("*.patch")
            if '+    static final String MARKER_SETTING_V4 = "vibeos_credman_default_upgrade_v4";'
            in p.read_text(encoding="utf-8")
        ]
        self.assertEqual(len(v4_patches), 1, "expected 1 v4 (Bitwarden removed) upgrade patch")

    def test_source_bundle_integration(self) -> None:
        gpl_sources = sb.parse_gpl_sources(
            (VIBEOS_ROOT / "tools" / "release" / "gpl-sources.txt").read_text(encoding="utf-8")
        )
        self.assertIn("vendor/vibeos/bitwarden", gpl_sources)
        self.assertIn("GPL-3.0-only", gpl_sources["vendor/vibeos/bitwarden"])

        with tempfile.TemporaryDirectory() as td:
            root = pathlib.Path(td)
            tf_zip = root / "target_files.zip"
            with zipfile.ZipFile(tf_zip, "w") as z:
                z.writestr("PRODUCT/app/VibeOSBitwarden/VibeOSBitwarden.apk", b"apk")

            apks_txt = root / "apks.txt"
            apks_txt.write_text("", encoding="utf-8")
            prebuilt_src = root / "prebuilt-sources.txt"
            prebuilt_src.write_text("", encoding="utf-8")
            browser_txt = root / "browser.txt"
            browser_txt.write_text("", encoding="utf-8")
            bw_txt = root / "bitwarden.txt"
            bw_txt.write_text(
                f"2026.12.0 22118 v2026.12.0-bwpm {C40} {S40} {H64} {K64}\n",
                encoding="utf-8",
            )
            apks_cache = root / "apks"
            browser_cache = root / "browser"
            bw_cache = root / "bitwarden"
            for d in (apks_cache, browser_cache, bw_cache):
                d.mkdir()

            # Missing Bitwarden source tarball must fail.
            rc = sb.main([
                "check-prebuilts",
                str(tf_zip),
                str(apks_txt),
                str(prebuilt_src),
                str(browser_txt),
                str(apks_cache),
                str(browser_cache),
                str(bw_txt),
                str(bw_cache),
            ])
            self.assertEqual(rc, 1)

            # Providing the source tarball makes check pass.
            (bw_cache / source_filename("2026.12.0", H64)).write_bytes(b"bw-source-tarball")
            rc = sb.main([
                "check-prebuilts",
                str(tf_zip),
                str(apks_txt),
                str(prebuilt_src),
                str(browser_txt),
                str(apks_cache),
                str(browser_cache),
                str(bw_txt),
                str(bw_cache),
            ])
            self.assertEqual(rc, 0)

    @unittest.skipUnless(
        UPGRADE_PROD_SRC.is_file() and JAVAC.is_file() and JDK.is_file() and RUN_UPGRADE_TESTS.is_file(),
        "needs SettingsProvider CredentialServiceDefaultUpgrade.java and JDK in tree",
    )
    def test_bitwarden_default_upgrade_java_unit_tests(self) -> None:
        r = subprocess.run(["bash", str(RUN_UPGRADE_TESTS)], capture_output=True, text=True, check=False)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertRegex(r.stdout, r"OK \([89] tests\)|OK \(\d{2,} tests\)")


if __name__ == "__main__":
    unittest.main()

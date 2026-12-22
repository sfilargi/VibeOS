# SPDX-License-Identifier: Apache-2.0
"""Host schema and policy tests for VibeOS base SystemUI and SettingsProvider RROs (P1.5)."""

from __future__ import annotations

import pathlib
import unittest
import xml.etree.ElementTree as ET


VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
TREE_ROOT = VIBEOS_ROOT.parents[1]
OVERLAYS_ROOT = VIBEOS_ROOT / "ui" / "overlays"
SYSTEMUI_RRO = OVERLAYS_ROOT / "systemui-res"
SETTINGS_PROVIDER_RRO = OVERLAYS_ROOT / "settingsprovider-res"
MACAN_DIR = VIBEOS_ROOT / "devices" / "macan"

SYSTEMUI_TARGET_RES = TREE_ROOT / "frameworks/base/packages/SystemUI/res"
FRAMEWORK_SYMBOLS_XML = TREE_ROOT / "frameworks/base/core/res/res/values/symbols.xml"
SETTINGSLIB_THEME_RES = TREE_ROOT / "frameworks/base/packages/SettingsLib/SettingsTheme/res"
SETTINGS_PROVIDER_TARGET_RES = TREE_ROOT / "frameworks/base/packages/SettingsProvider/res"

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

# Resource tags whose `name` attribute identifies an overlayable resource entry.
RESOURCE_TAGS = {"bool", "color", "dimen", "fraction", "integer", "string", "string-array", "integer-array", "array"}


def _collect_resources(res_dir: pathlib.Path, subdirs: tuple[str, ...] | None = None) -> dict[tuple[str, str], str]:
    """Return {(type, name): text} for all XML resource files under res_dir."""
    found: dict[tuple[str, str], str] = {}
    if subdirs is None:
        xml_files = sorted(res_dir.glob("values*/*.xml"))
    else:
        xml_files = [p for sub in subdirs for p in sorted((res_dir / sub).glob("*.xml"))]
    for path in xml_files:
        root = ET.parse(path).getroot()
        if root.tag != "resources":
            continue
        for child in root:
            tag = child.tag
            if tag == "item":
                res_type = child.attrib.get("type")
            elif tag in RESOURCE_TAGS:
                res_type = tag
            else:
                continue
            name = child.attrib.get("name")
            if res_type and name:
                found[(res_type, name)] = (child.text or "").strip()
    return found


class VibeBaseOverlaysTest(unittest.TestCase):
    def _assert_static_rro(
        self,
        rro_dir: pathlib.Path,
        module_name: str,
        target_package: str,
        expected_priority: int = 980,
    ) -> None:
        bp = (rro_dir / "Android.bp").read_text(encoding="utf-8")
        self.assertIn("runtime_resource_overlay", bp)
        self.assertIn(f'name: "{module_name}"', bp)
        self.assertIn("product_specific: true", bp)
        self.assertIn('certificate: "platform"', bp)

        manifest = ET.parse(rro_dir / "AndroidManifest.xml").getroot()
        overlay = manifest.find("overlay")
        self.assertIsNotNone(overlay, f"{module_name} missing <overlay>")
        assert overlay is not None
        self.assertEqual(overlay.attrib.get(ANDROID_NS + "targetPackage"), target_package)
        self.assertEqual(overlay.attrib.get(ANDROID_NS + "isStatic"), "true")
        self.assertEqual(int(overlay.attrib.get(ANDROID_NS + "priority", "0")), expected_priority)

        app = manifest.find("application")
        self.assertIsNotNone(app, f"{module_name} missing <application>")
        assert app is not None
        self.assertEqual(app.attrib.get(ANDROID_NS + "hasCode"), "false")

    def test_systemui_rro_manifest_and_bp(self) -> None:
        self._assert_static_rro(SYSTEMUI_RRO, "VibeOSSystemUIRes", "com.android.systemui", 980)

    def test_settingsprovider_rro_manifest_and_bp(self) -> None:
        self._assert_static_rro(
            SETTINGS_PROVIDER_RRO,
            "VibeOSSettingsProviderRes",
            "com.android.providers.settings",
            980,
        )

    def test_systemui_rro_values_and_night_parity(self) -> None:
        day = _collect_resources(SYSTEMUI_RRO / "res", ("values",))
        night = _collect_resources(SYSTEMUI_RRO / "res", ("values-night",))

        # Required behavioral overrides.
        self.assertEqual(day[("bool", "config_showClipboardConfirmation")], "false")
        self.assertEqual(day[("bool", "flag_monet")], "false")
        self.assertEqual(day[("bool", "config_wallpaperZoomEnabled")], "false")
        self.assertEqual(day[("bool", "config_vibeosVibeUiEnabled")], "true")
        self.assertEqual(day[("dimen", "lockscreen_behind_scrim_alpha")], "0.0")
        self.assertEqual(night[("bool", "post_recording_light_toolbar")], "false")

        # AOD, OFF, PULSING, UNLOCKED, and KEYGUARD scrims use shade_scrim_background_dark
        # and stay AOSP black (#000000).
        self.assertNotIn(("color", "shade_scrim_background_dark"), day)
        self.assertNotIn(("color", "shade_scrim_background_dark"), night)

        # Key VibeOS v5 surface colors and zero drop shadows.
        self.assertEqual(day[("color", "notification_scrim_base")], "#FF000000")
        self.assertEqual(day[("color", "shade_panel_fallback")], "#FF000000")
        self.assertEqual(day[("color", "bouncer_fallback_bg")], "#FF000000")
        self.assertEqual(day[("color", "global_actions_grid_background")], "#FF000000")
        self.assertEqual(day[("color", "global_actions_lite_emergency_background")], "#FFF26B1F")
        self.assertEqual(day[("color", "keyguard_shadow_color")], "#00000000")
        self.assertEqual(day[("color", "nav_key_button_shadow_color")], "#00000000")

        # Every color present in both day and night must be identical (no dark mode).
        for key, night_val in night.items():
            if key[0] == "color" and key in day:
                self.assertEqual(
                    night_val,
                    day[key],
                    f"Night mode color mismatch for {key[1]}: day={day[key]} night={night_val}",
                )

    def test_systemui_rro_schema_matches_aosp_target(self) -> None:
        target = _collect_resources(SYSTEMUI_TARGET_RES, ("values", "values-night"))
        # SystemUI-res statically links dynamiccolors (SystemUI/Android.bp:423), which generates
        # materialColor* and customColor* matching framework symbols.xml, plus SettingsLib
        # (SettingsTheme) and material-1.14.0 dynamic color roles in values-v34.
        syms_root = ET.parse(FRAMEWORK_SYMBOLS_XML).getroot()
        for child in syms_root:
            if child.tag == "java-symbol" and child.attrib.get("type") == "color":
                name = child.attrib.get("name", "")
                if name.startswith(("materialColor", "customColor")):
                    target[("color", name)] = ""
        target.update(
            _collect_resources(
                SETTINGSLIB_THEME_RES,
                ("values", "values-night", "values-v34", "values-night-v34"),
            )
        )
        overlay = _collect_resources(SYSTEMUI_RRO / "res", ("values", "values-night"))
        self.assertTrue(overlay, "VibeOSSystemUIRes has no resources")
        missing = sorted(key for key in overlay if key not in target)
        self.assertEqual(
            missing,
            [],
            f"VibeOSSystemUIRes declares keys missing from AOSP SystemUI res/: {missing}",
        )

    def test_systemui_rro_no_collision_with_macan_hardware_overlays(self) -> None:
        vibe_keys = set(_collect_resources(SYSTEMUI_RRO / "res", ("values", "values-night")))
        macan_rros = [
            MACAN_DIR / "overlay" / "VibeOSMacanSystemUIRes" / "res",
            MACAN_DIR / "flashlight" / "overlay" / "systemui-res" / "res",
            MACAN_DIR / "aod" / "overlay" / "systemui-res" / "res",
        ]
        for macan_res in macan_rros:
            macan_keys = set(_collect_resources(macan_res, ("values",)))
            overlap = sorted(vibe_keys & macan_keys)
            self.assertEqual(
                overlap,
                [],
                f"VibeOSSystemUIRes collides with {macan_res}: {overlap}",
            )

    def test_settingsprovider_rro_values_and_schema(self) -> None:
        target = _collect_resources(SETTINGS_PROVIDER_TARGET_RES, ("values",))
        overlay = _collect_resources(SETTINGS_PROVIDER_RRO / "res", ("values",))
        self.assertTrue(overlay, "VibeOSSettingsProviderRes has no resources")

        missing = sorted(key for key in overlay if key not in target)
        self.assertEqual(
            missing,
            [],
            f"VibeOSSettingsProviderRes declares keys missing from SettingsProvider res/: {missing}",
        )

        self.assertEqual(overlay[("fraction", "def_window_animation_scale")], "100%")
        self.assertEqual(overlay[("fraction", "def_window_transition_scale")], "100%")
        self.assertEqual(overlay[("bool", "def_notification_bubbles")], "false")
        self.assertEqual(overlay[("bool", "def_screen_brightness_automatic_mode")], "true")
        self.assertEqual(overlay[("bool", "def_haptic_feedback")], "true")
        self.assertIn(overlay[("integer", "def_heads_up_enabled")], ("0", "1"))


if __name__ == "__main__":
    unittest.main()

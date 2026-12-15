# SPDX-License-Identifier: Apache-2.0
"""Host XML parser and policy tests for VibeOSRamsFrameworkRes (P1.4)."""

from __future__ import annotations

import pathlib
import unittest
import xml.etree.ElementTree as ET


VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
TREE_ROOT = VIBEOS_ROOT.parents[1]
FRAMEWORK_RRO = VIBEOS_ROOT / "ui" / "overlays" / "framework-res"
FRAMEWORK_TARGET_RES = TREE_ROOT / "frameworks/base/core/res/res"
MACAN_DIR = VIBEOS_ROOT / "devices" / "macan"

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

SCALAR_RESOURCE_TAGS = {
    "bool",
    "color",
    "dimen",
    "fraction",
    "integer",
    "string",
    "string-array",
    "integer-array",
    "array",
}


def _collect_resources(
    res_dir: pathlib.Path,
    subdirs: tuple[str, ...] | None = None,
) -> dict[tuple[str, str], str]:
    """Return {(type, name): text} for scalar and style entries under res_dir."""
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
            elif tag in SCALAR_RESOURCE_TAGS or tag == "style":
                res_type = tag
            else:
                continue
            name = child.attrib.get("name")
            if res_type and name:
                found[(res_type, name)] = (child.text or "").strip()
    return found


def _collect_styles(res_dir: pathlib.Path, subdir: str) -> dict[str, tuple[str | None, dict[str, str]]]:
    """Return {style_name: (parent, {item_name: item_value})} for a values* dir."""
    styles: dict[str, tuple[str | None, dict[str, str]]] = {}
    for path in sorted((res_dir / subdir).glob("*.xml")):
        root = ET.parse(path).getroot()
        if root.tag != "resources":
            continue
        for child in root:
            if child.tag != "style":
                continue
            name = child.attrib.get("name")
            if not name:
                continue
            parent = child.attrib.get("parent")
            items = {
                item.attrib["name"]: (item.text or "").strip()
                for item in child
                if item.tag == "item" and "name" in item.attrib
            }
            styles[name] = (parent, items)
    return styles


class RamsFrameworkOverlayTest(unittest.TestCase):
    def test_manifest_and_bp(self) -> None:
        bp = (FRAMEWORK_RRO / "Android.bp").read_text(encoding="utf-8")
        self.assertIn("runtime_resource_overlay", bp)
        self.assertIn('name: "VibeOSRamsFrameworkRes"', bp)
        self.assertIn("product_specific: true", bp)
        self.assertIn('certificate: "platform"', bp)

        manifest = ET.parse(FRAMEWORK_RRO / "AndroidManifest.xml").getroot()
        overlay = manifest.find("overlay")
        self.assertIsNotNone(overlay, "VibeOSRamsFrameworkRes missing <overlay>")
        assert overlay is not None
        self.assertEqual(overlay.attrib.get(ANDROID_NS + "targetPackage"), "android")
        self.assertEqual(overlay.attrib.get(ANDROID_NS + "isStatic"), "true")
        self.assertEqual(int(overlay.attrib.get(ANDROID_NS + "priority", "0")), 980)

        app = manifest.find("application")
        self.assertIsNotNone(app, "VibeOSRamsFrameworkRes missing <application>")
        assert app is not None
        self.assertEqual(app.attrib.get(ANDROID_NS + "hasCode"), "false")

    def test_paper_palette_and_dimensions(self) -> None:
        day = _collect_resources(FRAMEWORK_RRO / "res", ("values",))

        # Surface/background Paper (#F2F2F0), primary ink (#262626), quiet ink (#6B6B6B).
        self.assertEqual(day[("color", "background_device_default_light")], "#FFF2F2F0")
        self.assertEqual(day[("color", "background_device_default_dark")], "#FFF2F2F0")
        self.assertEqual(day[("color", "background_floating_device_default_light")], "#FFF2F2F0")
        self.assertEqual(day[("color", "background_floating_device_default_dark")], "#FFF2F2F0")
        self.assertEqual(day[("color", "accent_device_default_light")], "#FF262626")
        self.assertEqual(day[("color", "accent_device_default_dark")], "#FF262626")
        self.assertEqual(day[("color", "accent_device_default")], "#FF262626")
        self.assertEqual(day[("color", "foreground_device_default_light")], "#FF262626")
        self.assertEqual(day[("color", "foreground_device_default_dark")], "#FF262626")
        self.assertEqual(day[("color", "system_on_surface_light")], "#FF262626")
        self.assertEqual(day[("color", "system_on_surface_variant_light")], "#FF6B6B6B")
        self.assertEqual(day[("color", "error_color_device_default_light")], "#FFB43619")
        self.assertEqual(day[("color", "system_on_error_container_light")], "#FFA33015")
        self.assertEqual(day[("color", "list_divider_color_light")], "#FFD2D2D0")

        # Dialog & button corner radii and casing.
        self.assertEqual(day[("dimen", "config_dialogCornerRadius")], "10dp")
        self.assertEqual(day[("dimen", "config_bottomDialogCornerRadius")], "10dp")
        self.assertEqual(day[("dimen", "config_buttonCornerRadius")], "24dp")
        self.assertEqual(day[("bool", "config_buttonTextAllCaps")], "false")

    def test_night_mode_parity(self) -> None:
        day = _collect_resources(FRAMEWORK_RRO / "res", ("values",))
        night = _collect_resources(FRAMEWORK_RRO / "res", ("values-night",))

        self.assertTrue(night, "values-night/ must define resources for night parity")
        for key, night_val in night.items():
            if key[0] == "color":
                self.assertIn(key, day, f"Night color {key[1]} missing from values/colors.xml")
                self.assertEqual(
                    night_val,
                    day[key],
                    f"Night mode color mismatch for {key[1]}: day={day[key]} night={night_val}",
                )

        # Every system_*_dark token must match its system_*_light counterpart.
        for (res_type, name), val in day.items():
            if res_type == "color" and name.startswith("system_") and name.endswith("_dark"):
                light_name = name[: -len("_dark")] + "_light"
                self.assertIn(("color", light_name), day)
                self.assertEqual(
                    val,
                    day[("color", light_name)],
                    f"Dark token {name} ({val}) differs from {light_name} ({day[('color', light_name)]})",
                )

    def test_themes_and_alert_dialog_force_dark_disabled(self) -> None:
        day_styles = _collect_styles(FRAMEWORK_RRO / "res", "values")
        night_styles = _collect_styles(FRAMEWORK_RRO / "res", "values-night")

        for theme_name in (
            "Theme.DeviceDefault",
            "Theme.DeviceDefault.Light",
            "Theme.DeviceDefault.Dialog.Alert",
            "Theme.DeviceDefault.Light.Dialog.Alert",
        ):
            self.assertIn(theme_name, day_styles, f"Missing {theme_name} in values/themes.xml")
            _, items = day_styles[theme_name]
            self.assertEqual(items.get("android:colorBackground"), "#FFF2F2F0")
            self.assertEqual(items.get("android:colorBackgroundFloating"), "#FFF2F2F0")
            self.assertEqual(items.get("android:colorAccent"), "#FF262626")
            self.assertEqual(items.get("android:textColorPrimary"), "#FF262626")
            self.assertEqual(items.get("android:textColorSecondary"), "#FF6B6B6B")
            self.assertEqual(items.get("android:forceDarkAllowed"), "false")

        for theme_name in ("Theme.DeviceDefault.DayNight", "Theme.DeviceDefault.Dialog.Alert.DayNight"):
            self.assertIn(theme_name, day_styles)
            self.assertIn(theme_name, night_styles)
            self.assertEqual(day_styles[theme_name][1].get("android:forceDarkAllowed"), "false")
            self.assertEqual(night_styles[theme_name][1].get("android:forceDarkAllowed"), "false")
            self.assertEqual(
                night_styles[theme_name][0],
                day_styles[theme_name][0],
                f"{theme_name} must keep the same Light parent in values-night/",
            )

        for night_theme in ("Theme.DeviceDefault.Settings", "Theme.DeviceDefault.SystemUI"):
            self.assertIn(night_theme, night_styles)
            self.assertEqual(night_styles[night_theme][1].get("android:forceDarkAllowed"), "false")

        self.assertIn("AlertDialog.DeviceDefault", day_styles)
        self.assertIn("AlertDialog.DeviceDefault.Light", day_styles)

    def test_schema_matches_aosp_framework_res(self) -> None:
        target = _collect_resources(FRAMEWORK_TARGET_RES, ("values", "values-night"))
        overlay = _collect_resources(FRAMEWORK_RRO / "res", ("values", "values-night"))
        self.assertTrue(overlay, "VibeOSRamsFrameworkRes has no resources")
        missing = sorted(key for key in overlay if key not in target)
        self.assertEqual(
            missing,
            [],
            f"VibeOSRamsFrameworkRes declares keys missing from frameworks/base/core/res/res/: {missing}",
        )

    def test_no_collision_with_macan_hardware_overlays(self) -> None:
        rams_keys = set(_collect_resources(FRAMEWORK_RRO / "res", ("values", "values-night")))

        # Explicit guard for critical macan hardware keys.
        for protected_key in (
            ("integer-array", "config_udfps_sensor_props"),
            ("string", "config_mainBuiltInDisplayCutout"),
            ("dimen", "rounded_corner_radius"),
        ):
            self.assertNotIn(protected_key, rams_keys)

        # Scan every macan overlay targeting android.
        macan_android_overlays: list[pathlib.Path] = []
        for manifest_path in sorted(MACAN_DIR.rglob("AndroidManifest.xml")):
            root = ET.parse(manifest_path).getroot()
            overlay = root.find("overlay")
            if overlay is not None and overlay.attrib.get(ANDROID_NS + "targetPackage") == "android":
                macan_android_overlays.append(manifest_path.parent / "res")

        self.assertTrue(macan_android_overlays, "Expected at least one macan android overlay")
        for macan_res in macan_android_overlays:
            macan_keys = set(_collect_resources(macan_res))
            overlap = sorted(rams_keys & macan_keys)
            self.assertEqual(
                overlap,
                [],
                f"VibeOSRamsFrameworkRes collides with {macan_res}: {overlap}",
            )


if __name__ == "__main__":
    unittest.main()

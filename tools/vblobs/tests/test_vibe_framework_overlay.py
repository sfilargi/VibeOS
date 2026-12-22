# SPDX-License-Identifier: Apache-2.0
"""Host XML parser and policy tests for VibeOSFrameworkRes (P1.4)."""

from __future__ import annotations

import pathlib
import struct
import unittest
import xml.etree.ElementTree as ET
import zlib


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


def _normalize_style_parent(name: str, parent: str | None) -> str | None:
    """Resolve explicit or implicit dot-notation parent to a bare framework style name."""
    if parent is None:
        return name.rsplit(".", 1)[0] if "." in name else None
    if parent == "":
        return None
    for prefix in ("@*android:style/", "@android:style/", "@style/", "android:"):
        if parent.startswith(prefix):
            return parent[len(prefix):]
    return parent


def _normalize_attr_name(attr_name: str) -> str:
    """Strip android: / *android: / androidprv: prefix so AOSP and RRO item keys match."""
    for prefix in ("*android:", "androidprv:", "android:"):
        if attr_name.startswith(prefix):
            return attr_name[len(prefix):]
    return attr_name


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


def _resolve_style_attrs(
    styles: dict[str, tuple[str | None, dict[str, str]]],
    style_name: str,
) -> dict[str, str]:
    """Walk the parent chain of style_name and return {bare_attr_name: value}."""
    resolved: dict[str, str] = {}
    cur: str | None = style_name
    seen: set[str] = set()
    while cur and cur not in seen:
        seen.add(cur)
        entry = styles.get(cur)
        if entry is None:
            break
        parent, items = entry
        for attr_name, val in items.items():
            bare = _normalize_attr_name(attr_name)
            if bare not in resolved:
                resolved[bare] = val
        cur = _normalize_style_parent(cur, parent)
    return resolved


class VibeFrameworkOverlayTest(unittest.TestCase):
    def test_manifest_and_bp(self) -> None:
        bp = (FRAMEWORK_RRO / "Android.bp").read_text(encoding="utf-8")
        self.assertIn("runtime_resource_overlay", bp)
        self.assertIn('name: "VibeOSFrameworkRes"', bp)
        self.assertIn("product_specific: true", bp)
        self.assertIn('certificate: "platform"', bp)

        manifest = ET.parse(FRAMEWORK_RRO / "AndroidManifest.xml").getroot()
        overlay = manifest.find("overlay")
        self.assertIsNotNone(overlay, "VibeOSFrameworkRes missing <overlay>")
        assert overlay is not None
        self.assertEqual(overlay.attrib.get(ANDROID_NS + "targetPackage"), "android")
        self.assertEqual(overlay.attrib.get(ANDROID_NS + "isStatic"), "true")
        self.assertEqual(int(overlay.attrib.get(ANDROID_NS + "priority", "0")), 980)

        app = manifest.find("application")
        self.assertIsNotNone(app, "VibeOSFrameworkRes missing <application>")
        assert app is not None
        self.assertEqual(app.attrib.get(ANDROID_NS + "hasCode"), "false")

    def test_v5_dark_palette_and_dimensions(self) -> None:
        day = _collect_resources(FRAMEWORK_RRO / "res", ("values",))

        # VibeOS v5: Black (#000000) surface, Cream (#F4ECDB) primary ink, Muted Cream (#B3F4ECDB),
        # Orange (#F26B1F) single accent, Line (#59F4ECDB) dividers.
        self.assertEqual(day[("color", "background_device_default_light")], "#FF000000")
        self.assertEqual(day[("color", "background_device_default_dark")], "#FF000000")
        self.assertEqual(day[("color", "background_floating_device_default_light")], "#FF000000")
        self.assertEqual(day[("color", "background_floating_device_default_dark")], "#FF000000")
        self.assertEqual(day[("color", "accent_device_default_light")], "#FFF26B1F")
        self.assertEqual(day[("color", "accent_device_default_dark")], "#FFF26B1F")
        self.assertEqual(day[("color", "accent_device_default")], "#FFF26B1F")
        self.assertEqual(day[("color", "foreground_device_default_light")], "#FFF4ECDB")
        self.assertEqual(day[("color", "foreground_device_default_dark")], "#FFF4ECDB")
        self.assertEqual(day[("color", "system_on_surface_dark")], "#FFF4ECDB")
        self.assertEqual(day[("color", "system_on_surface_variant_dark")], "#B3F4ECDB")
        self.assertEqual(day[("color", "error_color_device_default_light")], "#FFF26B1F")
        self.assertEqual(day[("color", "system_on_error_container_dark")], "#FFF26B1F")
        self.assertEqual(day[("color", "list_divider_color_light")], "#59F4ECDB")

        # Dialog & button corner radii and casing.
        self.assertEqual(day[("dimen", "config_dialogCornerRadius")], "10dp")
        self.assertEqual(day[("dimen", "config_bottomDialogCornerRadius")], "10dp")
        self.assertEqual(day[("dimen", "config_buttonCornerRadius")], "24dp")
        self.assertEqual(day[("bool", "config_buttonTextAllCaps")], "false")

    def test_night_mode_parity_and_4a_light_split(self) -> None:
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

        # 4A (spec section 3.2): Material 3 light named roles use the Warm Cream Paper light
        # palette so third-party light apps get v5 light colours and M3 dark Snackbars
        # (inverseSurface = system_surface_light) are Warm Cream Paper instead of #000 on #000.
        expected_4a_light: dict[str, str] = {
            "system_background_light": "#FFFBF9F5",
            "system_on_background_light": "#FF1C1B19",
            "system_surface_light": "#FFFBF9F5",
            "system_surface_bright_light": "#FFFBF9F5",
            "system_surface_dim_light": "#FFDDDAD2",
            "system_surface_container_light": "#FFF0EEE7",
            "system_surface_container_low_light": "#FFF6F3EE",
            "system_surface_container_lowest_light": "#FFFFFDF9",
            "system_surface_container_high_light": "#FFEBE8E0",
            "system_surface_container_highest_light": "#FFF4ECDB",
            "system_surface_variant_light": "#FFF4ECDB",
            "system_surface_tint_light": "#FFA24613",
            "system_on_surface_light": "#FF1C1B19",
            "system_on_surface_variant_light": "#FF4A4741",
            "system_primary_light": "#FFA24613",
            "system_on_primary_light": "#FFFFFDFB",
            "system_primary_container_light": "#FFFFD6C2",
            "system_on_primary_container_light": "#FF180A00",
            "system_secondary_light": "#FF645E51",
            "system_on_secondary_light": "#FFFFFDF9",
            "system_secondary_container_light": "#FFF4ECDB",
            "system_on_secondary_container_light": "#FF161411",
            "system_tertiary_light": "#FFA24613",
            "system_on_tertiary_light": "#FFFFFDFB",
            "system_tertiary_container_light": "#FFFFD6C2",
            "system_on_tertiary_container_light": "#FF180A00",
            "system_outline_light": "#FF7C776C",
            "system_outline_variant_light": "#FFC7C0B2",
            "system_control_activated_light": "#FFA24613",
            "system_control_highlight_light": "#FF1C1B19",
            "system_control_normal_light": "#FF4A4741",
            "system_error_light": "#FFB43619",
            "system_on_error_light": "#FFFFFDFC",
            "system_error_container_light": "#FFFFD5C9",
            "system_on_error_container_light": "#FF1A0602",
            "system_inverse_surface_light": "#FF2E2C29",
            "system_inverse_on_surface_light": "#FFF7F1E4",
            "system_inverse_primary_light": "#FFF26B1F",
            "system_text_primary_inverse_light": "#FFF7F1E4",
            "system_text_secondary_and_tertiary_inverse_light": "#FFCFC8BA",
            "system_text_hint_inverse_light": "#FFB0A99D",
            "system_text_primary_inverse_disable_only_light": "#FFB0A99D",
            "system_text_secondary_and_tertiary_inverse_disabled_light": "#FF948E84",
            "system_primary_dim_light": "#FF4C1F05",
            "system_secondary_dim_light": "#FF3A3630",
            "system_tertiary_dim_light": "#FF4C1F05",
            "system_error_dim_light": "#FF52180A",
        }

        for light_name, expected_val in expected_4a_light.items():
            self.assertEqual(
                day[("color", light_name)],
                expected_val,
                f"4A light token {light_name} mismatch",
            )

        # Every non-4A system_*_dark token (tonal ramps, fixed roles, palette keys,
        # scrim/shadow, SystemUI custom roles) must still match its *_light counterpart.
        for (res_type, name), val in day.items():
            if res_type == "color" and name.startswith("system_") and name.endswith("_dark"):
                light_name = name[: -len("_dark")] + "_light"
                self.assertIn(("color", light_name), day)
                if light_name in expected_4a_light:
                    self.assertNotEqual(
                        val,
                        day[("color", light_name)],
                        f"Expected 4A light/dark split for {light_name} vs {name}",
                    )
                else:
                    self.assertEqual(
                        val,
                        day[("color", light_name)],
                        f"Mode-invariant token {name} ({val}) differs from {light_name} ({day[('color', light_name)]})",
                    )

        # Dark named roles stay locked to v5 (1A: system_primary_dark stays cream;
        # inverseSurface/inverseOnSurface/inversePrimary fix dark snackbars).
        self.assertEqual(day[("color", "system_primary_dark")], "#FFF4ECDB")
        self.assertEqual(day[("color", "system_on_primary_dark")], "#FF000000")
        self.assertEqual(day[("color", "system_surface_dark")], "#FF000000")
        self.assertEqual(day[("color", "system_on_surface_dark")], "#FFF4ECDB")
        self.assertEqual(day[("color", "system_tertiary_dark")], "#FFF26B1F")
        self.assertEqual(day[("color", "system_error_dark")], "#FFF26B1F")
        self.assertEqual(day[("color", "system_inverse_surface_dark")], "#FFF4ECDB")
        self.assertEqual(day[("color", "system_inverse_on_surface_dark")], "#FF000000")
        self.assertEqual(day[("color", "system_inverse_primary_dark")], "#FFA24613")

    def test_v5_tonal_palettes_complete_and_monotonic(self) -> None:
        """All 156 concrete tonal entries match the approved v5 palette spec (2A, 3A)."""
        day = _collect_resources(FRAMEWORK_RRO / "res", ("values",))
        shades = ("0", "10", "50", "100", "200", "300", "400", "500", "600", "700", "800", "900", "1000")
        expected_ramps: dict[str, tuple[str, ...]] = {
            "neutral1": (
                "#FFFFFDF9", "#FFFBF6EC", "#FFF7F1E4", "#FFF4ECDB", "#FFCFC8BA", "#FFB0A99D",
                "#FF948E84", "#FF7A756D", "#FF615E58", "#FF494742", "#FF2E2C29", "#FF1C1B19",
                "#FF000000",
            ),
            "neutral2": (
                "#FFFFFDF9", "#FFFBF6EC", "#FFF7F1E4", "#FFF4ECDB", "#FFC7C0B2", "#FFAEA799",
                "#FF969083", "#FF7C776C", "#FF625F57", "#FF4A4741", "#FF2E2C29", "#FF1C1B18",
                "#FF000000",
            ),
            "accent1": (
                "#FFFFFDFB", "#FFFFF6F0", "#FFFFEAE0", "#FFFFD6C2", "#FFF26B1F", "#FFDB621F",
                "#FFC5571A", "#FFB34F17", "#FFA24613", "#FF4C1F05", "#FF241000", "#FF180A00",
                "#FF000000",
            ),
            "accent2": (
                "#FFFFFDF9", "#FFFBF6EC", "#FFF7EFE0", "#FFF4ECDB", "#FFD8CEBA", "#FFB8AF9B",
                "#FF9B9281", "#FF7F7869", "#FF645E51", "#FF3A3630", "#FF1D1B17", "#FF161411",
                "#FF000000",
            ),
            "accent3": (
                "#FFFFFDFB", "#FFFFF6F0", "#FFFFEAE0", "#FFFFD6C2", "#FFF26B1F", "#FFDB621F",
                "#FFC5571A", "#FFB34F17", "#FFA24613", "#FF4C1F05", "#FF241000", "#FF180A00",
                "#FF000000",
            ),
            "error": (
                "#FFFFFDFC", "#FFFFF6F4", "#FFFFE9E3", "#FFFFD5C9", "#FFF55D3E", "#FFE25033",
                "#FFD14428", "#FFC23D20", "#FFB43619", "#FF52180A", "#FF260B04", "#FF1A0602",
                "#FF000000",
            ),
        }

        def _rel_luminance(hex_argb: str) -> float:
            rgb = int(hex_argb[3:], 16)
            chans = [((rgb >> shift) & 0xFF) / 255.0 for shift in (16, 8, 0)]
            lin = [c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4 for c in chans]
            return 0.2126 * lin[0] + 0.7152 * lin[1] + 0.0722 * lin[2]

        for ramp, values in expected_ramps.items():
            lums: list[float] = []
            for shade, expected_hex in zip(shades, values):
                for mode in ("light", "dark"):
                    key = ("color", f"system_{ramp}_{shade}_{mode}")
                    self.assertIn(key, day, f"Missing tonal token {key[1]}")
                    self.assertEqual(day[key], expected_hex, f"Mismatch for {key[1]}")
                lums.append(_rel_luminance(expected_hex))
            for i in range(len(lums) - 1):
                self.assertGreater(
                    lums[i],
                    lums[i + 1],
                    f"Ramp {ramp} not strictly monotonic between shades {shades[i]} and {shades[i + 1]}",
                )

        # 2A: accent3 == accent1; 3A: Braun vermilion error ramp; key v5 anchors.
        self.assertEqual(expected_ramps["accent3"], expected_ramps["accent1"])
        self.assertEqual(day[("color", "system_accent1_200_dark")], "#FFF26B1F")
        self.assertEqual(day[("color", "system_error_200_dark")], "#FFF55D3E")
        self.assertEqual(day[("color", "system_error_600_light")], "#FFB43619")
        self.assertEqual(day[("color", "system_neutral1_100_dark")], "#FFF4ECDB")
        self.assertEqual(day[("color", "system_neutral2_600_dark")], "#FF625F57")

    def test_every_aosp_system_color_is_overlaid(self) -> None:
        """Every public and private system_* color in AOSP framework-res is overlaid (5A)."""
        rro_day = _collect_resources(FRAMEWORK_RRO / "res", ("values",))
        rro_night = _collect_resources(FRAMEWORK_RRO / "res", ("values-night",))
        aosp_day = _collect_resources(FRAMEWORK_TARGET_RES, ("values",))
        aosp_night = _collect_resources(FRAMEWORK_TARGET_RES, ("values-night",))

        # 1. Zero un-overlaid system_* colors in frameworks/base/core/res/res/values*/colors.xml.
        missing_day = sorted(
            name
            for (res_type, name) in aosp_day
            if res_type == "color" and name.startswith("system_") and ("color", name) not in rro_day
        )
        self.assertEqual(
            missing_day,
            [],
            f"Un-overlaid system_* colors in AOSP values/: {missing_day}",
        )
        missing_night = sorted(
            name
            for (res_type, name) in aosp_night
            if res_type == "color" and name.startswith("system_") and ("color", name) not in rro_night
        )
        self.assertEqual(
            missing_night,
            [],
            f"Un-overlaid system_* colors in AOSP values-night/: {missing_night}",
        )

        # 2. Every public system_* color in public-final.xml is covered: directly in values/,
        #    via build-generated colors_dynamic.xml (*_light/*_dark targets), or via a res/color/
        #    selector referencing @color/materialColor* (backed by overlaid system_* roles).
        pub_root = ET.parse(FRAMEWORK_TARGET_RES / "values" / "public-final.xml").getroot()
        public_system_colors = sorted(
            child.attrib["name"]
            for child in pub_root
            if child.tag == "public"
            and child.attrib.get("type") == "color"
            and child.attrib.get("name", "").startswith("system_")
        )
        self.assertTrue(public_system_colors, "Expected public system_* colors in public-final.xml")

        uncovered_public: list[str] = []
        for name in public_system_colors:
            if ("color", name) in rro_day:
                continue
            if ("color", f"{name}_light") in rro_day and ("color", f"{name}_dark") in rro_day:
                continue
            selector_path = FRAMEWORK_TARGET_RES / "color" / f"{name}.xml"
            if selector_path.is_file():
                continue
            uncovered_public.append(name)

        self.assertEqual(
            uncovered_public,
            [],
            f"Public AOSP system_* colors not covered by VibeOSFrameworkRes: {uncovered_public}",
        )

    def test_themes_and_alert_dialog_force_dark_disabled(self) -> None:
        day_styles = _collect_styles(FRAMEWORK_RRO / "res", "values")
        night_styles = _collect_styles(FRAMEWORK_RRO / "res", "values-night")

        # Theme.DeviceDefault.Light must not be stripped by an overlay; its palette
        # and radii come from values/colors.xml and values/dimens.xml.
        self.assertNotIn("Theme.DeviceDefault.Light", day_styles)

        self.assertEqual(
            day_styles["Theme.DeviceDefault"][0],
            "@*android:style/Theme.DeviceDefaultBase",
        )
        self.assertEqual(
            day_styles["Theme.DeviceDefault"][1].get("android:forceDarkAllowed"),
            "false",
        )
        self.assertEqual(
            day_styles["Theme.DeviceDefault"][1].get("android:windowLightStatusBar"),
            "false",
        )
        self.assertEqual(
            day_styles["Theme.DeviceDefault"][1].get("android:windowLightNavigationBar"),
            "false",
        )

        for theme_name in (
            "Theme.DeviceDefault.Dialog.Alert",
            "Theme.DeviceDefault.Light.Dialog.Alert",
        ):
            self.assertIn(theme_name, day_styles, f"Missing {theme_name} in values/themes.xml")
            _, items = day_styles[theme_name]
            self.assertEqual(items.get("android:forceDarkAllowed"), "false")

        alert_dark_items = day_styles["Theme.DeviceDefault.Dialog.Alert"][1]
        self.assertEqual(alert_dark_items.get("android:windowElevation"), "0dp")
        self.assertEqual(alert_dark_items.get("android:backgroundDimAmount"), "0.22")
        self.assertEqual(
            day_styles["Theme.DeviceDefault.Light.Dialog.Alert"][0],
            "@android:style/Theme.DeviceDefault.Dialog.Alert",
        )

        for theme_name in ("Theme.DeviceDefault.DayNight", "Theme.DeviceDefault.Dialog.Alert.DayNight"):
            self.assertIn(theme_name, day_styles)
            self.assertIn(theme_name, night_styles)
            self.assertEqual(day_styles[theme_name][1].get("android:forceDarkAllowed"), "false")
            self.assertEqual(night_styles[theme_name][1].get("android:forceDarkAllowed"), "false")
            self.assertEqual(
                night_styles[theme_name][0],
                day_styles[theme_name][0],
                f"{theme_name} must keep the same dark parent in values-night/",
            )

        for night_theme in ("Theme.DeviceDefault.Settings", "Theme.DeviceDefault.SystemUI"):
            self.assertIn(night_theme, night_styles)
            self.assertEqual(night_styles[night_theme][1].get("android:forceDarkAllowed"), "false")

        self.assertIn("AlertDialog.DeviceDefault", day_styles)
        self.assertIn("AlertDialog.DeviceDefault.Light", day_styles)

    def test_overlaid_styles_preserve_all_aosp_attributes(self) -> None:
        aosp_day = _collect_styles(FRAMEWORK_TARGET_RES, "values")
        aosp_night_only = _collect_styles(FRAMEWORK_TARGET_RES, "values-night")
        aosp_night = dict(aosp_day)
        aosp_night.update(aosp_night_only)

        rro_day = _collect_styles(FRAMEWORK_RRO / "res", "values")
        rro_night = _collect_styles(FRAMEWORK_RRO / "res", "values-night")

        # Simulate Android RRO style replacement (entire ResTable_map_entry replaced per config,
        # with config specificity beating overlay layering: OV(night) > FW(night) > OV() > FW()).
        merged_day = dict(aosp_day)
        merged_day.update(rro_day)
        merged_night = dict(aosp_day)
        merged_night.update(rro_day)
        merged_night.update(aosp_night_only)
        merged_night.update(rro_night)

        for style_name in sorted(rro_day):
            expected = set(_resolve_style_attrs(aosp_day, style_name))
            actual = set(_resolve_style_attrs(merged_day, style_name))
            missing = sorted(expected - actual)
            self.assertEqual(
                missing,
                [],
                f"Overlaid day style {style_name} lost AOSP attributes: {missing}",
            )

        for style_name in sorted(set(rro_day) | set(rro_night)):
            expected = set(_resolve_style_attrs(aosp_night, style_name))
            actual = set(_resolve_style_attrs(merged_night, style_name))
            missing = sorted(expected - actual)
            self.assertEqual(
                missing,
                [],
                f"Overlaid night style {style_name} lost AOSP attributes: {missing}",
            )

        # Verify critical dark-mode & Settings/SystemUI theme attributes resolve after overlay.
        self.assertEqual(
            _resolve_style_attrs(merged_day, "Theme.DeviceDefault").get("isLightTheme"),
            "false",
        )
        self.assertEqual(
            _resolve_style_attrs(merged_day, "Theme.DeviceDefault.Dialog.Alert").get("isLightTheme"),
            "false",
        )
        for critical_theme in ("Theme.DeviceDefault.Settings", "Theme.DeviceDefault.SystemUI"):
            for config_name, style_map in (("day", merged_day), ("night", merged_night)):
                attrs = _resolve_style_attrs(style_map, critical_theme)
                for req in (
                    "colorAccentPrimary",
                    "colorSurface",
                    "colorSecondary",
                    "colorControlNormal",
                    "toolbarStyle",
                    "buttonBarButtonStyle",
                    "progressBarCornerRadius",
                ):
                    self.assertIn(
                        req,
                        attrs,
                        f"{critical_theme} ({config_name}) missing required attribute {req}",
                    )

    def test_no_overlay_resource_shadowed_by_aosp_night(self) -> None:
        aosp_night = set(_collect_resources(FRAMEWORK_TARGET_RES, ("values-night",)))
        rro_day = set(_collect_resources(FRAMEWORK_RRO / "res", ("values",)))
        rro_night = set(_collect_resources(FRAMEWORK_RRO / "res", ("values-night",)))
        shadowed = sorted((rro_day & aosp_night) - rro_night)
        self.assertEqual(
            shadowed,
            [],
            "VibeOSFrameworkRes values/ resources shadowed by AOSP values-night/ "
            f"without a matching values-night/ override: {shadowed}",
        )

    def test_schema_matches_aosp_framework_res(self) -> None:
        target = _collect_resources(FRAMEWORK_TARGET_RES, ("values", "values-night"))
        overlay = _collect_resources(FRAMEWORK_RRO / "res", ("values", "values-night"))
        self.assertTrue(overlay, "VibeOSFrameworkRes has no resources")
        missing = sorted(key for key in overlay if key not in target)
        self.assertEqual(
            missing,
            [],
            f"VibeOSFrameworkRes declares keys missing from frameworks/base/core/res/res/: {missing}",
        )

    def test_no_collision_with_macan_hardware_overlays(self) -> None:
        vibe_keys = set(_collect_resources(FRAMEWORK_RRO / "res", ("values", "values-night")))

        # Explicit guard for critical macan hardware keys.
        for protected_key in (
            ("integer-array", "config_udfps_sensor_props"),
            ("string", "config_mainBuiltInDisplayCutout"),
            ("dimen", "rounded_corner_radius"),
        ):
            self.assertNotIn(protected_key, vibe_keys)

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
            overlap = sorted(vibe_keys & macan_keys)
            self.assertEqual(
                overlap,
                [],
                f"VibeOSFrameworkRes collides with {macan_res}: {overlap}",
            )


    def test_default_wallpaper_overlay_is_v5_black_png(self) -> None:
        """Every default_wallpaper.png in VibeOSFrameworkRes decodes to pure v5 Black #000000."""
        expected_rgb = (0x00, 0x00, 0x00)
        for qualifier in ("drawable-nodpi", "drawable-sw600dp-nodpi", "drawable-sw720dp-nodpi"):
            png_path = FRAMEWORK_RRO / "res" / qualifier / "default_wallpaper.png"
            self.assertTrue(png_path.is_file(), f"Missing {png_path}")
            data = png_path.read_bytes()
            self.assertLessEqual(
                len(data),
                1024,
                f"{png_path} should be a compact solid-color PNG, got {len(data)} bytes",
            )
            self.assertEqual(data[:8], b"\x89PNG\r\n\x1a\n", f"Invalid PNG header in {png_path}")

            pos = 8
            width = height = bit_depth = color_type = None
            idat_chunks: list[bytes] = []
            while pos < len(data):
                length = struct.unpack(">I", data[pos : pos + 4])[0]
                chunk_type = data[pos + 4 : pos + 8]
                chunk_data = data[pos + 8 : pos + 8 + length]
                chunk_crc = struct.unpack(">I", data[pos + 8 + length : pos + 12 + length])[0]
                self.assertEqual(
                    zlib.crc32(chunk_type + chunk_data) & 0xFFFFFFFF,
                    chunk_crc,
                    f"CRC mismatch in {png_path} chunk {chunk_type!r}",
                )
                pos += 12 + length
                if chunk_type == b"IHDR":
                    width, height, bit_depth, color_type, comp, filt, interlace = struct.unpack(
                        ">IIBBBBB", chunk_data
                    )
                    self.assertEqual(comp, 0)
                    self.assertEqual(filt, 0)
                    self.assertEqual(interlace, 0)
                elif chunk_type == b"IDAT":
                    idat_chunks.append(chunk_data)
                elif chunk_type == b"IEND":
                    break

            self.assertIsNotNone(width)
            self.assertIsNotNone(height)
            assert width is not None and height is not None
            self.assertGreaterEqual(width, 1)
            self.assertGreaterEqual(height, 1)
            self.assertEqual(bit_depth, 8)
            self.assertIn(color_type, (2, 6), f"Expected RGB/RGBA PNG in {png_path}, got type {color_type}")
            channels = 3 if color_type == 2 else 4
            raw = zlib.decompress(b"".join(idat_chunks))
            stride = 1 + width * channels
            self.assertEqual(len(raw), height * stride)
            for y in range(height):
                row_start = y * stride
                self.assertEqual(raw[row_start], 0, f"Expected PNG filter 0 on row {y} in {png_path}")
                for x in range(width):
                    px = row_start + 1 + x * channels
                    rgb = (raw[px], raw[px + 1], raw[px + 2])
                    self.assertEqual(
                        rgb,
                        expected_rgb,
                        f"Pixel ({x},{y}) in {png_path} is {rgb}, expected {expected_rgb} (#000000)",
                    )
                    if channels == 4:
                        self.assertEqual(raw[px + 3], 0xFF)


if __name__ == "__main__":
    unittest.main()

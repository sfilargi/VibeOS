# SPDX-License-Identifier: Apache-2.0
"""Host regression guard: keep every VibeOS-drawn system surface dark in MODE_NIGHT_NO.

VibeOS keeps Android in MODE_NIGHT_NO (config_defaultNightMode = 1) with palette 4A
(Warm Cream Paper) in framework-res system_*_light named roles so third-party apps
keep light themes and M3 Snackbars are readable. This test fails if any SystemUI,
framework DeviceDefault system/dialog theme, or shipped system app starts reading
the light palette without a VibeOS dark binding.
"""

from __future__ import annotations

import pathlib
import re
import unittest
import xml.etree.ElementTree as ET


VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
TREE_ROOT = VIBEOS_ROOT.parents[1]
OVERLAYS_ROOT = VIBEOS_ROOT / "ui" / "overlays"

FRAMEWORK_RRO = OVERLAYS_ROOT / "framework-res"
SYSUI_RRO = OVERLAYS_ROOT / "systemui-res"
SETTINGS_RRO = OVERLAYS_ROOT / "settings-res"
PERM_RRO = OVERLAYS_ROOT / "permission-res"
PRIVATESPACE_RRO = OVERLAYS_ROOT / "privatespace-res"
SETTINGS_INTEL_RRO = OVERLAYS_ROOT / "settingsintelligence-res"
OPENEUICC_RRO = OVERLAYS_ROOT / "openeuicc-res"

FRAMEWORK_RES = TREE_ROOT / "frameworks/base/core/res/res"
SYSUI_ROOT = TREE_ROOT / "frameworks/base/packages/SystemUI"
SYSUI_RES = SYSUI_ROOT / "res"
SETTINGSLIB_THEME_RES = TREE_ROOT / "frameworks/base/packages/SettingsLib/SettingsTheme/res"

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
SYSTEM_LIGHT_RE = re.compile(r"system_[a-z0-9_]+_light\b")
MATERIAL_COLOR_RE = re.compile(r"@color/(materialColor[A-Z]\w*)")


def _parse_colors(xml_path: pathlib.Path) -> dict[str, str]:
    root = ET.parse(xml_path).getroot()
    return {
        child.attrib["name"]: (child.text or "").strip()
        for child in root
        if child.tag == "color" and "name" in child.attrib
    }


def _parse_styles(xml_path: pathlib.Path) -> dict[str, tuple[str | None, dict[str, str]]]:
    root = ET.parse(xml_path).getroot()
    out: dict[str, tuple[str | None, dict[str, str]]] = {}
    for child in root:
        if child.tag != "style" or "name" not in child.attrib:
            continue
        items = {
            item.attrib["name"]: (item.text or "").strip()
            for item in child
            if item.tag == "item" and "name" in item.attrib
        }
        out[child.attrib["name"]] = (child.attrib.get("parent"), items)
    return out


def _rel_luminance(hex_argb: str) -> float:
    rgb = int(hex_argb.lstrip("#")[-6:], 16)
    chans = [((rgb >> shift) & 0xFF) / 255.0 for shift in (16, 8, 0)]
    lin = [c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4 for c in chans]
    return 0.2126 * lin[0] + 0.7152 * lin[1] + 0.0722 * lin[2]


def _contrast_ratio(hex_a: str, hex_b: str) -> float:
    la = _rel_luminance(hex_a)
    lb = _rel_luminance(hex_b)
    hi, lo = max(la, lb), min(la, lb)
    return (hi + 0.05) / (lo + 0.05)


class VibeLightDarkIsolationHostTest(unittest.TestCase):
    def test_systemui_compose_dark_bindings(self) -> None:
        platform_theme = (
            SYSUI_ROOT / "compose/core/src/com/android/compose/theme/PlatformTheme.kt"
        ).read_text(encoding="utf-8")
        self.assertIn("isDarkTheme: Boolean = isSystemInDarkTheme() || isVibeDarkTheme()", platform_theme)
        self.assertIn("AndroidColorScheme(if (isDarkTheme) toNightContext(context) else context)", platform_theme)
        self.assertIn('VIBE_UI_GATE_PROPERTY = "ro.vibeos.ui.vibe"', platform_theme)
        self.assertIn('VIBE_KILL_SWITCH_PROPERTY = "persist.vibeos.vibe.systemui"', platform_theme)

        # Every non-test Kotlin file in SystemUI calling dynamicLightColorScheme must be
        # explicitly allowlisted and guarded by a VibeOS dark-theme check.
        allowed_dynamic_light = {
            "compose/core/src/com/android/compose/theme/PlatformTheme.kt": "isVibeDarkTheme()",
            "src/com/android/systemui/personalcontext/attribution/AttributionDialogComposable.kt": "VibeUiConfig.isEnabled(",
        }
        found_dynamic_light: dict[str, str] = {}
        for kt_path in sorted(SYSUI_ROOT.rglob("*.kt")):
            parts = set(kt_path.parts)
            if parts & {"tests", "test", "multivalentTests", "tests-staled"} or "Test" in kt_path.name:
                continue
            text = kt_path.read_text(encoding="utf-8", errors="replace")
            if "dynamicLightColorScheme(" in text:
                rel = str(kt_path.relative_to(SYSUI_ROOT))
                found_dynamic_light[rel] = text

        self.assertEqual(
            sorted(found_dynamic_light.keys()),
            sorted(allowed_dynamic_light.keys()),
            f"Unexpected SystemUI dynamicLightColorScheme() consumer(s): {sorted(found_dynamic_light.keys())}",
        )
        for rel, required_guard in allowed_dynamic_light.items():
            self.assertIn(
                required_guard,
                found_dynamic_light[rel],
                f"{rel} calls dynamicLightColorScheme() without {required_guard}",
            )

        # Every PlatformTheme(...) caller passing an explicit isDarkTheme must not pass raw
        # isSystemInDarkTheme() without a VibeUiConfig guard.
        for kt_path in sorted(SYSUI_ROOT.rglob("*.kt")):
            parts = set(kt_path.parts)
            if parts & {"tests", "test", "multivalentTests", "tests-staled"} or "Test" in kt_path.name:
                continue
            text = kt_path.read_text(encoding="utf-8", errors="replace")
            for m in re.finditer(r"PlatformTheme\s*\([^)]*isDarkTheme\s*=[^)]*\)", text, re.S):
                snippet = m.group(0)
                if "isSystemInDarkTheme()" in snippet:
                    self.assertIn(
                        "VibeUiConfig.isEnabled",
                        snippet,
                        f"{kt_path.relative_to(SYSUI_ROOT)} overrides PlatformTheme isDarkTheme "
                        f"with raw isSystemInDarkTheme(): {snippet}",
                    )

        # Direct Compose dark checks in SystemUI dialogs/illustrations must check VibeUiConfig.
        for rel in (
            "src/com/android/systemui/media/dialog/ui/composable/MediaOutputTheme.kt",
            "src/com/android/systemui/util/ui/compose/LottieColorUtils.kt",
            "src/com/android/systemui/screencapture/record/smallscreen/ui/compose/RecordDetailsAppSelector.kt",
        ):
            text = (SYSUI_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn("VibeUiConfig.isEnabled(", text, f"{rel} missing VibeUiConfig dark check")

    def test_notification_inline_reply_and_surfaces_use_night_context(self) -> None:
        ncv = (
            SYSUI_ROOT
            / "src/com/android/systemui/statusbar/notification/row/NotificationContentView.java"
        ).read_text(encoding="utf-8")
        m = re.search(r"RemoteInputView\.inflate\s*\(([^;]+)\);", ncv, re.S)
        self.assertIsNotNone(m, "RemoteInputView.inflate() call not found in NotificationContentView.java")
        assert m is not None
        self.assertIn(
            "VibeNotificationDarkMode.nightContextIfRams(mContext)",
            re.sub(r"\s+", "", m.group(1)),
            "RemoteInputView.inflate() must wrap mContext with VibeNotificationDarkMode.nightContextIfRams()",
        )

    def test_systemui_xml_light_resources_and_themes_have_dark_overlay_bindings(self) -> None:
        # 1. Every system_*_light color in SystemUI/res/values/colors.xml must be overlaid in
        #    VibeOSSystemUIRes (except shade_scrim_background_dark -> system_under_surface_light
        #    which is #FF000000 in both light and dark).
        sysui_colors = _parse_colors(SYSUI_RES / "values" / "colors.xml")
        rro_day_colors = _parse_colors(SYSUI_RRO / "res" / "values" / "colors.xml")
        rro_night_colors = _parse_colors(SYSUI_RRO / "res" / "values-night" / "colors.xml")
        rro_v34_colors = _parse_colors(SYSUI_RRO / "res" / "values-v34" / "colors.xml")
        rro_night_v34_colors = _parse_colors(SYSUI_RRO / "res" / "values-night-v34" / "colors.xml")
        fw_colors = _parse_colors(FRAMEWORK_RRO / "res" / "values" / "colors.xml")

        unoverlaid_light: list[str] = []
        for name, val in sysui_colors.items():
            m = SYSTEM_LIGHT_RE.search(val)
            if not m:
                continue
            token = m.group(0)
            if name in rro_day_colors:
                self.assertNotRegex(
                    rro_day_colors[name],
                    SYSTEM_LIGHT_RE,
                    f"VibeOSSystemUIRes {name} still points to a *_light token",
                )
            elif fw_colors.get(token) == "#FF000000":
                continue
            else:
                unoverlaid_light.append(f"{name}={val}")
        self.assertEqual(
            unoverlaid_light,
            [],
            f"SystemUI colors reading system_*_light without VibeOSSystemUIRes dark override: {unoverlaid_light}",
        )

        # 2. Every drawable in SystemUI/res/drawable/ referencing system_*_light must have a
        #    dark override in VibeOSSystemUIRes/res/drawable/.
        for drawable in sorted((SYSUI_RES / "drawable").glob("*.xml")):
            txt = drawable.read_text(encoding="utf-8", errors="replace")
            if SYSTEM_LIGHT_RE.search(txt):
                override = SYSUI_RRO / "res" / "drawable" / drawable.name
                self.assertTrue(
                    override.is_file(),
                    f"SystemUI drawable/{drawable.name} references system_*_light without VibeOSSystemUIRes override",
                )
                self.assertNotRegex(
                    override.read_text(encoding="utf-8"),
                    SYSTEM_LIGHT_RE,
                    f"VibeOSSystemUIRes drawable/{drawable.name} must not reference system_*_light",
                )

        # 3. Every materialColor* and customColor* symbol must be bound to *_dark in both
        #    values/ and values-night/ of VibeOSSystemUIRes.
        syms_root = ET.parse(FRAMEWORK_RES / "values" / "symbols.xml").getroot()
        expected_dyn = sorted(
            el.attrib["name"]
            for el in syms_root
            if el.tag == "java-symbol"
            and el.attrib.get("type") == "color"
            and el.attrib["name"].startswith(("materialColor", "customColor"))
        )
        for name in expected_dyn:
            for label, cmap in (("values", rro_day_colors), ("values-night", rro_night_colors)):
                self.assertIn(name, cmap, f"VibeOSSystemUIRes {label}/colors.xml missing {name}")
                self.assertTrue(
                    cmap[name].endswith("_dark"),
                    f"VibeOSSystemUIRes {label}/colors.xml {name}={cmap[name]} must bind to system_*_dark",
                )

        # 4. SystemUI values-v34 and values-night-v34 must bind SettingsLib and M3 dynamic light
        #    roles to *_dark.
        st_v34 = _parse_colors(SETTINGSLIB_THEME_RES / "values-v34" / "colors.xml")
        st_material = sorted(k for k in st_v34 if k.startswith("settingslib_materialColor"))
        self.assertTrue(st_material)
        self.assertEqual(rro_v34_colors, rro_night_v34_colors)
        for name in st_material:
            self.assertIn(name, rro_v34_colors, f"VibeOSSystemUIRes values-v34 missing {name}")
            self.assertTrue(rro_v34_colors[name].endswith("_dark"))
        for key, val in rro_v34_colors.items():
            if key.startswith("m3_sys_color_dynamic_light_"):
                self.assertTrue(val.endswith("_dark"), f"VibeOSSystemUIRes values-v34 {key}={val} not dark")

        # 5. Any SystemUI Theme.* in values/styles.xml parenting Theme.DeviceDefault.Light*
        #    (except intentional Theme.SystemUI.LightWallpaper) must be overlaid to a dark parent.
        sysui_styles = _parse_styles(SYSUI_RES / "values" / "styles.xml")
        rro_day_styles = _parse_styles(SYSUI_RRO / "res" / "values" / "styles.xml")
        rro_night_styles = _parse_styles(SYSUI_RRO / "res" / "values-night" / "styles.xml")
        for style_name, (parent, _) in sysui_styles.items():
            if not style_name.startswith("Theme.") or not parent:
                continue
            if "Theme.DeviceDefault.Light" in parent:
                self.assertIn(
                    style_name,
                    rro_day_styles,
                    f"SystemUI {style_name} (parent={parent}) must be overlaid dark in VibeOSSystemUIRes",
                )
                ov_parent = rro_day_styles[style_name][0] or ""
                self.assertNotIn("Light", ov_parent, f"VibeOSSystemUIRes {style_name} still has Light parent")
                self.assertIn(style_name, rro_night_styles)

        # post_recording_light_toolbar must be false in both values/ and values-night/.
        day_bools = {
            c.attrib["name"]: (c.text or "").strip()
            for c in ET.parse(SYSUI_RRO / "res" / "values" / "bools.xml").getroot()
            if c.tag == "bool"
        }
        self.assertEqual(day_bools.get("post_recording_light_toolbar"), "false")

    def test_framework_devicedefault_system_and_dialog_themes_bound_dark(self) -> None:
        fw_themes = _parse_styles(FRAMEWORK_RES / "values" / "themes_device_defaults.xml")
        rro_day_themes = _parse_styles(FRAMEWORK_RRO / "res" / "values" / "themes.xml")

        # System/Settings/SystemUI/UserSwitching/Autofill DeviceDefault themes must never
        # resolve system_*_light (except *Inverse attributes) or materialColorOutline.
        guarded_prefixes = (
            "Theme.DeviceDefault.SystemUI",
            "Theme.DeviceDefault.Settings",
            "Theme.DeviceDefault.System",
            "Theme.DeviceDefault.Light.Dialog.Alert",
            "Theme.DeviceDefault.AutofillDialogExpressiveButton",
            "Theme.DeviceDefault.AutofillHalfScreenDialogButton",
        )
        for name, (parent, items) in fw_themes.items():
            if not name.startswith(guarded_prefixes):
                continue
            if name == "Theme.DeviceDefault.Settings.Dark.NoActionBar":
                continue
            reads_light = (parent is not None and "Light" in parent) or any(
                (SYSTEM_LIGHT_RE.search(v) and "Inverse" not in k) or "materialColorOutline" in v
                for k, v in items.items()
            )
            if not reads_light:
                continue
            self.assertIn(
                name,
                rro_day_themes,
                f"Framework theme {name} reads light palette without VibeOSFrameworkRes dark overlay",
            )
            ov_parent, ov_items = rro_day_themes[name]
            self.assertNotIn("Light", ov_parent or "", f"VibeOSFrameworkRes {name} still has Light parent")
            for k, v in ov_items.items():
                if "Inverse" in k:
                    continue
                self.assertNotRegex(v, SYSTEM_LIGHT_RE, f"VibeOSFrameworkRes {name}.{k}={v} reads *_light")
                self.assertNotIn("materialColorOutline", v, f"VibeOSFrameworkRes {name}.{k}={v} reads materialColorOutline")

        # Framework drawable media_route_chip_background.xml must be overlaid dark.
        chip_ov = FRAMEWORK_RRO / "res" / "drawable" / "media_route_chip_background.xml"
        self.assertTrue(chip_ov.is_file())
        self.assertNotRegex(chip_ov.read_text(encoding="utf-8"), SYSTEM_LIGHT_RE)

    def test_shipped_system_apps_v34_and_dynamiccolors_dark_bindings(self) -> None:
        st_v34 = _parse_colors(SETTINGSLIB_THEME_RES / "values-v34" / "colors.xml")
        st_material = sorted(k for k in st_v34 if k.startswith("settingslib_materialColor"))

        # Every shipped app linking SettingsLibSettingsTheme must override settingslib_materialColor*
        # in values-v34/ (otherwise SettingsTheme/res/values-v34/colors.xml shadows values/ on API 34+).
        v34_targets = {
            "VibeOSSettingsRes": SETTINGS_RRO / "res" / "values-v34" / "colors.xml",
            "VibeOSPermissionRes": PERM_RRO / "res" / "values-v34" / "colors.xml",
            "CellBroadcastReceiver": TREE_ROOT / "packages/apps/CellBroadcastReceiver/res/values-v34/colors.xml",
            "EmergencyInfo": TREE_ROOT / "packages/apps/EmergencyInfo/res/values-v34/colors.xml",
            "HealthFitness": TREE_ROOT / "packages/modules/HealthFitness/apk/res/values-v34/colors.xml",
        }
        for label, xml_path in v34_targets.items():
            self.assertTrue(xml_path.is_file(), f"{label} missing values-v34/colors.xml")
            cmap = _parse_colors(xml_path)
            for name in st_material:
                self.assertIn(name, cmap, f"{label} values-v34/colors.xml missing {name}")
                self.assertNotRegex(cmap[name], SYSTEM_LIGHT_RE, f"{label} {name} reads *_light")

        # PermissionController res/values-v34/colors.xml must not read system_*_light.
        pc_v34 = (TREE_ROOT / "packages/modules/Permission/PermissionController/res/values-v34/colors.xml").read_text(
            encoding="utf-8"
        )
        self.assertNotRegex(pc_v34, SYSTEM_LIGHT_RE, "PermissionController values-v34/colors.xml reads system_*_light")

        # VibeOSOpenEuiccRes must mirror m3_sys_color_dynamic_light_* in values-v34 & values-night-v34.
        for sub in ("values-v34", "values-night-v34"):
            oe_path = OPENEUICC_RRO / "res" / sub / "colors.xml"
            self.assertTrue(oe_path.is_file(), f"VibeOSOpenEuiccRes missing {sub}/colors.xml")
            oe_colors = _parse_colors(oe_path)
            self.assertEqual(oe_colors.get("m3_sys_color_dynamic_light_surface"), "#FF000000")
            self.assertEqual(oe_colors.get("m3_sys_color_dynamic_light_on_surface"), "#FFF4ECDB")

        # VibeOSPrivateSpaceRes and VibeOSSettingsIntelligenceRes must be wired in vibe.mk and
        # bind every materialColor* referenced by their target app to system_*_dark.
        vibe_mk = (VIBEOS_ROOT / "ui" / "vibe.mk").read_text(encoding="utf-8")
        app_overlay_pairs = (
            ("VibeOSPrivateSpaceRes", PRIVATESPACE_RRO, TREE_ROOT / "packages/apps/PrivateSpace/res"),
            ("VibeOSSettingsIntelligenceRes", SETTINGS_INTEL_RRO, TREE_ROOT / "packages/apps/SettingsIntelligence/res"),
        )
        for mod_name, rro_dir, target_res in app_overlay_pairs:
            self.assertIn(mod_name, vibe_mk, f"{mod_name} must be wired in vendor/vibeos/ui/vibe.mk")
            day_c = _parse_colors(rro_dir / "res" / "values" / "colors.xml")
            night_c = _parse_colors(rro_dir / "res" / "values-night" / "colors.xml")
            self.assertEqual(day_c, night_c, f"{mod_name} day/night mismatch")
            referenced: set[str] = set()
            for xml in target_res.rglob("*.xml"):
                referenced.update(MATERIAL_COLOR_RE.findall(xml.read_text(encoding="utf-8", errors="replace")))
            self.assertTrue(referenced)
            for token in sorted(referenced):
                self.assertIn(token, day_c, f"{mod_name} missing dark binding for {token}")
                self.assertTrue(day_c[token].endswith("_dark"), f"{mod_name} {token}={day_c[token]} not *_dark")

        # PrintSpooler must not reference light materialColor* tokens.
        ps_res = TREE_ROOT / "frameworks/base/packages/PrintSpooler/res"
        for xml in sorted(ps_res.rglob("*.xml")):
            refs = MATERIAL_COLOR_RE.findall(xml.read_text(encoding="utf-8", errors="replace"))
            self.assertEqual(refs, [], f"PrintSpooler {xml.relative_to(ps_res)} still reads {refs}")

        # VibeOS first-party code must never read system_*_light or dynamicLightColorScheme.
        for own_dir in (VIBEOS_ROOT / "apps", VIBEOS_ROOT / "ui/design", VIBEOS_ROOT / "ui/systemui"):
            for src in sorted(own_dir.rglob("*.kt")):
                if "test" in {p.lower() for p in src.parts} or "Test" in src.name:
                    continue
                # Downloaded reference sources (apps/*/ref/src, gitignored) are other projects' code, not ours.
                if "/ref/src/" in src.as_posix():
                    continue
                txt = src.read_text(encoding="utf-8", errors="replace")
                self.assertNotIn("dynamicLightColorScheme", txt, f"{src} calls dynamicLightColorScheme")
                self.assertNotRegex(txt, SYSTEM_LIGHT_RE, f"{src} reads system_*_light")

    def test_4a_snackbar_and_light_palette_wcag_contrast(self) -> None:
        c = _parse_colors(FRAMEWORK_RRO / "res" / "values" / "colors.xml")
        # Compose M3 API 34+ dark Snackbar reads system_surface_light (container),
        # system_on_surface_light (text), and system_primary_light (action).
        self.assertGreaterEqual(_contrast_ratio(c["system_surface_light"], c["system_surface_dark"]), 15.0)
        self.assertGreaterEqual(_contrast_ratio(c["system_on_surface_light"], c["system_surface_light"]), 7.0)
        self.assertGreaterEqual(_contrast_ratio(c["system_primary_light"], c["system_surface_light"]), 4.5)

        # Light theme core WCAG AA pairs.
        pairs = (
            ("system_on_surface_light", "system_surface_light", 7.0),
            ("system_on_surface_variant_light", "system_surface_light", 4.5),
            ("system_on_primary_light", "system_primary_light", 4.5),
            ("system_on_secondary_light", "system_secondary_light", 4.5),
            ("system_on_error_light", "system_error_light", 4.5),
            ("system_error_light", "system_surface_light", 4.5),
            ("system_inverse_on_surface_light", "system_inverse_surface_light", 7.0),
            ("system_inverse_primary_light", "system_inverse_surface_light", 4.5),
        )
        for fg, bg, min_ratio in pairs:
            ratio = _contrast_ratio(c[fg], c[bg])
            self.assertGreaterEqual(
                ratio,
                min_ratio,
                f"4A contrast too low for {fg} ({c[fg]}) on {bg} ({c[bg]}): {ratio:.2f}:1 < {min_ratio}:1",
            )


if __name__ == "__main__":
    unittest.main()

# SPDX-License-Identifier: Apache-2.0
"""Host tests verifying every user-visible VibeOS app declares a valid v5 adaptive icon."""
import os
import re
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
APPS_DIR = os.path.join(TOP, "vendor/vibeos/apps")
DESIGN_RES_DIR = os.path.join(TOP, "vendor/vibeos/ui/design/res")
VIBE_ICONS_KT = os.path.join(
    TOP, "vendor/vibeos/ui/design/src/com/vibeos/ui/icons/VibeIcons.kt"
)

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

# Headless packages with no UI (no activities, no IME service) and no user-facing
# runtime permissions. Everything else under vendor/vibeos/apps/* must declare an icon.
HEADLESS_EXEMPT_APPS = frozenset({"Preinstall"})

# Expected VibeIcons.<Name> glyph per user-visible app (matches VibeLauncherIcons.kt
# where mapped, or the closest v5 icon from design/ICONS.md).
EXPECTED_APP_GLYPHS = {
    "AppStore": "Download",
    "Calculator": "Calculator",
    "Calendar": "Calendar",
    "Camera": "Camera",
    "Clock": "AlarmClock",
    "Files": "Folder",
    "Keyboard": "Type",
    "Launcher": "Grid",
    "Listen": "Music",
    "Mail": "Mail",
    "Maps": "MapPin",
    "Messages": "Message",
    "NetworkLocation": "MapPin",
    "Notes": "Pen",
    "People": "User",
    "Phone": "Phone",
    "Photos": "Image",
    "Settings": "Sliders",
    "Setup": "Gear",
    "Updater": "Refresh",
    "VibePass": "Key",
}


def _find_resource_xml(app_dir, res_ref):
    """Resolve @type/name to an XML file inside app_dir/res or design/res."""
    m = re.fullmatch(r"@(mipmap|drawable)/([a-z0-9_]+)", res_ref or "")
    if not m:
        return None
    res_type, res_name = m.group(1), m.group(2)
    filename = f"{res_name}.xml"
    for base in (os.path.join(app_dir, "res"), DESIGN_RES_DIR):
        if not os.path.isdir(base):
            continue
        for entry in sorted(os.listdir(base)):
            if entry == res_type or entry.startswith(f"{res_type}-"):
                candidate = os.path.join(base, entry, filename)
                if os.path.isfile(candidate):
                    return candidate
    return None


def _extract_vibe_icon_paths(icon_name):
    """Return list of pathData strings from VibeIcons.kt for icon_name."""
    with open(VIBE_ICONS_KT, encoding="utf-8") as f:
        lines = f.readlines()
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


def _is_user_visible_manifest(root):
    """AOSP rule: any package with an Activity or user-facing service (e.g. IME)."""
    app = root.find("application")
    if app is None:
        return False
    if app.findall("activity") or app.findall("activity-alias"):
        return True
    for svc in app.findall("service"):
        for flt in svc.findall("intent-filter"):
            for act in flt.findall("action"):
                if act.attrib.get(f"{ANDROID_NS}name") == "android.view.InputMethod":
                    return True
    return False


class VibeOSAppIconsHostTests(unittest.TestCase):
    def test_every_user_visible_app_declares_valid_adaptive_icon(self):
        discovered = sorted(
            d for d in os.listdir(APPS_DIR)
            if os.path.isdir(os.path.join(APPS_DIR, d))
            and os.path.isfile(os.path.join(APPS_DIR, d, "AndroidManifest.xml"))
        )
        self.assertTrue(discovered, "No apps found under vendor/vibeos/apps")

        checked = []
        for app_name in discovered:
            app_dir = os.path.join(APPS_DIR, app_name)
            manifest_path = os.path.join(app_dir, "AndroidManifest.xml")
            root = ET.parse(manifest_path).getroot()
            user_visible = _is_user_visible_manifest(root)

            if app_name in HEADLESS_EXEMPT_APPS:
                self.assertFalse(
                    user_visible,
                    f"{app_name} is marked headless-exempt but declares UI components",
                )
                continue

            self.assertTrue(
                user_visible,
                f"{app_name} has no UI components; add to HEADLESS_EXEMPT_APPS or add UI",
            )
            checked.append(app_name)

            app_el = root.find("application")
            self.assertIsNotNone(app_el, f"{app_name}: missing <application>")

            icon_ref = app_el.attrib.get(f"{ANDROID_NS}icon")
            round_icon_ref = app_el.attrib.get(f"{ANDROID_NS}roundIcon")
            self.assertTrue(
                icon_ref,
                f"{app_name}/AndroidManifest.xml missing android:icon",
            )
            self.assertEqual(
                round_icon_ref,
                icon_ref,
                f"{app_name}/AndroidManifest.xml android:roundIcon should match android:icon",
            )

            icon_xml_path = _find_resource_xml(app_dir, icon_ref)
            self.assertIsNotNone(
                icon_xml_path,
                f"{app_name}: icon resource {icon_ref} not found under {app_dir}/res",
            )

            icon_root = ET.parse(icon_xml_path).getroot()
            self.assertEqual(
                icon_root.tag,
                "adaptive-icon",
                f"{app_name}: {icon_xml_path} must be an <adaptive-icon>",
            )

            bg = icon_root.find("background")
            fg = icon_root.find("foreground")
            mono = icon_root.find("monochrome")
            self.assertIsNotNone(bg, f"{app_name}: missing <background>")
            self.assertIsNotNone(fg, f"{app_name}: missing <foreground>")
            self.assertIsNotNone(mono, f"{app_name}: missing <monochrome>")

            self.assertEqual(
                bg.attrib.get(f"{ANDROID_NS}drawable"),
                "@color/vibe_black",
                f"{app_name}: adaptive icon background must be @color/vibe_black",
            )

            fg_ref = fg.attrib.get(f"{ANDROID_NS}drawable")
            mono_ref = mono.attrib.get(f"{ANDROID_NS}drawable")
            self.assertEqual(
                mono_ref,
                fg_ref,
                f"{app_name}: <monochrome> should reference the same foreground glyph",
            )

            fg_xml_path = _find_resource_xml(app_dir, fg_ref)
            self.assertIsNotNone(
                fg_xml_path,
                f"{app_name}: foreground resource {fg_ref} not found",
            )
            fg_root = ET.parse(fg_xml_path).getroot()
            self.assertEqual(fg_root.tag, "vector", f"{app_name}: foreground must be <vector>")
            self.assertEqual(fg_root.attrib.get(f"{ANDROID_NS}width"), "108dp")
            self.assertEqual(fg_root.attrib.get(f"{ANDROID_NS}height"), "108dp")
            self.assertEqual(fg_root.attrib.get(f"{ANDROID_NS}viewportWidth"), "108")
            self.assertEqual(fg_root.attrib.get(f"{ANDROID_NS}viewportHeight"), "108")

            paths = fg_root.findall(".//path")
            self.assertTrue(paths, f"{app_name}: foreground vector has no <path> elements")
            for p in paths:
                self.assertEqual(p.attrib.get(f"{ANDROID_NS}strokeColor"), "@color/vibe_cream")
                self.assertEqual(p.attrib.get(f"{ANDROID_NS}strokeWidth"), "1.5")
                self.assertEqual(p.attrib.get(f"{ANDROID_NS}strokeLineCap"), "round")
                self.assertEqual(p.attrib.get(f"{ANDROID_NS}strokeLineJoin"), "round")

            expected_glyph = EXPECTED_APP_GLYPHS.get(app_name)
            self.assertIsNotNone(
                expected_glyph,
                f"{app_name}: add expected VibeIcons glyph to EXPECTED_APP_GLYPHS",
            )
            expected_paths = _extract_vibe_icon_paths(expected_glyph)
            actual_paths = [p.attrib.get(f"{ANDROID_NS}pathData") for p in paths]
            self.assertEqual(
                actual_paths,
                expected_paths,
                f"{app_name}: pathData mismatch against VibeIcons.{expected_glyph}",
            )

        self.assertEqual(set(checked), set(EXPECTED_APP_GLYPHS.keys()))


if __name__ == "__main__":
    unittest.main()

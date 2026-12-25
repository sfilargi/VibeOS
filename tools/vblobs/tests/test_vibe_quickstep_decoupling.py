# SPDX-License-Identifier: Apache-2.0
"""Host verification tests for unified VibeLauncher QuickStep & Launcher3 removal."""

from __future__ import annotations

import pathlib
import re
import unittest
import xml.etree.ElementTree as ET


VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
TREE_ROOT = VIBEOS_ROOT.parents[1]

LAUNCHER3_DIR = TREE_ROOT / "packages" / "apps" / "Launcher3"
SETTINGS_MANIFEST = TREE_ROOT / "packages" / "apps" / "Settings" / "AndroidManifest.xml"
VIBE_LAUNCHER_DIR = VIBEOS_ROOT / "apps" / "Launcher"
VIBE_LAUNCHER_MANIFEST = VIBE_LAUNCHER_DIR / "AndroidManifest.xml"
VIBE_LAUNCHER_BP = VIBE_LAUNCHER_DIR / "Android.bp"
FRAMEWORK_RRO_CONFIG = (
    VIBEOS_ROOT / "ui" / "overlays" / "framework-res" / "res" / "values" / "config.xml"
)
LAUNCHER3_RRO = VIBEOS_ROOT / "ui" / "overlays" / "launcher3-res"
LAUNCHER3_PATCH_DIR = VIBEOS_ROOT / "patches" / "packages" / "apps" / "Launcher3"
VIBE_MK = VIBEOS_ROOT / "ui" / "vibe.mk"
CONFIG_BP = VIBEOS_ROOT / "config" / "Android.bp"
REMOVED_APPS_TXT = VIBEOS_ROOT / "config" / "removed-apps.txt"
COMMON_MK = VIBEOS_ROOT / "config" / "common.mk"

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


def _find_home_filter_priority(manifest_path: pathlib.Path, activity_suffix: str) -> int:
    """Return the android:priority of the MAIN+HOME+DEFAULT filter on matching activity."""
    root = ET.parse(manifest_path).getroot()
    app = root.find("application")
    assert app is not None, f"Missing <application> in {manifest_path}"
    for activity in app.findall("activity"):
        name = activity.attrib.get(ANDROID_NS + "name", "")
        if not name.endswith(activity_suffix):
            continue
        for intent_filter in activity.findall("intent-filter"):
            actions = {el.attrib.get(ANDROID_NS + "name") for el in intent_filter.findall("action")}
            categories = {el.attrib.get(ANDROID_NS + "name") for el in intent_filter.findall("category")}
            if (
                "android.intent.action.MAIN" in actions
                and "android.intent.category.HOME" in categories
                and "android.intent.category.DEFAULT" in categories
            ):
                return int(intent_filter.attrib.get(ANDROID_NS + "priority", "0"))
    raise AssertionError(f"No MAIN+HOME+DEFAULT intent-filter found for *{activity_suffix} in {manifest_path}")


class VibeUnifiedQuickstepTest(unittest.TestCase):
    def test_vibe_launcher_is_sole_home_and_overrides_launcher3(self) -> None:
        vibe_priority = _find_home_filter_priority(VIBE_LAUNCHER_MANIFEST, "MainActivity")
        fallback_priority = _find_home_filter_priority(SETTINGS_MANIFEST, "FallbackHome")

        self.assertEqual(vibe_priority, 10)
        self.assertEqual(fallback_priority, -1000)
        self.assertGreater(vibe_priority, fallback_priority)

        bp = VIBE_LAUNCHER_BP.read_text(encoding="utf-8")
        match = re.search(r"overrides:\s*\[([^\]]*)\]", bp, re.DOTALL)
        self.assertIsNotNone(match, "VibeLauncher Android.bp must declare overrides for Launcher3")
        assert match is not None
        overrides = set(re.findall(r'"([^"]+)"', match.group(1)))
        self.assertIn("Launcher3QuickStep", overrides)
        self.assertIn("Launcher3", overrides)

    def test_launcher3_patches_overlay_and_build_flag_removed(self) -> None:
        self.assertFalse(
            LAUNCHER3_RRO.exists(),
            "VibeOSLauncher3Res overlay directory must be removed",
        )
        self.assertFalse(
            LAUNCHER3_PATCH_DIR.exists(),
            "patches/packages/apps/Launcher3 must be removed",
        )
        self.assertFalse(
            (LAUNCHER3_DIR / "AndroidManifest-vibe.xml").exists(),
            "Upstream packages/apps/Launcher3 must not retain AndroidManifest-vibe.xml",
        )

        vibe_mk = VIBE_MK.read_text(encoding="utf-8")
        self.assertNotIn("VibeOSLauncher3Res", vibe_mk)
        self.assertNotIn("soong_config_set_bool,vibeos,vibe_ui", vibe_mk)

    def test_recents_component_and_quickstep_service_point_to_vibe_launcher(self) -> None:
        cfg_root = ET.parse(FRAMEWORK_RRO_CONFIG).getroot()
        strings = {
            el.attrib.get("name"): (el.text or "").strip()
            for el in cfg_root.findall("string")
        }
        recents_component = strings.get("config_recentsComponentName")
        self.assertEqual(
            recents_component,
            "org.vibeos.launcher/org.vibeos.launcher.recents.RecentsActivity",
        )
        pkg, cls = recents_component.split("/", 1)

        manifest = ET.parse(VIBE_LAUNCHER_MANIFEST).getroot()
        self.assertEqual(manifest.attrib.get("package"), pkg)
        app = manifest.find("application")
        assert app is not None

        short_cls = cls.removeprefix(pkg)
        recents_activities = [
            el
            for el in app.findall("activity")
            if el.attrib.get(ANDROID_NS + "name") in (cls, short_cls)
        ]
        self.assertEqual(len(recents_activities), 1, f"{cls} must be declared in VibeLauncher manifest")
        self.assertNotEqual(recents_activities[0].attrib.get(ANDROID_NS + "enabled"), "false")

        quickstep_services = [
            el
            for el in app.findall("service")
            if el.attrib.get(ANDROID_NS + "name") == ".quickstep.VibeTouchInteractionService"
        ]
        self.assertEqual(len(quickstep_services), 1)
        svc = quickstep_services[0]
        self.assertEqual(svc.attrib.get(ANDROID_NS + "directBootAware"), "true")
        self.assertEqual(svc.attrib.get(ANDROID_NS + "exported"), "true")
        self.assertEqual(svc.attrib.get(ANDROID_NS + "permission"), "android.permission.STATUS_BAR_SERVICE")
        actions = {
            a.attrib.get(ANDROID_NS + "name")
            for f in svc.findall("intent-filter")
            for a in f.findall("action")
        }
        self.assertIn("android.intent.action.QUICKSTEP_SERVICE", actions)

        # Gestural navigation remains default: in common.mk (optional, ?=), and first in the
        # full default-overlay list of products with sound themes (sounds/sounds.mk).
        self.assertIn(
            "ro.boot.vendor.overlay.theme?=com.android.internal.systemui.navbar.gestural",
            COMMON_MK.read_text(encoding="utf-8"),
        )
        self.assertIn(
            "ro.boot.vendor.overlay.theme=com.android.internal.systemui.navbar.gestural;",
            (COMMON_MK.parent.parent / "sounds" / "sounds.mk").read_text(encoding="utf-8"),
        )

    def test_removed_apps_bp_and_txt_in_sync_and_cover_decorative_aosp(self) -> None:
        bp_text = CONFIG_BP.read_text(encoding="utf-8")
        match = re.search(r"overrides:\s*\[([^\]]*)\]", bp_text, re.DOTALL)
        self.assertIsNotNone(match, "Missing overrides list in config/Android.bp")
        assert match is not None
        bp_overrides = set(re.findall(r'"([^"]+)"', match.group(1)))

        txt_modules = {
            line.split()[0]
            for line in REMOVED_APPS_TXT.read_text(encoding="utf-8").splitlines()
            if line.strip() and not line.lstrip().startswith("#")
        }

        self.assertEqual(
            bp_overrides,
            txt_modules,
            "config/Android.bp overrides and config/removed-apps.txt must stay in sync",
        )

        expected = {
            "Browser2",
            "QuickSearchBox",
            "ThemePicker",
            "WallpaperCropper",
            "LiveWallpapersPicker",
            "PhotoTable",
            "BasicDreams",
            "EasterEgg",
        }
        self.assertTrue(
            expected.issubset(bp_overrides),
            f"Missing decorative packages from vibeos-removed-apps: {sorted(expected - bp_overrides)}",
        )


if __name__ == "__main__":
    unittest.main()

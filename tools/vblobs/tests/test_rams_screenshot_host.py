# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsOS screenshot harness (vendor/vibeos/ui/screenshot)."""
import os
import re
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
SCREENSHOT_DIR = os.path.join(TOP, "vendor/vibeos/ui/screenshot")
CATALOG_DIR = os.path.join(SCREENSHOT_DIR, "catalog/src/org/vibeos/rams/storybook")
APPS_DIR = os.path.join(CATALOG_DIR, "apps")


class RamsScreenshotHostTests(unittest.TestCase):
    def test_zero_material_dependencies_or_imports(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        for root, _, files in os.walk(SCREENSHOT_DIR):
            for name in files:
                if not name.endswith((".kt", ".bp", ".xml")):
                    continue
                path = os.path.join(root, name)
                with open(path, encoding="utf-8") as f:
                    text = f.read()
                for token in forbidden:
                    # Comments explaining why Material3 is avoided are fine in .bp;
                    # check non-comment lines so no real dep/import can sneak in.
                    non_comment = "\n".join(
                        line for line in text.splitlines()
                        if not line.lstrip().startswith(("//", "*", "/*"))
                    )
                    self.assertNotIn(
                        token,
                        non_comment,
                        f"Forbidden Material reference {token!r} found in {path}",
                    )

    def test_android_bp_modules_and_sdk_boundary(self):
        bp_path = os.path.join(SCREENSHOT_DIR, "Android.bp")
        with open(bp_path, encoding="utf-8") as f:
            bp = f.read()

        for mod in (
            'name: "RamsStorybookCatalog"',
            'name: "RamsScreenshotRuleLib"',
            'name: "RamsScreenshotStubApp"',
            'name: "RamsDesignSystemRoboTests"',
        ):
            self.assertIn(mod, bp)

        self.assertIn('defaults: ["RamsCompose-defaults"]', bp)
        self.assertIn('"platform-screenshot-diff-core"', bp)
        self.assertIn('instrumentation_for: "RamsScreenshotStubApp"', bp)
        self.assertIn('java_resource_dirs: ["config"]', bp)
        # Stub app must stay at min_sdk_version 35 so Robolectric SDK 36 can parse its APK.
        stub_block = bp.split('name: "RamsScreenshotStubApp"', 1)[1].split("}", 1)[0]
        self.assertIn('sdk_version: "current"', stub_block)
        self.assertIn('min_sdk_version: "35"', stub_block)
        self.assertNotIn("platform_apis: true", stub_block)

    def test_robolectric_properties_native_graphics(self):
        props_path = os.path.join(SCREENSHOT_DIR, "config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            lines = [
                line.strip()
                for line in f
                if line.strip() and not line.strip().startswith("#")
            ]
        props = dict(line.split("=", 1) for line in lines)
        self.assertEqual(props.get("graphicsMode"), "NATIVE")
        self.assertEqual(props.get("sdk"), "36")

    def test_manifest_uses_rams_theme_and_component_activity(self):
        manifest_path = os.path.join(SCREENSHOT_DIR, "AndroidManifest.xml")
        root = ET.parse(manifest_path).getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.rams.screenshot")
        android_ns = "{http://schemas.android.com/apk/res/android}"
        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.attrib.get(f"{android_ns}theme"), "@style/Theme.VibeOS")
        activities = [el.attrib.get(f"{android_ns}name") for el in app.findall("activity")]
        self.assertIn("androidx.activity.ComponentActivity", activities)

    def test_storybook_catalog_has_all_16_apps_and_165_screens(self):
        expected_app_files = {
            "AppStore.kt", "Browser.kt", "Calculator.kt", "Calendar.kt",
            "Camera.kt", "Clock.kt", "Files.kt", "Keyboard.kt",
            "Ledger.kt", "Listen.kt", "Mail.kt", "Maps.kt",
            "People.kt", "Phone.kt", "Photos.kt", "Settings.kt",
            "Registry.kt",
        }
        actual_app_files = {f for f in os.listdir(APPS_DIR) if f.endswith(".kt")}
        self.assertEqual(actual_app_files, expected_app_files)

        # Count registered map entries in Screens.kt (Mockups) and apps/*.kt (*Mockups).
        with open(os.path.join(CATALOG_DIR, "Screens.kt"), encoding="utf-8") as f:
            screens_src = f.read()
        mockups_block = screens_src.split("val Mockups:", 1)[1]
        core_keys = re.findall(r'"([a-z0-9-]+)"\s+to\s+\{', mockups_block)
        self.assertEqual(len(core_keys), 15, f"Expected 15 core+place keys, got {len(core_keys)}")

        app_keys = []
        for fname in sorted(expected_app_files - {"Registry.kt"}):
            with open(os.path.join(APPS_DIR, fname), encoding="utf-8") as f:
                src = f.read()
            m = re.search(r"val\s+\w+Mockups\s*:.*?linkedMapOf\((.*)\)", src, re.S)
            self.assertIsNotNone(m, f"Missing *Mockups map in {fname}")
            app_keys.extend(re.findall(r'"([a-z0-9-]+)"\s+to\s+\{', m.group(1)))

        self.assertEqual(len(app_keys), 150, f"Expected 150 app screen keys, got {len(app_keys)}")
        all_keys = core_keys + app_keys
        self.assertEqual(len(set(all_keys)), 165, "Duplicate screen key found in storybook catalog")

        for rep in (
            "home", "lock", "pin", "controls", "settings-main",
            "phone-incoming", "calculator-sum", "keyboard-letters", "categories-home",
        ):
            self.assertIn(rep, all_keys)

    def test_readme_and_runner_present(self):
        self.assertTrue(os.path.isfile(os.path.join(SCREENSHOT_DIR, "README.md")))
        run_sh = os.path.join(SCREENSHOT_DIR, "run.sh")
        self.assertTrue(os.path.isfile(run_sh))
        self.assertTrue(os.access(run_sh, os.X_OK), "run.sh must be executable")

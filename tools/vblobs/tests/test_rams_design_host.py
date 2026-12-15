# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsDesignSystem (vendor/vibeos/ui/design)."""
import os
import re
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
DESIGN_DIR = os.path.join(TOP, "vendor/vibeos/ui/design")
RUN = os.path.join(DESIGN_DIR, "tests/run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")
MACAN_CONFIG = os.path.join(
    TOP, "vendor/vibeos/devices/macan/overlay/VibeOSMacanFrameworkRes/res/values/config.xml"
)

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class RamsDesignHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_spec_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_zero_material_imports_or_deps(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        for root, _, files in os.walk(DESIGN_DIR):
            for name in files:
                if not name.endswith((".kt", ".bp", ".xml")):
                    continue
                path = os.path.join(root, name)
                with open(path, encoding="utf-8") as f:
                    text = f.read()
                for token in forbidden:
                    self.assertNotIn(
                        token,
                        text,
                        f"Forbidden Material reference {token!r} found in {path}",
                    )

    def test_android_bp_compose_defaults_and_sdk_boundary(self):
        bp_path = os.path.join(DESIGN_DIR, "Android.bp")
        with open(bp_path, encoding="utf-8") as f:
            bp = f.read()

        self.assertIn('name: "RamsCompose-defaults"', bp)
        self.assertIn('"androidx.compose.runtime_runtime"', bp)
        self.assertIn('"-Xjvm-default=all"', bp)
        self.assertIn("use_resource_processor: true", bp)

        self.assertIn('name: "RamsDesignSystem"', bp)
        self.assertIn('defaults: ["RamsCompose-defaults"]', bp)
        self.assertIn('sdk_version: "current"', bp)
        self.assertIn('min_sdk_version: "35"', bp)
        self.assertNotIn("platform_apis: true", bp)

    def test_theme_and_colors_xml(self):
        themes_path = os.path.join(DESIGN_DIR, "res/values/themes.xml")
        colors_path = os.path.join(DESIGN_DIR, "res/values/colors.xml")

        colors_tree = ET.parse(colors_path).getroot()
        colors = {el.attrib["name"]: el.text.strip().upper() for el in colors_tree.findall("color")}
        self.assertEqual(colors["rams_paper"], "#F2F2F0")
        self.assertEqual(colors["rams_ink"], "#262626")
        self.assertEqual(colors["rams_quiet_ink"], "#6B6B6B")
        self.assertEqual(colors["rams_field_example_ink"], "#5B5B5B")
        self.assertEqual(colors["rams_red"], "#B43619")
        self.assertEqual(colors["rams_red_word_on_tone"], "#A33015")
        self.assertEqual(colors["rams_green"], "#3C7A22")
        self.assertEqual(colors["rams_orange"], "#F08A1D")
        self.assertEqual(colors["rams_keyboard_tray"], "#E5E1D8")
        self.assertEqual(colors["rams_place_communication"], "#A9BBA1")
        self.assertEqual(colors["rams_place_entertainment"], "#CBAAB3")
        self.assertEqual(colors["rams_place_tools"], "#A9BACA")
        self.assertEqual(colors["rams_place_machine"], "#4A4946")

        themes_tree = ET.parse(themes_path).getroot()
        style = themes_tree.find("./style[@name='Theme.RamsOS']")
        self.assertIsNotNone(style, "Theme.RamsOS missing in themes.xml")
        items = {el.attrib["name"]: (el.text or "").strip() for el in style.findall("item")}
        self.assertEqual(items.get("android:windowBackground"), "@color/rams_paper")
        self.assertEqual(items.get("android:forceDarkAllowed"), "false")

    def test_glyph_inventory_complete(self):
        glyphs_path = os.path.join(DESIGN_DIR, "src/org/vibeos/rams/design/Glyphs.kt")
        with open(glyphs_path, encoding="utf-8") as f:
            src = f.read()
        expected = [
            "Phone", "Messages", "People", "Mail", "Camera", "Photos", "Listen",
            "Calendar", "Notes", "Clock", "Calculator", "Maps", "Browser", "Files",
            "Settings", "AppStore", "Watch", "Read", "Torch", "Monogram", "Machine",
        ]
        m = re.search(r"enum class Glyph\s*\{([^}]+)\}", src)
        self.assertIsNotNone(m, "enum class Glyph not found")
        entries = [e.strip().rstrip(",") for e in m.group(1).split(",") if e.strip()]
        self.assertEqual(entries, expected)

    @unittest.skipUnless(os.path.exists(MACAN_CONFIG), "macan overlay config not present")
    def test_device_spec_matches_macan_overlay(self):
        tree = ET.parse(MACAN_CONFIG).getroot()
        corner = tree.find("./dimen[@name='rounded_corner_radius']")
        cutout = tree.find("./string[@name='config_mainBuiltInDisplayCutout']")
        self.assertIsNotNone(corner)
        self.assertIsNotNone(cutout)
        self.assertTrue(corner.text.strip().startswith("135"))
        self.assertIn("-38,0", cutout.text)
        self.assertIn("38,141", cutout.text)

    def test_p1_2_control_files_and_accessibility_semantics(self):
        src_dir = os.path.join(DESIGN_DIR, "src/org/vibeos/rams/design")
        expected_files = [
            "Buttons.kt",
            "HeaderFooter.kt",
            "Rows.kt",
            "Forms.kt",
            "Instruments.kt",
            "Keypad.kt",
            "Screen.kt",
            "DrawerState.kt",
            "ComposeViewHost.kt",
        ]
        for filename in expected_files:
            self.assertTrue(
                os.path.isfile(os.path.join(src_dir, filename)),
                f"Missing P1.2 control source file: {filename}",
            )

        def read_src(name: str) -> str:
            with open(os.path.join(src_dir, name), encoding="utf-8") as f:
                return f.read()

        # Contrast decision enforcement:
        # Field / Written empty examples on LightTone use Rams.FieldExampleInk (#5B5B5B),
        # and destructive words on LightTone buttons use ButtonSpec -> RED_WORD_ON_TONE (#A33015).
        forms = read_src("Forms.kt")
        self.assertIn("Rams.FieldExampleInk", forms)
        self.assertIn("BasicTextField", forms)
        self.assertIn("RamsTextSelectionColors", forms)
        self.assertIn("selectableGroup()", forms)

        buttons = read_src("Buttons.kt")
        self.assertIn("ButtonSpec.resolve(", buttons)
        self.assertIn('"Back to $destination"', buttons)
        self.assertIn('description: String = "Close"', buttons)
        self.assertIn("Role.Switch", buttons)

        instruments = read_src("Instruments.kt")
        self.assertIn("contentDescription = description", instruments)
        self.assertIn("contentDescription = label", instruments)
        self.assertIn("ProgressBarRangeInfo", instruments)
        self.assertIn("setProgress", instruments)
        self.assertIn("ToggleSpec.TOUCH_HEIGHT_DP", instruments)
        self.assertIn("drawPositionScale", instruments)

        screen = read_src("Screen.kt")
        self.assertIn("WindowInsets.displayCutout", screen)
        self.assertIn("LiveRegionMode.Polite", screen)
        self.assertIn("fun RamsScreen(", screen)
        self.assertIn("fun MockScreen(", screen)

        host = read_src("ComposeViewHost.kt")
        self.assertIn("LifecycleOwner", host)
        self.assertIn("ViewModelStoreOwner", host)
        self.assertIn("SavedStateRegistryOwner", host)
        self.assertIn("setViewTreeLifecycleOwner", host)
        self.assertIn("setViewTreeViewModelStoreOwner", host)
        self.assertIn("setViewTreeSavedStateRegistryOwner", host)

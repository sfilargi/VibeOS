# SPDX-License-Identifier: Apache-2.0
"""Host tests for VibeDesignSystem (vendor/vibeos/ui/design) on VibeOS v5."""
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


class VibeDesignHostTests(unittest.TestCase):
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

        self.assertIn('name: "VibeCompose-defaults"', bp)
        self.assertIn('"androidx.compose.runtime_runtime"', bp)
        self.assertIn('"-Xjvm-default=all"', bp)
        self.assertIn("use_resource_processor: true", bp)
        self.assertIn("SPDX-license-identifier-OFL-1.1", bp)
        self.assertIn("INTER-LICENSE.txt", bp)

        self.assertIn('name: "VibeDesignSystem"', bp)
        self.assertIn('defaults: ["VibeCompose-defaults"]', bp)
        self.assertIn('sdk_version: "current"', bp)
        self.assertIn('min_sdk_version: "35"', bp)
        self.assertNotIn("platform_apis: true", bp)

    def test_v5_theme_colors_fonts_and_license(self):
        themes_path = os.path.join(DESIGN_DIR, "res/values/themes.xml")
        colors_path = os.path.join(DESIGN_DIR, "res/values/colors.xml")

        colors_tree = ET.parse(colors_path).getroot()
        colors = {el.attrib["name"]: el.text.strip().upper() for el in colors_tree.findall("color")}
        self.assertEqual(colors["vibe_black"], "#FF000000")
        self.assertEqual(colors["vibe_cream"], "#FFF4ECDB")
        self.assertEqual(colors["vibe_orange"], "#FFF26B1F")
        self.assertEqual(colors["vibe_cream_highlight"], "#FFFBF6EC")
        self.assertEqual(colors["vibe_cream_shade"], "#FFEEE4CF")
        self.assertNotIn("vibe_paper", colors)

        themes_tree = ET.parse(themes_path).getroot()
        vibe_style = themes_tree.find("./style[@name='Theme.VibeOS']")
        self.assertIsNotNone(vibe_style, "Theme.VibeOS missing in themes.xml")
        items = {el.attrib["name"]: (el.text or "").strip() for el in vibe_style.findall("item")}
        self.assertEqual(items.get("android:windowBackground"), "@color/vibe_black")
        self.assertEqual(items.get("android:colorBackground"), "@color/vibe_black")
        self.assertEqual(items.get("android:textColorPrimary"), "@color/vibe_cream")
        self.assertEqual(items.get("android:colorAccent"), "@color/vibe_orange")
        self.assertEqual(items.get("android:windowLightStatusBar"), "false")
        self.assertEqual(items.get("android:windowLightNavigationBar"), "false")
        self.assertEqual(items.get("android:forceDarkAllowed"), "false")

        # Only Theme.VibeOS is defined: every app uses Theme.VibeOS directly.
        self.assertEqual(
            [el.attrib.get("name") for el in themes_tree.findall("./style")],
            ["Theme.VibeOS"],
        )

        # Bundled Inter 4.1 fonts and SIL OFL 1.1 licence.
        self.assertTrue(os.path.isfile(os.path.join(DESIGN_DIR, "res/font/inter_extralight.ttf")))
        self.assertTrue(os.path.isfile(os.path.join(DESIGN_DIR, "res/font/inter_light.ttf")))
        self.assertTrue(os.path.isfile(os.path.join(DESIGN_DIR, "INTER-LICENSE.txt")))
        self.assertTrue(os.path.isfile(os.path.join(DESIGN_DIR, "res/raw/inter_license.txt")))
        self.assertTrue(os.path.isfile(os.path.join(DESIGN_DIR, "tools/genicons.py")))

    def test_v5_theme_components_and_icons_ported(self):
        v5_base = os.path.join(DESIGN_DIR, "src/com/vibeos/ui")
        expected = [
            "theme/Color.kt",
            "theme/Type.kt",
            "theme/Dimens.kt",
            "theme/Theme.kt",
            "theme/Indication.kt",
            "components/VibeText.kt",
            "components/VibeIcon.kt",
            "components/Buttons.kt",
            "components/Halo.kt",
            "components/Screen.kt",
            "components/Rows.kt",
            "components/Controls.kt",
            "components/ScaleSlider.kt",
            "components/SwipeKnob.kt",
            "components/Keyboard.kt",
            "components/Fields.kt",
            "icons/VibeIcons.kt",
        ]
        for rel in expected:
            self.assertTrue(os.path.isfile(os.path.join(v5_base, rel)), f"Missing v5 source: {rel}")

        with open(os.path.join(v5_base, "theme/Type.kt"), encoding="utf-8") as f:
            type_kt = f.read()
        self.assertIn("fun vibeTextStyle(", type_kt)
        self.assertIn("LineHeightStyle.Mode.Tight", type_kt)
        self.assertIn("import org.vibeos.design.R", type_kt)

        with open(os.path.join(v5_base, "components/Buttons.kt"), encoding="utf-8") as f:
            buttons_kt = f.read()
        self.assertIn("fun Modifier.vibeOutline(", buttons_kt)

        with open(os.path.join(v5_base, "icons/VibeIcons.kt"), encoding="utf-8") as f:
            icons_kt = f.read()
        icon_count = len(re.findall(r"^\s+val\s+\w+:\s+ImageVector\s+by\s+lazy", icons_kt, re.M))
        self.assertEqual(icon_count, 104, f"Expected 104 generated VibeIcons (v5.1), found {icon_count}")
        self.assertIn("val Zap: ImageVector", icons_kt)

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

    def test_infrastructure_hosts_preserved(self):
        host_path = os.path.join(DESIGN_DIR, "src/org/vibeos/design/ComposeViewHost.kt")
        with open(host_path, encoding="utf-8") as f:
            host = f.read()
        for token in (
            "LifecycleOwner",
            "ViewModelStoreOwner",
            "SavedStateRegistryOwner",
            "setViewTreeLifecycleOwner",
            "setViewTreeViewModelStoreOwner",
            "setViewTreeSavedStateRegistryOwner",
        ):
            self.assertIn(token, host)

    def test_pixelmatch_offline_container_assets(self):
        pm_dir = os.path.join(TOP, "vendor/vibeos/tools/pixelmatch")
        expected = [
            "Dockerfile",
            "pixelmatch.py",
            "score.sh",
            "vendor/react.production.min.js",
            "vendor/react-dom.production.min.js",
            "vendor/babel.min.js",
            "vendor/REACT-LICENSE.txt",
            "vendor/REACT-DOM-LICENSE.txt",
            "vendor/BABEL-LICENSE.txt",
        ]
        for rel in expected:
            path = os.path.join(pm_dir, rel)
            self.assertTrue(os.path.isfile(path), f"Missing pixelmatch asset: {rel}")

        with open(os.path.join(pm_dir, "Dockerfile"), encoding="utf-8") as f:
            dockerfile = f.read()
        self.assertIn("chromium", dockerfile)
        self.assertIn("1000", dockerfile)

        with open(os.path.join(pm_dir, "score.sh"), encoding="utf-8") as f:
            score_sh = f.read()
        self.assertIn("--network=none", score_sh)
        self.assertIn("1000:1000", score_sh)

        r = subprocess.run(
            ["python3", "-m", "py_compile", os.path.join(pm_dir, "pixelmatch.py")],
            capture_output=True,
            text=True,
        )
        self.assertEqual(r.returncode, 0, r.stderr)


if __name__ == "__main__":
    unittest.main()

# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsControls (vendor/vibeos/ui/systemui/src/.../controls)."""
import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
SYSUI_DIR = os.path.join(TOP, "vendor/vibeos/ui/systemui")
CONTROLS_SRC = os.path.join(SYSUI_DIR, "src/org/vibeos/rams/systemui/controls")
CONTROLS_TESTS = os.path.join(SYSUI_DIR, "controls-tests")
CONTROLS_ROBO = os.path.join(SYSUI_DIR, "controls-robotests")
RUN = os.path.join(CONTROLS_TESTS, "run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")


class RamsControlsHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_controls_logic_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_zero_material_imports_or_deps(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        scan_dirs = [CONTROLS_SRC, CONTROLS_TESTS, CONTROLS_ROBO]
        for d in scan_dirs:
            self.assertTrue(os.path.isdir(d), f"Missing directory {d}")
            for root, _, files in os.walk(d):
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
                            f"Forbidden Material token {token!r} in {path}",
                        )

    def test_controls_includes_auto_brightness_and_hardware_hooks(self):
        sheet_path = os.path.join(CONTROLS_SRC, "RamsControlsSheet.kt")
        ctrl_path = os.path.join(CONTROLS_SRC, "RamsControlsController.kt")
        with open(sheet_path, encoding="utf-8") as f:
            sheet = f.read()
        with open(ctrl_path, encoding="utf-8") as f:
            ctrl = f.read()
        self.assertIn('"Auto-brightness"', sheet)
        self.assertIn("SCREEN_BRIGHTNESS_MODE", ctrl)
        self.assertIn("setAirplaneMode", ctrl)
        self.assertIn("turnOnTorchWithStrengthLevel", ctrl)
        self.assertIn("SETTING_FLASHLIGHT_STRENGTH_LEVEL", ctrl)
        self.assertNotIn("SETTING_FLASHLIGHT_HIDE_ICON", ctrl)
        self.assertIn("expandSettingsPanel", ctrl)

    def test_robolectric_config_uses_sdk_36_and_native_graphics(self):
        props_path = os.path.join(CONTROLS_ROBO, "config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)

        with open(os.path.join(CONTROLS_ROBO, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "RamsControlsRoboApp"', bp)
        self.assertIn('name: "RamsControlsRoboTests"', bp)
        self.assertIn('sdk_version: "current"', bp)
        self.assertIn('min_sdk_version: "35"', bp)
        self.assertTrue(os.access(os.path.join(CONTROLS_ROBO, "run.sh"), os.X_OK))
        self.assertTrue(os.access(RUN, os.X_OK))


if __name__ == "__main__":
    unittest.main()

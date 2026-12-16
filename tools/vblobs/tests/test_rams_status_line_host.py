# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsStatusLine (vendor/vibeos/ui/systemui/src/.../statusbar)."""
import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
SYSUI_DIR = os.path.join(TOP, "vendor/vibeos/ui/systemui")
STATUSBAR_SRC = os.path.join(SYSUI_DIR, "src/org/vibeos/rams/systemui/statusbar")
STATUSBAR_TESTS = os.path.join(SYSUI_DIR, "statusbar-tests")
STATUSBAR_ROBO = os.path.join(SYSUI_DIR, "statusbar-robotests")
RUN = os.path.join(STATUSBAR_TESTS, "run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")


class RamsStatusLineHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_status_line_logic_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_zero_material_imports_or_deps(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        scan_dirs = [STATUSBAR_SRC, STATUSBAR_TESTS, STATUSBAR_ROBO]
        scan_files = [
            os.path.join(SYSUI_DIR, "Android.bp"),
            os.path.join(SYSUI_DIR, "AndroidManifest.xml"),
        ]
        for path in scan_files:
            self.assertTrue(os.path.exists(path), f"Missing {path}")
            with open(path, encoding="utf-8") as f:
                text = f.read()
            for token in forbidden:
                self.assertNotIn(token, text, f"Forbidden Material token {token!r} in {path}")
        for d in scan_dirs:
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

    def test_android_bp_rams_systemui_lib_and_no_circular_dep(self):
        with open(os.path.join(SYSUI_DIR, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "RamsSystemUILib"', bp)
        self.assertIn('defaults: ["RamsCompose-defaults"]', bp)
        self.assertIn('"RamsDesignSystem"', bp)
        self.assertIn("platform_apis: true", bp)
        self.assertNotIn('"SystemUI-core"', bp, "RamsSystemUILib must not depend on SystemUI-core")

    def test_robolectric_config_uses_sdk_36_and_native_graphics(self):
        props_path = os.path.join(STATUSBAR_ROBO, "config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)

        with open(os.path.join(STATUSBAR_ROBO, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "RamsStatusLineRoboApp"', bp)
        self.assertIn('name: "RamsStatusLineRoboTests"', bp)
        self.assertIn('sdk_version: "current"', bp)
        self.assertIn('min_sdk_version: "35"', bp)
        self.assertTrue(os.access(os.path.join(STATUSBAR_ROBO, "run.sh"), os.X_OK))


if __name__ == "__main__":
    unittest.main()

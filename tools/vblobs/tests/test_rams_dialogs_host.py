# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsOS Volume dialog & Power menu (vendor/vibeos/ui/systemui/src/.../dialogs)."""
import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
SYSUI_DIR = os.path.join(TOP, "vendor/vibeos/ui/systemui")
DIALOGS_SRC = os.path.join(SYSUI_DIR, "src/org/vibeos/rams/systemui/dialogs")
DIALOGS_TESTS = os.path.join(SYSUI_DIR, "dialogs-tests")
DIALOGS_ROBO = os.path.join(SYSUI_DIR, "dialogs-robotests")
RUN = os.path.join(DIALOGS_TESTS, "run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")


class RamsDialogsHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_dialogs_logic_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_zero_material_imports_or_deps(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        for d in (DIALOGS_SRC, DIALOGS_TESTS, DIALOGS_ROBO):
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

    def test_robolectric_config_uses_sdk_36_and_native_graphics(self):
        props_path = os.path.join(DIALOGS_ROBO, "config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)

        with open(os.path.join(DIALOGS_ROBO, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "RamsDialogsRoboApp"', bp)
        self.assertIn('name: "RamsDialogsRoboTests"', bp)
        self.assertIn('sdk_version: "current"', bp)
        self.assertIn('min_sdk_version: "35"', bp)
        self.assertTrue(os.access(os.path.join(DIALOGS_ROBO, "run.sh"), os.X_OK))


if __name__ == "__main__":
    unittest.main()

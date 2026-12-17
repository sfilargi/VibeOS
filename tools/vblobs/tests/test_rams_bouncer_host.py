# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsBouncer (vendor/vibeos/ui/systemui/src/.../bouncer)."""
import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
VIBEOS = os.path.join(TOP, "vendor/vibeos")
SYSUI_DIR = os.path.join(VIBEOS, "ui/systemui")
BOUNCER_SRC = os.path.join(SYSUI_DIR, "src/org/vibeos/rams/systemui/bouncer")
BOUNCER_TESTS = os.path.join(SYSUI_DIR, "bouncer-tests")
BOUNCER_ROBO = os.path.join(SYSUI_DIR, "bouncer-robotests")
RUN = os.path.join(BOUNCER_TESTS, "run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")


class RamsBouncerHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_bouncer_logic_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_required_bouncer_files_and_readme_present(self):
        expected = (
            "RamsBouncer.kt",
            "RamsPinBouncer.kt",
            "RamsPasswordBouncer.kt",
            "RamsPatternBouncer.kt",
            "RamsSimBouncer.kt",
            "RamsBouncerLogic.kt",
            "RamsBouncerContract.kt",
            "README.md",
        )
        for name in expected:
            path = os.path.join(BOUNCER_SRC, name)
            self.assertTrue(os.path.isfile(path), f"Missing required bouncer file: {path}")
        self.assertFalse(
            os.path.exists(os.path.join(BOUNCER_SRC, "RamsBouncerSecurityController.kt")),
            "Superseded RamsBouncerSecurityController.kt must not ship in production",
        )

    def test_zero_material_imports_or_deps(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        for d in (BOUNCER_SRC, BOUNCER_TESTS, BOUNCER_ROBO):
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

    def test_password_bouncer_zeroizes_credentials_in_finally(self):
        password_path = os.path.join(BOUNCER_SRC, "RamsPasswordBouncer.kt")
        with open(password_path, encoding="utf-8") as f:
            src = f.read()
        self.assertIn("RamsBouncerLogic.zeroizeChars(", src)
        self.assertIn("finally {", src)

    def test_sim_bouncer_preserves_state_on_puk_required_broadcast(self):
        sim_path = os.path.join(BOUNCER_SRC, "RamsSimBouncer.kt")
        with open(sim_path, encoding="utf-8") as f:
            src = f.read()
        self.assertIn("remember(baseSim.subscriptionId)", src)
        self.assertNotIn("remember(baseSim.subscriptionId, baseSim.isPukLocked)", src)
        self.assertIn("RamsBouncerLogic.syncSimFlowMetadata(", src)

    def test_robolectric_config_uses_sdk_36_and_native_graphics(self):
        props_path = os.path.join(BOUNCER_ROBO, "config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)

        with open(os.path.join(BOUNCER_ROBO, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "RamsBouncerRoboApp"', bp)
        self.assertIn('name: "RamsBouncerRoboTests"', bp)
        self.assertIn('sdk_version: "current"', bp)
        self.assertIn('min_sdk_version: "35"', bp)
        self.assertTrue(os.access(os.path.join(BOUNCER_ROBO, "run.sh"), os.X_OK))
        self.assertTrue(os.access(RUN, os.X_OK))


if __name__ == "__main__":
    unittest.main()

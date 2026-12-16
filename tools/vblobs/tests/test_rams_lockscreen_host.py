# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsLockscreen (vendor/vibeos/ui/systemui/src/.../keyguard)."""
import os
import re
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
VIBEOS = os.path.join(TOP, "vendor/vibeos")
SYSUI_DIR = os.path.join(VIBEOS, "ui/systemui")
KEYGUARD_SRC = os.path.join(SYSUI_DIR, "src/org/vibeos/rams/systemui/keyguard")
KEYGUARD_TESTS = os.path.join(SYSUI_DIR, "keyguard-tests")
KEYGUARD_ROBO = os.path.join(SYSUI_DIR, "keyguard-robotests")
LEDGER_CONTRACT = os.path.join(
    VIBEOS, "ui/ledger/src/org/vibeos/rams/ledger/LedgerContract.kt"
)
RUN = os.path.join(KEYGUARD_TESTS, "run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")


class RamsLockscreenHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_lockscreen_logic_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_zero_material_imports_or_deps(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        for d in (KEYGUARD_SRC, KEYGUARD_TESTS, KEYGUARD_ROBO):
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

    def test_prototype_lock_activity_absent_from_tree(self):
        for root, _, files in os.walk(os.path.join(VIBEOS, "ui")):
            for name in files:
                self.assertNotEqual(
                    name,
                    "LockActivity.kt",
                    f"Prototype LockActivity must not exist in shipped tree ({root}/{name})",
                )
        apps_dir = os.path.join(VIBEOS, "apps")
        if os.path.isdir(apps_dir):
            for root, _, files in os.walk(apps_dir):
                for name in files:
                    self.assertNotEqual(
                        name,
                        "LockActivity.kt",
                        f"Prototype LockActivity must not exist in apps ({root}/{name})",
                    )

    def test_ledger_count_contract_matches_rams_ledger_lib(self):
        with open(LEDGER_CONTRACT, encoding="utf-8") as f:
            ledger_src = f.read()
        with open(os.path.join(KEYGUARD_SRC, "RamsLockscreenLogic.kt"), encoding="utf-8") as f:
            lock_src = f.read()

        for const_name in (
            "COUNTS_AUTHORITY",
            "COL_PEOPLE_COUNT",
            "COL_MACHINE_COUNT",
            "COL_NEW_COUNT",
            "COL_LOCKED_MODE",
        ):
            m_ledger = re.search(rf'const val {const_name}(?:\s*:\s*String)?\s*=\s*"([^"]+)"', ledger_src)
            m_lock = re.search(rf'const val {const_name}(?:\s*:\s*String)?\s*=\s*"([^"]+)"', lock_src)
            self.assertIsNotNone(m_ledger, f"Missing {const_name} in LedgerContract.kt")
            self.assertIsNotNone(m_lock, f"Missing {const_name} in RamsLockscreenLogic.kt")
            self.assertEqual(
                m_ledger.group(1),
                m_lock.group(1),
                f"{const_name} mismatch between RamsLedgerLib and RamsLockscreen",
            )

    def test_robolectric_config_uses_sdk_36_and_native_graphics(self):
        props_path = os.path.join(KEYGUARD_ROBO, "config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)

        with open(os.path.join(KEYGUARD_ROBO, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "RamsLockscreenRoboApp"', bp)
        self.assertIn('name: "RamsLockscreenRoboTests"', bp)
        self.assertIn('sdk_version: "current"', bp)
        self.assertIn('min_sdk_version: "35"', bp)
        self.assertTrue(os.access(os.path.join(KEYGUARD_ROBO, "run.sh"), os.X_OK))
        self.assertTrue(os.access(RUN, os.X_OK))

    def test_lockscreen_controller_scopes_queries_to_target_user(self):
        ctrl_path = os.path.join(KEYGUARD_SRC, "RamsLockscreenController.kt")
        with open(ctrl_path, encoding="utf-8") as f:
            src = f.read()
        self.assertIn("targetUserId: Int = context.userId", src)
        self.assertIn("Settings.Secure.getIntForUser(", src)
        self.assertIn("getKeyguardDisabledFeatures(null, targetUserId)", src)
        self.assertIn("getCameraDisabled(null, targetUserId)", src)
        self.assertIn("um.isUserUnlocked(targetUserId)", src)
        self.assertIn("ContentProvider.maybeAddUserId(", src)
        self.assertNotIn("context.applicationContext", src)


if __name__ == "__main__":
    unittest.main()

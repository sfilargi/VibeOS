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

    def test_lockscreen_uses_real_human_notifications_without_ledger(self):
        self.assertFalse(
            os.path.exists(os.path.join(VIBEOS, "ui/ledger")),
            "ui/ledger must be removed",
        )
        with open(os.path.join(KEYGUARD_SRC, "RamsLockscreenLogic.kt"), encoding="utf-8") as f:
            lock_src = f.read()
        # Owner 2026-12-19: human notifications (calls, messages, mail) as app icons, no counts.
        self.assertIn("data class RamsLockNotificationFacts(", lock_src)
        self.assertIn("fun isHumanNotification(", lock_src)
        self.assertNotIn("RamsLockscreenNotificationCounts", lock_src)
        self.assertNotIn("LedgerContract", lock_src)
        self.assertNotIn("org.vibeos.launcher.ledger.counts", lock_src)
        with open(os.path.join(KEYGUARD_SRC, "RamsLockscreenController.kt"), encoding="utf-8") as f:
            ctrl_src = f.read()
        self.assertNotIn("LedgerCountProvider", ctrl_src)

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

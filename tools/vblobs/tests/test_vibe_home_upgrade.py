# SPDX-License-Identifier: Apache-2.0
"""Host tests for VibeOS OTA IME upgrade and W-22 removal of VibeHomeRoleUpgradeService."""

from __future__ import annotations

import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
VIBEOS = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
TREE = os.path.abspath(os.path.join(VIBEOS, "..", ".."))
FW_PATCH_DIR = os.path.join(VIBEOS, "patches", "frameworks", "base")
VIBE_MK = os.path.join(VIBEOS, "ui", "vibe.mk")
RUN_UPGRADE_TESTS = os.path.join(VIBEOS, "ui", "tests", "run_upgrade_tests.sh")
HOME_PROD_SRC = os.path.join(
    TREE,
    "frameworks",
    "base",
    "services",
    "core",
    "java",
    "com",
    "android",
    "server",
    "policy",
    "role",
    "VibeHomeRoleUpgrade.java",
)
HOME_SVC_SRC = os.path.join(
    TREE,
    "frameworks",
    "base",
    "services",
    "core",
    "java",
    "com",
    "android",
    "server",
    "policy",
    "role",
    "VibeHomeRoleUpgradeService.java",
)
SYSTEM_SERVER_SRC = os.path.join(
    TREE,
    "frameworks",
    "base",
    "services",
    "java",
    "com",
    "android",
    "server",
    "SystemServer.java",
)
IME_PROD_SRC = os.path.join(
    TREE,
    "frameworks",
    "base",
    "packages",
    "SettingsProvider",
    "src",
    "com",
    "android",
    "providers",
    "settings",
    "VibeImeDefaultUpgrade.java",
)
JDK = os.path.join(TREE, "prebuilts", "jdk", "jdk21", "linux-x86", "bin", "java")
JAVAC = os.path.join(TREE, "prebuilts", "jdk", "jdk21", "linux-x86", "bin", "javac")


def _read(path: str) -> str:
    with open(path, encoding="utf-8") as f:
        return f.read()


class VibeHomeRemovalAndImeUpgradeTest(unittest.TestCase):
    def test_vibe_mk_enables_upgrade_gate_property(self) -> None:
        text = _read(VIBE_MK)
        self.assertIn("ro.vibeos.ui.vibe=true", text)
        self.assertIn("VibeLauncher", text)
        self.assertIn("VibeKeyboard", text)

    def test_vibe_home_role_upgrade_service_removed_and_ime_upgrade_retained(self) -> None:
        # W-22: VibeHomeRoleUpgradeService is removed now that VibeLauncher overrides Launcher3.
        self.assertFalse(os.path.exists(HOME_PROD_SRC))
        self.assertFalse(os.path.exists(HOME_SVC_SRC))
        if os.path.exists(SYSTEM_SERVER_SRC):
            self.assertNotIn("VibeHomeRoleUpgrade", _read(SYSTEM_SERVER_SRC))

        removal_patches = [
            f
            for f in os.listdir(FW_PATCH_DIR)
            if f.endswith(".patch") and "remove-VibeHomeRoleUpgradeService" in f
        ]
        self.assertEqual(
            len(removal_patches),
            1,
            f"Expected W-22 removal patch in {FW_PATCH_DIR}, got {removal_patches}",
        )

        # IME default upgrade remains intact and never bumps AOSP SETTINGS_VERSION.
        ime_patches = sorted(
            f
            for f in os.listdir(FW_PATCH_DIR)
            if f.endswith(".patch")
            and "VibeImeDefaultUpgrade" in _read(os.path.join(FW_PATCH_DIR, f))
        )
        self.assertGreaterEqual(len(ime_patches), 1)
        combined = "\n".join(_read(os.path.join(FW_PATCH_DIR, p)) for p in ime_patches)
        for needle in (
            "ro.vibeos.ui.vibe",
            "vibeos_vibe_ime_upgrade_v2",
            "VibeImeDefaultUpgrade",
            "com.android.inputmethod.latin/.LatinIME",
            "org.vibeos.keyboard/.VibeImeService",
        ):
            self.assertIn(needle, combined, f"missing {needle!r} across {ime_patches}")
        self.assertNotIn("SETTINGS_VERSION =", combined)

    @unittest.skipUnless(
        os.path.exists(IME_PROD_SRC)
        and os.path.exists(JAVAC)
        and os.path.exists(JDK)
        and os.path.exists(RUN_UPGRADE_TESTS),
        "needs frameworks/base VibeImeDefaultUpgrade source and JDK in tree",
    )
    def test_vibe_ime_upgrade_unit_tests(self) -> None:
        r = subprocess.run(
            ["bash", RUN_UPGRADE_TESTS],
            capture_output=True,
            text=True,
            check=False,
        )
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertRegex(r.stdout, r"OK \(\d+ tests\)")


if __name__ == "__main__":
    unittest.main()

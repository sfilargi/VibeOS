# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsOS Release 17 -> 18 OTA ROLE_HOME and default IME upgrade."""

from __future__ import annotations

import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
VIBEOS = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
TREE = os.path.abspath(os.path.join(VIBEOS, "..", ".."))
FW_PATCH_DIR = os.path.join(VIBEOS, "patches", "frameworks", "base")
RAMS_MK = os.path.join(VIBEOS, "ui", "rams.mk")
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
    "RamsHomeRoleUpgrade.java",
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
    "RamsImeDefaultUpgrade.java",
)
JDK = os.path.join(TREE, "prebuilts", "jdk", "jdk21", "linux-x86", "bin", "java")
JAVAC = os.path.join(TREE, "prebuilts", "jdk", "jdk21", "linux-x86", "bin", "javac")


def _read(path: str) -> str:
    with open(path, encoding="utf-8") as f:
        return f.read()


class RamsHomeAndImeUpgradeTest(unittest.TestCase):
    def test_rams_mk_enables_upgrade_gate_property(self) -> None:
        text = _read(RAMS_MK)
        self.assertIn("ro.vibeos.ui.rams=true", text)
        self.assertIn("RamsLauncher", text)
        self.assertIn("RamsKeyboard", text)

    def test_frameworks_base_upgrade_patch_present_and_hygienic(self) -> None:
        patches = sorted(
            f
            for f in os.listdir(FW_PATCH_DIR)
            if f.endswith(".patch")
            and "RamsHomeRoleUpgrade" in _read(os.path.join(FW_PATCH_DIR, f))
        )
        self.assertGreaterEqual(
            len(patches),
            2,
            f"expected base + fix RamsOS HOME/IME upgrade patches in {FW_PATCH_DIR}, got {patches}",
        )
        combined = "\n".join(_read(os.path.join(FW_PATCH_DIR, p)) for p in patches)
        for needle in (
            "ro.vibeos.ui.rams",
            "vibeos_rams_home_upgrade_v1",
            "vibeos_rams_ime_upgrade_v1",
            "RamsHomeRoleUpgrade",
            "RamsHomeRoleUpgradeService",
            "RamsImeDefaultUpgrade",
            "com.android.launcher3",
            "org.vibeos.launcher",
            "com.android.inputmethod.latin/.LatinIME",
            "org.vibeos.keyboard/.RamsImeService",
            "MANAGE_HOLDERS_FLAG_DONT_KILL_APP",
            "onUserSwitching",
            "onUserUnlocking",
            "Binder.clearCallingIdentity()",
        ):
            self.assertIn(needle, combined, f"missing {needle!r} across {patches}")
        # Must never bump AOSP SETTINGS_VERSION (avoids collision with upstream AOSP upgrades).
        self.assertNotIn("SETTINGS_VERSION =", combined)

    @unittest.skipUnless(
        os.path.exists(HOME_PROD_SRC)
        and os.path.exists(IME_PROD_SRC)
        and os.path.exists(JAVAC)
        and os.path.exists(JDK)
        and os.path.exists(RUN_UPGRADE_TESTS),
        "needs frameworks/base RamsHomeRoleUpgrade/RamsImeDefaultUpgrade sources and JDK in tree",
    )
    def test_rams_home_and_ime_upgrade_unit_tests(self) -> None:
        r = subprocess.run(
            ["bash", RUN_UPGRADE_TESTS],
            capture_output=True,
            text=True,
            check=False,
        )
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertRegex(r.stdout, r"OK \(2[6-9] tests\)|OK \([3-9]\d tests\)")


if __name__ == "__main__":
    unittest.main()

# SPDX-License-Identifier: Apache-2.0
"""Host tests for the RamsOS SystemUI runtime kill switch and crash-loop guard."""

from __future__ import annotations

import pathlib
import re
import subprocess
import unittest


VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
TREE_ROOT = VIBEOS_ROOT.parents[1]
SYSUI_ROOT = TREE_ROOT / "frameworks/base/packages/SystemUI"
SERVICES_AM = TREE_ROOT / "frameworks/base/services/core/java/com/android/server/am"
FW_PATCH_DIR = VIBEOS_ROOT / "patches/frameworks/base"
SEPOLICY_DIR = VIBEOS_ROOT / "sepolicy/private"
RUN_KILLSWITCH_TESTS = VIBEOS_ROOT / "ui/tests/run_killswitch_tests.sh"
README_PATH = VIBEOS_ROOT / "ui/systemui/README.md"
JDK = TREE_ROOT / "prebuilts/jdk/jdk21/linux-x86/bin/java"
JAVAC = TREE_ROOT / "prebuilts/jdk/jdk21/linux-x86/bin/javac"
KOTLINC_JAR = TREE_ROOT / "external/kotlinc/lib/kotlin-compiler.jar"


class RamsSystemUiKillSwitchHostTests(unittest.TestCase):
    def test_rams_ui_config_checks_resource_and_kill_switch_property(self) -> None:
        config_kt = (SYSUI_ROOT / "src/com/android/systemui/rams/RamsUiConfig.kt").read_text(
            encoding="utf-8"
        )
        gate_kt = (SYSUI_ROOT / "src/com/android/systemui/rams/RamsUiGate.kt").read_text(
            encoding="utf-8"
        )
        self.assertIn('const val KILL_SWITCH_PROPERTY: String = "persist.vibeos.rams.systemui"', gate_kt)
        self.assertIn('const val KILL_SWITCH_DISABLED_VALUE: String = "0"', gate_kt)
        self.assertIn("R.bool.config_vibeosRamsUiEnabled", config_kt)
        self.assertIn("SystemProperties.get(KILL_SWITCH_PROPERTY", config_kt)
        self.assertIn("RamsUiGate.shouldEnable(", config_kt)
        self.assertIn("Log.w(", config_kt)

        # Ensure every config_vibeosRamsUiEnabled lookup in SystemUI source goes through
        # RamsUiConfig so no hook bypasses the runtime kill switch.
        direct_lookups: list[str] = []
        for path in SYSUI_ROOT.rglob("*"):
            if path.suffix not in (".kt", ".java") or not path.is_file():
                continue
            if path.name == "RamsUiConfig.kt":
                continue
            text = path.read_text(encoding="utf-8")
            if "R.bool.config_vibeosRamsUiEnabled" in text:
                # Ignore KDoc/comments mentioning the resource name; disallow code lookups.
                for line in text.splitlines():
                    stripped = line.lstrip()
                    if stripped.startswith(("*", "//", "/*")):
                        continue
                    if "R.bool.config_vibeosRamsUiEnabled" in stripped:
                        direct_lookups.append(f"{path.relative_to(SYSUI_ROOT)}: {stripped}")
        self.assertEqual(
            direct_lookups,
            [],
            f"Found direct R.bool.config_vibeosRamsUiEnabled lookups bypassing RamsUiConfig: {direct_lookups}",
        )

    def test_app_errors_hooks_crash_guard_before_package_watchdog(self) -> None:
        app_errors = (SERVICES_AM / "AppErrors.java").read_text(encoding="utf-8")
        guard_call = app_errors.find("maybeDisableRamsSystemUiOnCrashLoop(r);")
        watchdog_call = app_errors.find("mPackageWatchdog.notifyPackageFailure(")
        self.assertNotEqual(guard_call, -1, "AppErrors must invoke maybeDisableRamsSystemUiOnCrashLoop")
        self.assertNotEqual(watchdog_call, -1)
        self.assertLess(
            guard_call,
            watchdog_call,
            "RamsSystemUiCrashGuard must run before PackageWatchdog/RescueParty notification",
        )
        self.assertIn("RamsSystemUiCrashGuard.RAMS_UI_GATE_PROPERTY", app_errors)
        self.assertIn("RamsSystemUiCrashGuard.KILL_SWITCH_PROPERTY", app_errors)
        self.assertIn("SystemProperties.set(", app_errors)
        self.assertIn("Slog.e(", app_errors)

    def test_sepolicy_allows_systemui_read_and_system_and_userdebug_shell_set(self) -> None:
        prop_ctx = (SEPOLICY_DIR / "property_contexts").read_text(encoding="utf-8")
        te = (SEPOLICY_DIR / "vibeos_rams_systemui.te").read_text(encoding="utf-8")

        self.assertRegex(
            prop_ctx,
            r"(?m)^persist\.vibeos\.rams\.systemui\s+u:object_r:vibeos_rams_systemui_prop:s0\b",
        )
        self.assertIn("system_internal_prop(vibeos_rams_systemui_prop)", te)
        self.assertIn("get_prop(platform_app_all, vibeos_rams_systemui_prop)", te)
        self.assertIn("set_prop(system_server, vibeos_rams_systemui_prop)", te)
        self.assertIn("get_prop(shell, vibeos_rams_systemui_prop)", te)
        self.assertIn("userdebug_or_eng(`set_prop(shell, vibeos_rams_systemui_prop)')", te)

    def test_exported_patch_is_separate_from_0055_and_hygienic(self) -> None:
        patches = sorted(
            p
            for p in FW_PATCH_DIR.glob("*.patch")
            if p.name > "0055-"
            and "RamsSystemUiCrashGuard" in p.read_text(encoding="utf-8")
        )
        self.assertEqual(
            len(patches),
            1,
            f"Expected exactly one exported kill-switch patch after 0055 in {FW_PATCH_DIR}, found {patches}",
        )
        text = patches[0].read_text(encoding="utf-8")
        self.assertTrue(
            text.startswith("From 0000000000000000000000000000000000000000"),
            "Patch must be exported with --zero-commit",
        )
        self.assertIn("From: VibeOS <vibeos@users.noreply.github.com>", text)
        self.assertIn("persist.vibeos.rams.systemui", text)
        self.assertIn("RamsUiGate", text)
        self.assertIn("RamsSystemUiCrashGuard", text)
        self.assertNotRegex(text, r"(?i)Co-Authored-By:")

    def test_readme_documents_kill_switch_commands(self) -> None:
        readme = README_PATH.read_text(encoding="utf-8")
        for needle in (
            "persist.vibeos.rams.systemui",
            "adb shell setprop persist.vibeos.rams.systemui 0",
            "adb shell setprop persist.vibeos.rams.systemui 1",
            "RescueParty",
        ):
            self.assertIn(needle, readme, f"Missing {needle!r} in {README_PATH}")

    @unittest.skipUnless(
        (SYSUI_ROOT / "src/com/android/systemui/rams/RamsUiGate.kt").is_file()
        and (SERVICES_AM / "RamsSystemUiCrashGuard.java").is_file()
        and JDK.is_file()
        and JAVAC.is_file()
        and KOTLINC_JAR.is_file()
        and RUN_KILLSWITCH_TESTS.is_file(),
        "needs frameworks/base RamsUiGate/RamsSystemUiCrashGuard sources and JDK/kotlinc in tree",
    )
    def test_jvm_kill_switch_and_crash_guard_unit_tests(self) -> None:
        r = subprocess.run(
            ["bash", str(RUN_KILLSWITCH_TESTS)],
            capture_output=True,
            text=True,
            check=False,
        )
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertRegex(r.stdout, r"OK \(1[4-9] tests\)|OK \([2-9]\d tests\)")


if __name__ == "__main__":
    unittest.main()

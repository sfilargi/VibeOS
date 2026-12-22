# SPDX-License-Identifier: Apache-2.0
"""Every activity Home starts carries the Home splash style.

Without a style in the options, a new task started from Home gets the app-icon splash
(frameworks/base ActivityRecord.java:7430). VibeOS Home has no icon-to-window animation, so it
asks for the solid-colour splash like Launcher3 does for launches without one
(QuickstepLauncher.java:1435-1440); see apps/Launcher/src/org/vibeos/launcher/HomeLaunchOptions.kt.
"""

from __future__ import annotations

import pathlib
import re
import unittest

VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
MAIN_ACTIVITY = VIBEOS_ROOT / "apps/Launcher/src/org/vibeos/launcher/MainActivity.kt"


def call_args(text: str, start: int) -> str:
    """Returns the text between the parentheses of the call whose '(' is at start."""
    depth = 0
    for i in range(start, len(text)):
        depth += {"(": 1, ")": -1}.get(text[i], 0)
        if depth == 0:
            return text[start + 1 : i]
    raise AssertionError("unbalanced call at %d" % start)


def top_level_arg_count(args: str) -> int:
    depth, count = 0, 1 if args.strip() else 0
    for ch in args:
        if ch in "([{":
            depth += 1
        elif ch in ")]}":
            depth -= 1
        elif ch == "," and depth == 0:
            count += 1
    if args.rstrip().endswith(","):
        count -= 1
    return count


class LauncherSplashStyleTest(unittest.TestCase):
    def test_every_start_activity_passes_options(self) -> None:
        text = MAIN_ACTIVITY.read_text()
        calls = [m.end() - 1 for m in re.finditer(r"\bstartActivity\(", text)]
        self.assertTrue(calls, "no startActivity calls found")
        for pos in calls:
            args = call_args(text, pos)
            line = text.count("\n", 0, pos) + 1
            self.assertEqual(
                top_level_arg_count(args), 2,
                "MainActivity.kt:%d starts an activity without Home launch options" % line,
            )

    def test_options_come_from_home_launch_options(self) -> None:
        text = MAIN_ACTIVITY.read_text()
        self.assertIn("HomeLaunchOptions.create(", text)
        self.assertNotIn("buildClipRevealOptions", text)
        self.assertIn("repository.openAppInfo(matched, activityOptions = buildLaunchOptions(null))", text)


if __name__ == "__main__":
    unittest.main()

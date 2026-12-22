# SPDX-License-Identifier: Apache-2.0
"""An overlay must be linked with its target's min SDK, or its versioned resources lose.

aapt2 folds version qualifiers at or below --min-sdk-version into the default config. A target
built with a lower min SDK (a mainline module) keeps them, and AssetManager2 only takes an
overlay entry whose config is equal to or better than the target's
(frameworks/base/libs/androidfw/AssetManager2.cpp:847). VibeOSPermissionRes was built with the
platform min SDK, so 130 of its 139 colors were silently ignored by PermissionController.
"""

from __future__ import annotations

import pathlib
import re
import unittest

VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
TREE_ROOT = VIBEOS_ROOT.parents[1]

# Overlays whose target is built with its own (lower) min SDK.
OVERLAY_TARGETS = {
    "ui/overlays/permission-res": (
        "packages/modules/Permission/PermissionController/Android.bp",
        "PermissionController",
    ),
}


def module_body(bp: pathlib.Path, name: str) -> str | None:
    text = bp.read_text()
    m = re.search(r'name:\s*"%s"' % re.escape(name), text)
    if not m:
        return None
    start = text.rfind("{", 0, m.start())
    depth, i = 0, start
    while i < len(text):
        depth += {"{": 1, "}": -1}.get(text[i], 0)
        if depth == 0:
            break
        i += 1
    return text[start:i]


def min_sdk_source(bp: pathlib.Path, name: str) -> str | None:
    """The module's min SDK: its explicit value, or the defaults module that sets it."""
    body = module_body(bp, name)
    if body is None:
        return None
    v = re.search(r'min_sdk_version:\s*"([^"]+)"', body)
    if v:
        return v.group(1)
    d = re.search(r"defaults:\s*\[([^\]]*)\]", body)
    names = re.findall(r'"([^"]+)"', d.group(1)) if d else []
    sdk_defaults = [n for n in names if "min-sdk" in n]
    return sdk_defaults[0] if sdk_defaults else None


class RroMinSdkTest(unittest.TestCase):
    def test_overlay_min_sdk_matches_target(self):
        for overlay, (target_bp, target_module) in OVERLAY_TARGETS.items():
            overlay_bp = VIBEOS_ROOT / overlay / "Android.bp"
            overlay_name = re.search(r'name:\s*"([^"]+)"', overlay_bp.read_text()).group(1)
            target_min = min_sdk_source(TREE_ROOT / target_bp, target_module)
            self.assertIsNotNone(target_min, f"{target_bp}: no min_sdk_version for {target_module}")
            self.assertEqual(
                min_sdk_source(overlay_bp, overlay_name),
                target_min,
                f"{overlay}: min_sdk_version must equal {target_module}'s ({target_min})",
            )


if __name__ == "__main__":
    unittest.main()

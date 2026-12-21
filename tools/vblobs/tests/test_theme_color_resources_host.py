"""Host invariant test: VibeOS theme patches and overlays must not use literal #hex colors.

AOSP code such as PermissionController Utils.applyTint() (Utils.java:719) resolves theme
color attributes (e.g. ?android:attr/colorControlNormal -> ?android:attr/textColorPrimary)
via context.getColor(typedValue.resourceId). When a theme <item> specifies a literal #hex
value instead of a @color/ resource, TypedValue.resourceId is 0 and Context.getColor(0)
throws Resources$NotFoundException at runtime.

Reference: frameworks/base/core/res/res/values/themes_material.xml (AOSP always points theme
color attributes at @color/... resources).
"""
from __future__ import annotations

import pathlib
import re
import unittest

REPO_ROOT = pathlib.Path(__file__).resolve().parents[3]
PATCHES_DIR = REPO_ROOT / "patches"
OVERLAYS_DIR = REPO_ROOT / "ui" / "overlays"

# Match any added theme <item> assigning a literal #hex color to an android:textColor* or
# android:color* attribute (or any color-like theme attribute).
LITERAL_ANDROID_COLOR_ITEM_RE = re.compile(
    r'<item\s+name="android:(textColor|color)[A-Za-z0-9_]*">#[0-9A-Fa-f]+'
)
LITERAL_ANY_COLOR_ITEM_RE = re.compile(
    r'<item\s+name="[^"]+">#[0-9A-Fa-f]+'
)


class ThemeColorResourcesHostTest(unittest.TestCase):
    def test_no_patch_adds_literal_hex_theme_color_items(self) -> None:
        violations: list[str] = []
        for patch in sorted(PATCHES_DIR.rglob("*.patch")):
            rel = patch.relative_to(REPO_ROOT)
            cur_file = ""
            for lineno, line in enumerate(
                patch.read_text(encoding="utf-8", errors="replace").splitlines(), 1
            ):
                if line.startswith("+++ b/"):
                    cur_file = line[6:].strip()
                    continue
                if not line.startswith("+") or line.startswith("+++"):
                    continue
                if LITERAL_ANDROID_COLOR_ITEM_RE.search(line) or LITERAL_ANY_COLOR_ITEM_RE.search(line):
                    violations.append(f"{rel}:{lineno} ({cur_file}): {line[1:].strip()}")
        self.assertEqual(
            violations,
            [],
            "Found literal #hex values in theme <item> attributes in patches/ "
            "(use @color/... resources so TypedValue.resourceId != 0):\n"
            + "\n".join(violations[:30]),
        )

    def test_no_overlay_uses_literal_hex_theme_color_items(self) -> None:
        violations: list[str] = []
        for xml in sorted(OVERLAYS_DIR.rglob("*.xml")):
            rel = xml.relative_to(REPO_ROOT)
            for lineno, line in enumerate(
                xml.read_text(encoding="utf-8", errors="replace").splitlines(), 1
            ):
                if LITERAL_ANY_COLOR_ITEM_RE.search(line):
                    violations.append(f"{rel}:{lineno}: {line.strip()}")
        self.assertEqual(
            violations,
            [],
            "Found literal #hex values in theme <item> attributes in ui/overlays/:\n"
            + "\n".join(violations[:30]),
        )


if __name__ == "__main__":
    unittest.main()

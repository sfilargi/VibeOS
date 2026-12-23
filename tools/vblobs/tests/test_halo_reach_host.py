"""Host invariant test: no VibeOS halo reaches more than 2 dp past its element.

Owner, 2026-12-20: "make all halos 2dp max". A halo is a black box-shadow
(`dropShadow(Shadow(radius = blur, spread = spread))`, VibeOS `blackHalo` / `floatingSurface` /
`HaloSize`, Passwords' `VibeDimens.halo*`); it reaches `blur + spread` past its element. With the
mockups' 20 dp / 14 dp halo, a drop target pill's halo dimmed the outline of the pill 12 dp
beside it on Home.

Every literal size given to a halo or a drop shadow in VibeOS Kotlin, the platform patches and
the Passwords patches must keep blur + spread <= 2 dp, except the named sizes in EXCEPTIONS. (Browser's bars live in the Browser repo on
dev1; owner 2026-12-20: "Just make it no halo at all for browser", so Browser has none since
APK #15.) Sizes passed as HaloSize constants are checked through
HaloSize itself.
"""
from __future__ import annotations

import pathlib
import re
import unittest

REPO_ROOT = pathlib.Path(__file__).resolve().parents[3]
MAX_REACH_DP = 2.0

# Halos the owner asked for one screen at a time, matched on the exact declaration.
# Owner 2026-12-22: "let's add 12dp halo to it" (the All apps title + search block),
# "we will do it one by one, as we need to be careful".
EXCEPTIONS = {
    ("ui/design/src/com/vibeos/ui/components/Halo.kt",
     "val AllAppsHeader = HaloSize(blur = 12.dp, spread = 0.dp)"): 12.0,
}

CALL_RE = re.compile(r"\b(blackHalo|floatingSurface|HaloSize|Shadow|dropShadow)\(")
SIZE_RE = re.compile(r"\b(blur|radius|spread)\s*=\s*(\d+(?:\.\d+)?)\.dp")
BITWARDEN_RE = re.compile(r"val\s+(\w*[Hh]alo)(Blur|Spread):\s*Dp\s*=\s*(\d+(?:\.\d+)?)\.dp")


def _call_args(text: str, start: int) -> str:
    """Text of the call's argument list starting at the '(' at `start` (balanced parens)."""
    depth = 0
    for i in range(start, min(len(text), start + 2000)):
        if text[i] == "(":
            depth += 1
        elif text[i] == ")":
            depth -= 1
            if depth == 0:
                return text[start : i + 1]
    return text[start : start + 2000]


def _sources() -> list[pathlib.Path]:
    files = [
        p
        for p in REPO_ROOT.rglob("*.kt")
        if "test" not in p.name.lower() and "/out/" not in str(p)
    ]
    files += sorted((REPO_ROOT / "bitwarden" / "patches").glob("*.patch"))
    files += sorted((REPO_ROOT / "patches").rglob("*.patch"))
    return files


class HaloReachTest(unittest.TestCase):
    def test_no_halo_reaches_more_than_two_dp(self) -> None:
        offenders: list[str] = []
        for path in _sources():
            text = path.read_text(encoding="utf-8", errors="replace")
            for match in CALL_RE.finditer(text):
                args = _call_args(text, match.end() - 1)
                # Only the call's own arguments: a nested call is checked on its own.
                sizes: dict[str, float] = {}
                for name, value in SIZE_RE.findall(args):
                    key = "blur" if name in ("blur", "radius") else "spread"
                    sizes.setdefault(key, float(value))
                reach = sizes.get("blur", 0.0) + sizes.get("spread", 0.0)
                rel_path = str(path.relative_to(REPO_ROOT))
                line_text = text[text.rfind("\n", 0, match.start()) + 1 : text.find("\n", match.start())]
                allowed = EXCEPTIONS.get((rel_path, line_text.strip()), MAX_REACH_DP)
                if reach > allowed:
                    line = text.count("\n", 0, match.start()) + 1
                    rel = path.relative_to(REPO_ROOT)
                    offenders.append(f"{rel}:{line}: {match.group(1)} reaches {reach:g} dp")
            pairs: dict[str, float] = {}
            for prefix, _kind, value in BITWARDEN_RE.findall(text):
                pairs[prefix] = pairs.get(prefix, 0.0) + float(value)
            for prefix, reach in pairs.items():
                if reach > MAX_REACH_DP:
                    rel = path.relative_to(REPO_ROOT)
                    offenders.append(f"{rel}: {prefix} reaches {reach:g} dp")
        self.assertEqual(
            [], offenders, "halos must reach at most 2 dp (blur + spread), owner 2026-12-20"
        )

    def test_halo_sizes_are_two_dp(self) -> None:
        halo = (REPO_ROOT / "ui/design/src/com/vibeos/ui/components/Halo.kt").read_text()
        self.assertIn("val MAX_REACH: Dp = 2.dp", halo)
        self.assertIn("val Default = HaloSize(blur = 2.dp, spread = 0.dp)", halo)
        self.assertIn("val Small = Default", halo)
        self.assertIn("val Header = Default", halo)


if __name__ == "__main__":
    unittest.main()


class HaloExceptionsTest(unittest.TestCase):
    def test_each_exception_exists_exactly_once(self) -> None:
        for (rel, decl), reach in EXCEPTIONS.items():
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertEqual(1, text.count(decl), f"{rel}: {decl}")

    def test_all_apps_drawer_alone_uses_the_12dp_halo(self) -> None:
        users = [
            str(p.relative_to(REPO_ROOT))
            for p in _sources()
            if p.suffix == ".kt" and "HaloSize.AllAppsHeader" in p.read_text(encoding="utf-8")
        ]
        self.assertEqual(["apps/Launcher/src/org/vibeos/launcher/AllAppsDrawer.kt"], users)

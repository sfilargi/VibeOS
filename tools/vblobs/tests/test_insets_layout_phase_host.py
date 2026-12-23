# SPDX-License-Identifier: Apache-2.0
"""Host invariant test: VibeOS UI must never read window insets during Compose composition.

Root cause (v41-insets-layout):
  ViewRootImpl.performTraversals (ViewRootImpl.java:4366-4368) runs
  host.dispatchAttachedToWindow() (where ComposeView composes) before dispatchApplyInsets(host).
  Compose's WindowInsetsHolder starts with zero inset values (WindowInsets.android.kt:415-433)
  and populates them on dispatchApplyInsets (WindowInsets.android.kt:683-704, 472-520).
  Readers in the layout phase (Modifier.windowInsetsPadding, Modifier.windowInsetsTopHeight,
  WindowInsets.getTop/Bottom/Left/Right inside SubcomposeLayout/Layout/draw/PaddingValues)
  invalidate layout in the same traversal -> frame 1 is right.
  Readers in composition only recompose on frame 2 -> frame 1 draws at the wrong position.
  (androidx foundation-layout WindowInsets.kt:34-39.)

This test scans all non-test Kotlin sources in vendor/vibeos/ui and vendor/vibeos/apps and fails
if any code:
  1. Calls `asPaddingValues(` (composition-phase WindowInsets -> PaddingValues reads).
  2. Calls `.getTop(`, `.getBottom(`, `.getLeft(`, or `.getRight(` on a WindowInsets value
     outside a layout/measure/draw lambda or a PaddingValues override.
  3. Accesses `rootWindowInsets` inside a `@Composable` function body.
  4. Reintroduces composition-phase inset helpers (`rememberVibeDimens`, `belowStatusBar`,
     `rememberStatusBarHeightDp`, `rememberTopDisplayCutoutRect`, `rememberDisplayCornerRadiusDp`).
"""
from __future__ import annotations

import pathlib
import re
import unittest

REPO_ROOT = pathlib.Path(__file__).resolve().parents[3]
SCAN_ROOTS = (REPO_ROOT / "ui", REPO_ROOT / "apps")

AS_PADDING_VALUES_RE = re.compile(r"\basPaddingValues\s*\(")
ROOT_WINDOW_INSETS_RE = re.compile(r"\brootWindowInsets\b")
GET_SIDE_RE = re.compile(r"([A-Za-z0-9_.)]+)\s*\.\s*get(Top|Bottom|Left|Right)\s*\(")

# Receivers whose .getTop/Bottom/Left/Right(...) calls are WindowInsets pixel reads.
INSET_RECEIVER_RE = re.compile(
    r"(WindowInsets|Insets|insets|cutout|Cutout|statusBar|StatusBar|navBar|NavBar|systemBar|SystemBar|ime|Ime)",
)

# Lambda openers that execute in the layout / measure / draw phase (not composition).
LAYOUT_MEASURE_DRAW_RE = re.compile(
    r"\b(SubcomposeLayout|Layout|MeasurePolicy|layout|drawBehind|drawWithContent|drawWithCache|Canvas)\b"
    r"|\boverride\s+fun\s+measure\b"
    r"|\boverride\s+fun\s+calculate(Top|Bottom|Left|Right)Padding\b"
)

# Nested composable lambdas inside a layout/measure lambda (e.g. SubcomposeLayout { subcompose(...) { ... } })
# switch back into composition scope.
NESTED_COMPOSABLE_LAMBDA_RE = re.compile(r"\bsubcompose\s*\(")

# Non-layout function declaration opener.
FUN_DECL_RE = re.compile(r"\bfun\s+[A-Za-z0-9_<>.]+\s*\(")


def _strip_comments_and_strings(text: str) -> str:
    """Replace Kotlin comments and string/char literals with spaces, preserving newlines."""
    out: list[str] = []
    i = 0
    n = len(text)
    while i < n:
        ch = text[i]
        nxt = text[i + 1] if i + 1 < n else ""
        # Line comment
        if ch == "/" and nxt == "/":
            while i < n and text[i] != "\n":
                out.append(" ")
                i += 1
            continue
        # Block comment (supports nesting in Kotlin)
        if ch == "/" and nxt == "*":
            depth = 1
            out.extend("  ")
            i += 2
            while i < n and depth > 0:
                if text[i] == "/" and i + 1 < n and text[i + 1] == "*":
                    depth += 1
                    out.extend("  ")
                    i += 2
                elif text[i] == "*" and i + 1 < n and text[i + 1] == "/":
                    depth -= 1
                    out.extend("  ")
                    i += 2
                else:
                    out.append("\n" if text[i] == "\n" else " ")
                    i += 1
            continue
        # Triple-quoted string
        if ch == '"' and text[i : i + 3] == '"""':
            out.extend("   ")
            i += 3
            while i < n and text[i : i + 3] != '"""':
                out.append("\n" if text[i] == "\n" else " ")
                i += 1
            if i < n:
                out.extend("   ")
                i += 3
            continue
        # Regular string literal
        if ch == '"':
            out.append(" ")
            i += 1
            while i < n and text[i] != '"':
                if text[i] == "\\" and i + 1 < n:
                    out.extend("  ")
                    i += 2
                else:
                    out.append("\n" if text[i] == "\n" else " ")
                    i += 1
            if i < n:
                out.append(" ")
                i += 1
            continue
        # Char literal
        if ch == "'":
            out.append(" ")
            i += 1
            while i < n and text[i] != "'":
                if text[i] == "\\" and i + 1 < n:
                    out.extend("  ")
                    i += 2
                else:
                    out.append(" ")
                    i += 1
            if i < n:
                out.append(" ")
                i += 1
            continue
        out.append(ch)
        i += 1
    return "".join(out)


def _line_number(text: str, pos: int) -> int:
    return text.count("\n", 0, pos) + 1


def _brace_scopes(clean: str) -> list[tuple[int, int, str]]:
    """Return a list of (open_pos, close_pos, kind) for every `{ ... }` block in `clean`.

    `kind` is one of:
      - "composable_fun": body of a `@Composable` function
      - "composable_lambda": body of a `subcompose(...) { ... }` composable lambda
      - "layout_phase": body of a layout/measure/draw lambda or PaddingValues calculate* override
      - "other": any other brace block
    """
    scopes: list[tuple[int, int, str]] = []
    stack: list[tuple[int, str]] = []
    i = 0
    n = len(clean)
    while i < n:
        ch = clean[i]
        if ch == "{":
            # Look backward up to 400 chars (stopping at previous ';' or '{' or '}') for context.
            start = max(0, i - 400)
            prefix = clean[start:i]
            # Trim to after the last unmatched statement boundary at the same level.
            last_brace = max(prefix.rfind("{"), prefix.rfind("}"), prefix.rfind(";"))
            header = prefix[last_brace + 1 :] if last_brace != -1 else prefix
            kind = "other"
            if NESTED_COMPOSABLE_LAMBDA_RE.search(header):
                kind = "composable_lambda"
            elif LAYOUT_MEASURE_DRAW_RE.search(header):
                kind = "layout_phase"
            elif FUN_DECL_RE.search(header):
                # Check if @Composable precedes this fun declaration (may span multiple lines/annotations).
                ann_start = max(0, i - 600)
                ann_window = clean[ann_start:i]
                last_block_end = ann_window.rfind("}")
                ann_header = ann_window[last_block_end + 1 :] if last_block_end != -1 else ann_window
                if "@Composable" in ann_header:
                    kind = "composable_fun"
            stack.append((i, kind))
        elif ch == "}":
            if stack:
                open_pos, kind = stack.pop()
                scopes.append((open_pos, i, kind))
        i += 1
    return scopes


def _check_expression_body_padding_override(clean: str, pos: int) -> bool:
    """True if `pos` is on the RHS of a single-expression `override fun calculate*Padding(...) = ...`."""
    line_start = clean.rfind("\n", 0, pos)
    prev_line_start = clean.rfind("\n", 0, max(0, line_start))
    snippet = clean[max(0, prev_line_start) : pos]
    return bool(
        re.search(r"\boverride\s+fun\s+calculate(Top|Bottom|Left|Right)Padding\s*\([^)]*\)\s*(?::\s*Dp\s*)?=", snippet)
    )


def _enclosing_kinds(scopes: list[tuple[int, int, str]], pos: int) -> list[str]:
    """Return enclosing scope kinds from outermost to innermost for offset `pos`."""
    enclosing = [(end - start, kind) for start, end, kind in scopes if start < pos < end]
    enclosing.sort(key=lambda item: -item[0])
    return [kind for _, kind in enclosing]


def scan_kotlin_source(text: str, rel_label: str) -> list[str]:
    """Return a list of violation descriptions for a single Kotlin source file."""
    clean = _strip_comments_and_strings(text)
    scopes = _brace_scopes(clean)
    violations: list[str] = []

    # 1. Ban `asPaddingValues(` anywhere in production ui/ and apps/ Kotlin.
    for m in AS_PADDING_VALUES_RE.finditer(clean):
        line = _line_number(clean, m.start())
        violations.append(
            f"{rel_label}:{line}: asPaddingValues() must not be used; apply WindowInsets in layout phase"
        )

    # 2. Ban WindowInsets.getTop/Bottom/Left/Right(...) outside layout/measure/draw/PaddingValues.
    for m in GET_SIDE_RE.finditer(clean):
        receiver = m.group(1)
        side = m.group(2)
        if not INSET_RECEIVER_RE.search(receiver):
            continue
        kinds = _enclosing_kinds(scopes, m.start())
        # Innermost meaningful phase wins: layout_phase is OK unless overridden by a nested
        # composable_lambda (e.g. inside subcompose(...) { ... }).
        in_layout_phase = False
        for k in kinds:
            if k == "layout_phase":
                in_layout_phase = True
            elif k == "composable_lambda":
                in_layout_phase = False
        if not in_layout_phase and not _check_expression_body_padding_override(clean, m.start()):
            line = _line_number(clean, m.start())
            violations.append(
                f"{rel_label}:{line}: {receiver}.get{side}(...) read outside layout/measure/draw phase"
            )

    # 3. Ban `rootWindowInsets` inside @Composable functions.
    for m in ROOT_WINDOW_INSETS_RE.finditer(clean):
        kinds = _enclosing_kinds(scopes, m.start())
        if "composable_fun" in kinds or "composable_lambda" in kinds:
            line = _line_number(clean, m.start())
            violations.append(
                f"{rel_label}:{line}: rootWindowInsets read inside a @Composable body"
            )

    return violations


def _production_kotlin_sources() -> list[pathlib.Path]:
    files: list[pathlib.Path] = []
    for root in SCAN_ROOTS:
        for path in sorted(root.rglob("*.kt")):
            s = str(path)
            if "/robotests/" in s or "/tests/" in s or "Test.kt" in path.name:
                continue
            # Downloaded third-party reference sources (ref/fetch.sh, gitignored): read, never built.
            if "/ref/src/" in s:
                continue
            files.append(path)
    return files


class InsetsLayoutPhaseHostTest(unittest.TestCase):
    def test_no_composition_phase_window_inset_reads_in_ui_or_apps(self) -> None:
        offenders: list[str] = []
        for path in _production_kotlin_sources():
            rel = str(path.relative_to(REPO_ROOT))
            text = path.read_text(encoding="utf-8", errors="replace")
            offenders.extend(scan_kotlin_source(text, rel))
        self.assertEqual(
            [],
            offenders,
            "Composition-phase window inset reads cause wrong first-frame placement "
            "(ViewRootImpl.java:4366-4368, WindowInsets.kt:34-39):\n" + "\n".join(offenders),
        )

    def test_design_system_keeps_dimens_pure_and_drops_composition_inset_helpers(self) -> None:
        dimens = (REPO_ROOT / "ui/design/src/com/vibeos/ui/theme/Dimens.kt").read_text(encoding="utf-8")
        theme = (REPO_ROOT / "ui/design/src/com/vibeos/ui/theme/Theme.kt").read_text(encoding="utf-8")
        screen = (REPO_ROOT / "ui/design/src/org/vibeos/design/Screen.kt").read_text(encoding="utf-8")

        self.assertNotIn("belowStatusBar", dimens)
        self.assertNotIn("rememberVibeDimens", theme)
        self.assertNotIn("asPaddingValues", theme)
        self.assertIn("fun vibeTopExtraInsets(", theme)
        self.assertNotIn("rememberStatusBarHeightDp", screen)
        self.assertNotIn("rememberTopDisplayCutoutRect", screen)
        self.assertNotIn("rememberDisplayCornerRadiusDp", screen)

    def test_scanner_catches_composition_reads_and_allows_layout_phase_reads(self) -> None:
        bad_as_padding = """
            @Composable
            fun Bad() {
                val top = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
            }
        """
        self.assertEqual(1, len(scan_kotlin_source(bad_as_padding, "Bad1.kt")))

        bad_get_top_in_composable = """
            @Composable
            fun Bad() {
                val d = LocalDensity.current
                val px = WindowInsets.statusBarsIgnoringVisibility.getTop(d)
            }
        """
        self.assertEqual(1, len(scan_kotlin_source(bad_get_top_in_composable, "Bad2.kt")))

        bad_get_top_in_subcompose_content = """
            @Composable
            fun Bad() {
                val insets = WindowInsets.displayCutout
                SubcomposeLayout { constraints ->
                    val p = subcompose("slot") {
                        val px = insets.getTop(LocalDensity.current)
                    }.map { it.measure(constraints) }
                    layout(0, 0) {}
                }
            }
        """
        self.assertEqual(1, len(scan_kotlin_source(bad_get_top_in_subcompose_content, "Bad3.kt")))

        bad_root_insets = """
            @Composable
            fun Bad() {
                val view = LocalView.current
                val cutout = view.rootWindowInsets?.displayCutout
            }
        """
        self.assertEqual(1, len(scan_kotlin_source(bad_root_insets, "Bad4.kt")))

        good_layout_reads = """
            @Composable
            fun Good() {
                val topExtra = vibeTopExtraInsets()
                SubcomposeLayout { constraints ->
                    val extraPx = topExtra.getTop(this)
                    val p = subcompose("slot") { Box(Modifier.windowInsetsPadding(topExtra)) }
                        .map { it.measure(constraints) }
                    layout(constraints.maxWidth, constraints.maxHeight) {}
                }
            }
            private class GoodPadding(private val extra: WindowInsets, private val density: Density) : PaddingValues {
                override fun calculateTopPadding(): Dp = with(density) { extra.getTop(density).toDp() }
            }
            fun readCutout(view: View) = view.rootWindowInsets?.displayCutout?.boundingRectTop
        """
        self.assertEqual([], scan_kotlin_source(good_layout_reads, "Good.kt"))


if __name__ == "__main__":
    unittest.main()

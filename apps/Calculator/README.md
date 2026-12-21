# VibeCalculator (`vendor/vibeos/apps/Calculator/`)

Standalone VibeOS v5 Calculator app (`org.vibeos.calculator`) built on `VibeDesignSystem` (`com.vibeos.ui.*`, `Theme.VibeOS`, `VibeTheme`, Inter 4.1) with zero Material dependencies and zero permissions.

## What Changed in VibeOS v5

- Replaced all legacy VibeOS Paper/Ink composables (`VibeLegacyScreen`, `Header`, `Footer`, `Key`, `Label`, `Vibe.*`) and `@style/Theme.VibeOS` with the VibeOS v5 design system (`VibeTheme`, `VibeScreen`, `ScreenHeader`, `CircleButton`, `VibeText`, `vibeTextStyle`, `snapBorderWidth`, `@style/Theme.VibeOS`, and dark system bar styling).
- Adopted the v5 `Calculator.dc.html` layout:
  - `ScreenHeader` (`104 dp`, `HeaderNav.home` closing the activity, `30 sp` ExtraLight `"Calculator"` title).
  - Display box (`top = 140 dp`, `height = 220 dp`, `24 dp` side margins): right-aligned `56 sp` ExtraLight tabular expression (`line-height: 1.1`) above a `24 sp` Light muted live preview (`= <result>`, `min-height: 30 dp`).
  - Responsive 4×5 grid (`top = 400 dp`, `14 dp` gap) of `76 dp` circular keys:
    - Row 1: `C`, `(`, `)`, `÷`
    - Row 2: `7`, `8`, `9`, `×`
    - Row 3: `4`, `5`, `6`, `−`
    - Row 4: `1`, `2`, `3`, `+`
    - Row 5: `0`, `.`, `⌫`, `=`
  - Key styling matches the mockup: `=` is filled cream (`#F4ECDB`) with black glyph (`#000000`); operators (`÷`, `×`, `−`, `+`) and functions (`C`, `(`, `)`, `⌫`) use `vibeOutline` (`#F4ECDB`, CSS-snapped `1.5 dp` = `4 px` at 3x); digits (`0`–`9`) and `.` use CSS-snapped `1.5 dp` outlines at `0.45` cream alpha (`cssCircleOutline`).
- Upgraded `CalculatorEngine.kt` to a pure, exact `BigDecimal` recursive-descent expression parser supporting parentheses, standard operator precedence, unary `+`/`−`, live preview evaluation, chaining from results, and explicit divide-by-zero / overflow / underflow reporting.

## Deviations from Mockup (`Calculator.dc.html`)

- **Initial state on launch:** Real app launches empty (`"0"` with blank preview) rather than the mockup's hardcoded sample `"12×(3+4)"` (the Robolectric pixelmatch test feeds `"12×(3+4)"` through production `CalculatorScreen` + `CalculatorEngine` to score against the mockup).
- **Exact `BigDecimal` arithmetic instead of JavaScript `Double`:** Avoids IEEE-754 decimal drift (e.g. `0.1 + 0.2 = 0.3`, `123456789012345 + 0.1 = 123456789012345.1`), caps expressions at `160` characters (stepping expression font size down gracefully above 16 chars so long results never truncate mid-number), starts a fresh calculation when a digit or `(` is typed right after `=`, and surfaces divide-by-zero / overflow / underflow warnings in `VibeTheme.colors.accent` (orange) when `=` is pressed.
- **Digit outline helper:** `Modifier.cssCircleOutline` is kept private in `CalculatorScreen.kt` because `Modifier.vibeOutline` currently has no `color` parameter; both snap `1.5 dp` via `snapBorderWidth` (`4 px` at 3x).

## Pixelmatch Score (`macan`, `1272 x 2800 px` @ `480 dpi`)

| Mockup Screen | Match (%) | Status |
|---|---:|---|
| `Calculator` | **99.29%** | **PASS** (>= 99.00%) |

## How to Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build VibeCalculator VibeCalculatorRoboTests
```

## How to Test

- **Pure-JVM `BigDecimal` expression tests and host checks (included in `./vos test`):**
  ```bash
  bash vendor/vibeos/apps/Calculator/tests/run.sh
  ./vos test
  ```
- **Host Robolectric UI & Native Graphics (RNG) screenshot tests:**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Calculator/robotests/run.sh
  ```
- **Offline containerized pixelmatch scoring against `Calculator.dc.html`:**
  ```bash
  vendor/vibeos/tools/pixelmatch/score.sh \
    --robo vendor/vibeos/apps/Calculator/robotests/run.sh \
    --test org.vibeos.calculator.CalculatorScreenshotTest \
    --out out/host/linux-x86/v5-scores/Calculator \
    Calculator
  ```

## On-Phone Checks (OnePlus 15R `macan`)

1. Launch Calculator from the launcher and verify the black `#000000` canvas, light status/navigation bar icons (`SystemBarStyle.dark`), and zero light-theme flash on cold start.
2. Enter `12×(3+4)` and confirm `= 84` appears live in muted cream, then press `=` and confirm `84` commits cleanly.
3. Verify parenthesized, decimal (`0.1+0.2`), negative (`5−12`), and long expressions render legibly with Inter 4.1 ExtraLight/Light tabular numerals and tactile `CLOCK_TICK` haptics on key taps.
4. Enter `10÷0` (no warning while typing `0` in case `.5` follows), press `=` to confirm `"Cannot divide by 0."` displays in VibeOS orange, then press `⌫` and `4` to verify recovery.
5. Verify configuration/process state restoration preserves the active expression and warning across activity recreation, and that the header back arrow (`Home`) finishes the activity cleanly.

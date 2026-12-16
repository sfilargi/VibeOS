# RamsCalculator (`vendor/vibeos/apps/Calculator/`)

Standalone RamsOS Calculator app (`org.vibeos.calculator`) built on `RamsDesignSystem` with zero Material dependencies and zero permissions.

## Design & Behaviour

- **Braun ET 66 key order:** 4 columns, 5 rows of `68 dp` round-ended keys (`9 dp` gap, `24 dp` above the empty footer):
  - Row 1: `Clear` (`183.5 dp`), `Erase`, `÷`
  - Row 2: `7`, `8`, `9`, `×`
  - Row 3: `4`, `5`, `6`, `−`
  - Row 4: `1`, `2`, `3`, `+`
  - Row 5: `0` (`183.5 dp`), `.`, `=`
- **Exact `BigDecimal` engine (`CalculatorEngine.kt`):**
  - Evaluates only when `=` is pressed (standard `×`/`÷` before `+`/`−` precedence).
  - Preserves typed figures verbatim, including trailing zeroes (`184.60`, `2 485.60`), with space-grouped thousands.
  - `Clear` waits outlined in `Rams.QuietInk` while empty and shows `Rams.RedWordOnTone` (`#A33015`) on `Rams.LightTone` when active.
  - `=` lights in `Rams.Orange` (`Rams.OnOrange` sign) only when an operator and right-hand operand are ready to compute.
  - Division by zero displays `"Cannot divide by 0."` in `Rams.Red` and recovers via `Erase` (stepping back to the expression), `Clear`, or typing a new digit.

## How to Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsCalculator RamsCalculatorRoboTests
```

## How to Test

- **Pure-JVM `BigDecimal` arithmetic tests (also run via `./vos test`):**
  ```bash
  bash vendor/vibeos/apps/Calculator/tests/run.sh
  ./vos test
  ```
- **Host Robolectric UI & 5-screen Native Graphics (RNG) golden screenshot tests:**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Calculator/robotests/run.sh
  ```

## What Is Not Done Yet

- Product wiring into `vendor/vibeos/ui/rams.mk` is handled in Phase 5 task `P5.7`.
- On-device verification on OnePlus 15R (`macan`) after Phase 5 wiring.

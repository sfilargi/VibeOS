# RamsOS SystemUI Hardware-Button Dialogs (`dialogs/`)

Implements the RamsOS **Volume sheet** (`RamsVolumeDialog.kt`, `RamsVolumeLogic.kt`) and **Power menu** (`RamsPowerMenu.kt`, `RamsPowerMenuLogic.kt`) inside `RamsSystemUILib` (`vendor/vibeos/ui/systemui/`, package `org.vibeos.rams.systemui.dialogs`), built strictly on `RamsDesignSystem` with zero Material dependencies.

## What It Is

### Volume Sheet (`RamsVolumeSheet`, `RamsVolumeDialogOverlay`, `RamsVolumeDialogViewFactory`)
- Flat `Rams.Paper` (`#F2F2F0`) card with `10 dp` corners, `1 px` `Rams.QuietInk` border, and zero shadow.
- Outer + inner horizontal insets (`12 dp + 12 dp = 24 dp`) align the `CalibratedSlider` and hearing-safety buttons pixel-for-pixel with `Grid.Margin`.
- Displays the active audio stream using RamsOS vocabulary (`"Media"`, `"Ringing"`, `"Call"`, `"Alarms"`, `"Accessibility"`, `"System"`) on a `0..100` `CalibratedSlider` with zero redundant percentage text.
- Preserves OnePlus 15R (`macan`) stepless volume resolution (patch `0007`: `STREAM_MUSIC` `0..160`, `STREAM_VOICE_CALL` `1..7`, `STREAM_RING` `0..16`, `STREAM_ALARM` `1..16`) via pure-JVM `RamsVolumeLogic.indexToScale` / `scaleToIndex`.
- Hearing-safety confirmation (`safetyWarningVisible = true`) replaces the slider inside the same card with one plain sentence and two equal `183.5 × 48 dp` round-ended `LightTone` buttons (`Cancel` / `Raise`), pausing auto-dismiss until the user responds.
- Auto-dismisses after `3 000 ms` untouched (`10 000 ms` with accessibility active), resetting on every slider drag or hardware volume key bump (`interactionGeneration`).

### Power Menu (`RamsPowerMenu`, `RamsPowerMenuViewFactory`, `RamsPowerMenuLogic`)
- Full-screen `RamsScreen` (`Rams.Paper` background, optional `StatusLineState`, `Header("Power")` with `CloseKey` at right and no `BackKey`).
- Strictly enforces the RamsOS slot map and single-filled-main-button rule:
  - `Footer` left holds the screen's **only** filled `main = true` button: `Power off` (`Rams.Red` `#B43619` fill, `Rams.Paper` word).
  - `PairRow` holds equal `183.5 × 48 dp` `LightTone` buttons: `Restart` at left, and `Lock now` (when unlocked, provisioned, and secured by PIN/password/pattern) or `Emergency call` at right.
  - When both `Lock now` and `Emergency call` are shown, `Emergency call` sits at `Footer` right as a standard `LightTone` / `Ink` button (`main = false`) so `Power off` remains the sole filled `main = true` act.
  - During `GlobalActionsComponent.handleShowShutdownUi(isReboot, reason)` (`actionInProgress = PowerAction.POWER_OFF` or `RESTART`), buttons and `CloseKey` hide and a single quiet sentence (`"Turning off…"` / `"Restarting…"`) is shown with zero spinner.

## How It Is Built

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsSystemUILib RamsDialogsRoboTests
```

## How To Test

- **Pure-JVM unit tests (run automatically by `./vos test` via `test_rams_dialogs_host.py`):**
  ```bash
  bash vendor/vibeos/ui/systemui/dialogs-tests/run.sh
  ```
- **Host Robolectric Native Graphics (RNG) Compose & screenshot tests (`1272 × 2800 px @ 480 dpi`):**
  ```bash
  ./vos shell bash vendor/vibeos/ui/systemui/dialogs-robotests/run.sh
  ```

## How To Use (P3.7 SystemUI Integration)

When `R.bool.config_vibeosRamsUiEnabled` is true:
- **Volume (`VolumeDialog` / `VolumeModule`):** Mount `RamsVolumeDialogViewFactory.create(...)` inside `VolumeDialog` (`TYPE_VOLUME_OVERLAY`), mapping `VolumeDialogSlidersInteractor` / `VolumeDialogSafetyWarningModel` into `StateFlow<RamsVolumeState>`.
- **Power menu (`GlobalActionsComponent` / `GlobalActionsDialogLite`):** Mount `RamsPowerMenuViewFactory.create(...)` in the full-screen `GlobalActions` window, computing `showLockNow` / `showEmergencyCall` via `RamsPowerMenuLogic.shouldShowLockNow` / `shouldShowEmergencyCall` and forwarding `Power off`, `Restart`, `Lock now`, and `Emergency call` to `GlobalActionsManager`, `LockPatternUtils`, and `TelecomManager`.

## What Is Not Done Yet

- Wiring `RamsVolumeDialogViewFactory` and `RamsPowerMenuViewFactory` into `SystemUI-core` (`VolumeDialog` and `GlobalActionsComponent`) behind `R.bool.config_vibeosRamsUiEnabled` happens in Phase 3 gate task `P3.7`.
- On-device verification on OnePlus 15R (`macan`) with hardware volume rockers, headphone safe-volume warning, and long-press Power button will run after `P3.7`.

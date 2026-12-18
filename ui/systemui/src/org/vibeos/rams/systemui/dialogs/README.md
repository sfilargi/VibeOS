# VibeOS v5 SystemUI Hardware-Button Dialogs (`dialogs/`)

Implements the VibeOS v5 **Power menu** (`RamsPowerMenu.kt`, mockup **`PanelPower`**) and **Volume sheet** (`RamsVolumeDialog.kt`, non-mockup v5 surface) inside `RamsSystemUILib` (`vendor/vibeos/ui/systemui/`), built strictly on `RamsDesignSystem` (`com.vibeos.ui.*`) with zero Material dependencies.

## What Changed (v5 Migration)

- **Power Menu (`RamsPowerMenu.kt`, mockup `PanelPower`):**
  - Full-screen `#000000` `VibeScreen` with `ScreenHeader("Power", nav = HeaderNav.close(onClose))` (close button hidden during system shutdown).
  - Three `92 dp` full-width swipe-right-to-confirm grooves (`80 dp` radial cream `SwipeKnob` + `26 dp` goal icon) at `150 dp` (`Power off`), `310 dp` (`Restart`), and `470 dp` (`Emergency`, gated on `state.showEmergencyCall`).
  - `Lockdown` `ListRow` at `640 dp` (gated on `state.showLockNow`), optional `Find My Device` row off by default (`showFindMyDevice = false` in live builds — no Google services).
  - Idle hint (`"Swipe a button all the way right to confirm"`) replaced on confirmation or `handleShowShutdownUi` by a spinner-free status sentence (`"Powering off…"`, `"Restarting…"`, `"Calling emergency services…"`) and `Cancel` pill when locally cancellable.
- **Volume Sheet (`RamsVolumeDialog.kt`, non-mockup v5 surface):**
  - Floating `#000000` `24 dp` rounded `vibeOutline` card (`12 dp` outer + `12 dp` inner horizontal padding aligning with the `24 dp` grid).
  - Active stream `IconBadge` + label (`"Media"`, `"Ringing"`, `"Call"`, `"Alarms"`, `"Accessibility"`, `"System"`) over a `LevelSlider` preserving `macan` stepless volume resolution (`0..160`, patch `0007`).
  - Inline hearing-safety confirmation replaces the slider with one plain sentence and `Cancel` (outlined) / `Raise` (filled cream) `PillButton`s, pausing auto-dismiss (`3 000 ms`, `10 000 ms` with accessibility).

## Deviations from Mockups

- `Find My Device` from `PanelPower.dc.html` is hidden by default (`showFindMyDevice = false`) in live builds because VibeOS ships no Google Find My Device service; enabled only in the offline mockup capture test.
- Unowned `frameworks/base` follow-up: `RamsGlobalActionsHost.kt:266` still sets a legacy `#F2F2F0` dialog window background behind the Compose view; `VibeScreen` covers it with `#000000`, but updating that line to `#000000` will remove any pre-first-frame white flash.

## Build & Test

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsSystemUILib RamsDialogsRoboTests
vendor/vibeos/ui/systemui/dialogs-robotests/run.sh
```

## On-Phone Checks

- Long-press hardware power button: verify `#000000` Power menu, swipe-right confirmation on `Power off` / `Restart` / `Emergency`, `Lockdown` action, and spinner-free shutdown sentence.
- Press hardware volume rockers: verify `#000000` outlined volume card, smooth stepless `Media` adjustment, auto-dismiss timing, and hearing-safety `Cancel` / `Raise` confirmation with wired/Bluetooth headphones.

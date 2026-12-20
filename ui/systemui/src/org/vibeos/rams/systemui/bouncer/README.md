# RamsBouncer (`org.vibeos.rams.systemui.bouncer`)

VibeOS v5 Flexiglass `Overlays.Bouncer` replacement inside `RamsSystemUILib` (`vendor/vibeos/ui/systemui/`), implementing mockup **`Pin`** plus matching v5 Password, Pattern, and SIM PIN/PUK bouncers on `RamsDesignSystem` (`com.vibeos.ui.*`) with zero Material dependencies.

## What Changed (v5 Migration)

- **PIN (`RamsPinBouncer.kt`, mockup `Pin`):** Full-bleed `#000000` `VibeScreen` with transparent `RamsStatusLine` overlay, top-left `48 dp` `ArrowLeft` back button (`top = 40.dp, start = 24.dp`), status/error readout at `top = 196.dp` (`#F26B1F` orange for errors/lockout/wipe, muted cream for StrongAuth), centred `14 dp` cream dots `20 dp` apart at `top = 250.dp` (digits never rendered or exposed to accessibility), filled `Unlock` pill at `top = 276.dp` when `>= minPinLength`, centred `280 dp` `3 × 4` keypad of `72 dp` outlined circles (`RotateCcw` reset / `0` / `Backspace` delete) at `top = 328.dp`, and bottom full-width `SwipeTrack(SwipeDirection.Right)` (`"Swipe right to make an emergency call"` / `"Swipe right to return to call"`) at `bottom = 48.dp`.
- **Password (`RamsPasswordBouncer.kt`):** Same v5 frame with `ScreenHeader`, masked `VibeTextField` (`KeyboardType.Password`, IME padding, `CharArray` zeroized in `finally`), filled `Unlock` pill, and emergency `SwipeTrack`.
- **Pattern (`RamsPatternBouncer.kt`):** Same v5 frame with `3 × 3` cream dot matrix and `2 dp` cream connectors respecting `isPatternVisible`, exact AOSP collinear skipped-dot interpolation, single-dot filtering, and emergency `SwipeTrack`.
- **SIM PIN & 3-Step SIM PUK (`RamsSimBouncer.kt`):** Same `72 dp` circular keypad and emergency `SwipeTrack` across `Enter SIM PIN`, `Enter SIM PUK`, `New SIM PIN`, and `Confirm SIM PIN`, with optional `Disable eSIM` pill and `remember(baseSim.subscriptionId)` + `syncSimFlowMetadata`.

## Deviations from Mockup

- `Pin.dc.html:30` hardcodes `left: 66px; width: 280px` on a `412 px` frame; `RamsPinBouncer` centres the `280 dp` keypad responsively (`Alignment.TopCenter` = `72 dp` on a `424 dp` viewport).
- Live builds add the filled `Unlock` pill when `>= minPinLength` digits are entered (when auto-confirm is off) and show real error/lockout/StrongAuth messages above the PIN dots.

## Build & Test

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=${VIBEOS_LUNCH:-vibeos_<device>-cp4a-userdebug} \
  ./vos build RamsSystemUILib RamsBouncerRoboTests
vendor/vibeos/ui/systemui/bouncer-robotests/run.sh
```

## On-Phone Checks

- Verify BFU Direct Boot unlock, wrong-PIN orange alert, 5-try 30-second hardware lockout persistence across reboot, automatic keypad re-enable when lockout expires, 20-second idle auto-clear, and right-swipe Emergency groove launching real `EmergencyDialer`.
- Verify Password IME focus/inset handling, Pattern visible/hidden connector toggle, and SIM PIN/PUK multi-step flow.

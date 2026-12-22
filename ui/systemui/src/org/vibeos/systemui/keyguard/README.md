# VibeLockscreen (`org.vibeos.systemui.keyguard`)

VibeOS v5 keyguard lock screen inside `VibeSystemUILib` (`vendor/vibeos/ui/systemui/`), implementing mockups **`Main`** and **`Fingerprint`** strictly on `VibeDesignSystem` (`com.vibeos.ui.*`) with zero Material dependencies.

## What Changed (v5 Migration)

- **Canvas & Palette:** Full-bleed `#000000` (`VibeScreen`), `#F4ECDB` cream ink/outlines, `#F26B1F` orange accent, Inter 4.1 ExtraLight/Light.
- **Top Clock, Date/Weather, and Count-Only Ledger (`VibeLockscreen.kt`):**
  - `96 sp` ExtraLight tabular `clockHero` centred at `top = 96.dp`.
  - Line at `top = 212.dp`: renders `weather` when supplied (mockup capture), or real formatted date + CE-gated `nextEvent` in live OS builds (no fake weather).
  - Row at `top = 252.dp`: count-only Ledger badges (`PhoneMissed` + `Message`, zero sender/message PII, Direct-Boot safe via `LedgerCountProvider`).
- **Unlock & Ultrasonic UDFPS (`UdfpsLockState`):**
  - When `UdfpsLockState.Armed(sensor)`: renders the `96 dp` dashed cream `VibeFingerprintRing` (`dashedCircleOutline`, 48 dp icon, zero touch interception) centred on HAL-reported `UdfpsSensorPixels`. Set `useMockupFingerprintPosition = true` only for offline `Fingerprint.dc.html` (`top = 494.dp`) scoring.
  - When `UdfpsLockState.NotArmed`: renders nothing. There is no unlock control (owner 2026-12-21: "swipe up without slider"): a swipe up anywhere unlocks (the scene framework's Swipe.Up action in SystemUI, or the optional full-screen upward swipe gesture), and accessibility services get the AOSP lock icon's "enter device" click action on the lock face.
- **Bottom Shortcuts:** `174 × 60 dp` left Torch (`SwipeDirection.Right`, left to right like the camera, owner 2026-12-21; wired to `FlashlightInteractor` / `CameraManager` with Camera2 multi-level torch strength) and right secure-Camera (`SwipeDirection.Right`, v5.1 `completionDelayMillis = 260` and `keyboardEnabled = true`, wired to `CameraGestureHelper.launchCamera` / `INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE` in `Scenes.Occluded`), hidden during AOD/doze (`isDozing = true`).
- **Direct Boot & Privacy Invariants Preserved:** `VibeLockscreenController.kt` remains Direct-Boot safe (zero CE access before unlock, `CalendarContract` gated on user unlock + lockscreen privacy settings + DPM + `READ_CALENDAR`, user-scoped `targetUserId` queries).

## Deviations from Mockups

- `Main.dc.html` hardcodes `left: 160px` on a `412 px` frame; `VibeLockscreen` centres the unlock groove responsively (`Alignment.TopCenter` = `166 dp` on a `424 dp` viewport).
- Live builds show real date + CE-gated next calendar event instead of sample `"54° Partly cloudy"` weather, and place the UDFPS ring at the physical ultrasonic sensor `(212 dp, 696.33 dp)` rather than `494 dp`.

## Build & Test

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=${VIBEOS_LUNCH:-vibeos_<device>-cp4a-userdebug} \
  ./vos build VibeSystemUILib VibeLockscreenRoboTests
vendor/vibeos/ui/systemui/keyguard-robotests/run.sh
```

## On-Phone Checks

- Verify pure `#000000` lock screen with `#F4ECDB` `96 sp` clock, count-only Ledger badges in BFU Direct Boot, and zero PII before FBE unlock.
- Verify ultrasonic UDFPS ring aligns with hardware sensor on screen-on and AOD (`isDozing = true` hides the Torch and Camera grooves).
- Verify a swipe up anywhere on the lock face opens the v5 Bouncer (there is no unlock groove), swipe-right on the left groove toggles Torch (respecting thermal lockout), and swipe-right opens secure Camera without unlocking.

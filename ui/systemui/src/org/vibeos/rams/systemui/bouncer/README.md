# RamsBouncer (`org.vibeos.rams.systemui.bouncer`)

RamsOS Flexiglass `Overlays.Bouncer` replacement inside `RamsSystemUILib` (Phase 3, Task P3.5).
Implements all four AOSP 17 keyguard authentication challenges strictly on `RamsDesignSystem`
with zero Material dependencies and full AOSP security parity:

- **PIN (`RamsPinBouncer.kt`):** matches `PinMockup` (`colour-code.png`) — `RamsStatusLine(showTime = true)`,
  `Header("Enter your PIN", back = "Lock")`, centred `16 dp` `Rams.Ink` dots (`8 dp` spacing, digits never shown),
  red error/lockout/wipe readout, unified 5-row round-ended `68 dp` `Keypad(starHash = false)`, and `Footer`
  with solid Braun leaf-green `Emergency call` (or `Return to call`) at left and `Unlock ↑` at right
  (idle outline until `>= 4` digits and unlocked, then active `LightTone`/`Ink` body).
- **Password (`RamsPasswordBouncer.kt`):** `Header("Enter your password", back = "Lock")`, masked filled `Field`
  automatically focused onto `directBootAware` `RamsKeyboard` (`KeyboardType.Password`, suppressing clipboard
  and word suggestions), IME inset handling, and immediate `CharArray` zeroization.
- **Pattern (`RamsPatternBouncer.kt`):** `Header("Draw your pattern", back = "Lock")`, centred `3 × 3`
  monochrome `Rams.Ink` dot matrix with `2 dp` `Rams.Ink` connector lines, honouring
  `LockPatternUtils.isVisiblePatternEnabled`, exact AOSP collinear skipped-dot interpolation, single-dot false-tap
  filtering, and 4-dot minimum check.
- **SIM PIN & 3-Step SIM PUK (`RamsSimBouncer.kt`):** same `PinMockup` frame across `Enter SIM PIN`,
  `Enter SIM PUK` → `New SIM PIN` → `Confirm SIM PIN`, wired to `SimBouncerInteractor` /
  `TelephonyManager.supplyIccLockPin` & `supplyIccLockPuk`, `KeyguardUpdateMonitor.reportSimUnlocked(subId)`,
  and optional `Disable eSIM` secondary act when `isLockedEsim` is true.

## Security Guarantees
- **Direct Boot (BFU) safe:** zero Credential-Encrypted (CE) storage access.
- **Credential zeroization:** `RamsBouncerHost` delegates authentication to SystemUI's
  `BouncerInteractor.authenticate` (which calls `credential.zeroize()` and delayed GC), and
  `RamsPasswordBouncer` / `RamsBouncerHost` overwrite transient `CharArray` buffers in `finally`.
  The standalone `RamsBouncerSecurityController` was deleted (W-35); host Robolectric test
  doubles live strictly under `bouncer-robotests/`.
- **Framework lockout persistence:** reads lockout deadlines exclusively from
  `AuthenticationInteractor.lockoutEndTime` / `LockPatternUtils.getLockoutEndTime` against monotonic
  `SystemClock.elapsedRealtime()`, disabling all touch and hardware-key credential input until expiry.
- **StrongAuth enforcement:** evaluates exact `LockPatternUtils.StrongAuthTracker` flags
  (`STRONG_AUTH_REQUIRED_AFTER_BOOT`, timeout, lockdown, lockout, DPM) matching `ALLOWING_BIOMETRIC`.
- **20-second touch-inactivity timeout:** clears buffered input and dismisses back to `Scenes.Lockscreen`.

## Build & Test
```bash
# Build RamsSystemUILib and Robolectric RNG test suite for macan
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsSystemUILib RamsBouncerRoboTests

# Run pure-JVM security logic tests (also run by ./vos test)
./vos shell bash vendor/vibeos/ui/systemui/bouncer-tests/run.sh

# Run host Robolectric Native Graphics (RNG) screenshot + security tests (424 x 933 dp, 480 dpi)
./vos shell bash vendor/vibeos/ui/systemui/bouncer-robotests/run.sh

# Run full host test suite
./vos test
```

## Integration (`P3.7`)
`RamsSystemUILib` is intentionally decoupled from `SystemUI-core` to prevent a circular Soong
dependency. In Task `P3.7` (`0021-systemui-rams-surfaces.patch`), `BouncerOverlay.kt` implements
`RamsBouncerBridge` by delegating to `AuthenticationInteractor`, `BouncerOverlayContentViewModel`,
`SimBouncerInteractor`, `DeviceUnlockedInteractor`, and `BouncerActionButtonInteractor`, and mounts
`RamsBouncer(bridge = ..., statusInputs = ...)` when `R.bool.config_vibeosRamsUiEnabled` is `true`.

## Not Done Yet
- Wiring `RamsBouncer` into `SystemUI-core`'s Flexiglass `BouncerOverlay.kt` (owned by Task `P3.7`).
- On-device verification on OnePlus 15R (`macan`) across Direct Boot BFU unlock, persistent hardware
  lockout across reboot, Weaver/Gatekeeper FBE CE unlock, SIM PIN/PUK unlock, and EmergencyDialer.

# RamsSystemUILib (`vendor/vibeos/ui/systemui/`)

Modular RamsOS SystemUI surfaces built strictly on `RamsDesignSystem` (`org.vibeos.rams.design`) with zero Material dependencies. Linked into `SystemUI-core` in Phase 3 gate task `P3.7` behind `R.bool.config_vibeosRamsUiEnabled`.

`RamsSystemUILib` compiles with `platform_apis: true` and intentionally does **not** depend on `SystemUI-core` (avoiding a circular Soong dependency). Each surface exposes stateless composables, Direct-Boot-safe Android platform controllers, and lightweight bridge state models that `SystemUI-core`'s thin P3.7 hooks wire to Flexiglass scenes and interactors.

## Surfaces

### `statusbar` — `RamsStatusLine` (P3.2)

Replaces the stock Android status bar icons across the OS (`StatusBarRoot` replacement):

- **Files:**
  - `src/org/vibeos/rams/systemui/statusbar/RamsStatusLineLogic.kt` — Pure-JVM notice priority, `1.3x` font-scale date shortening and time yield, call-duration formatting, Lockscreen/Home visibility suppression, and cutout-split geometry math.
  - `src/org/vibeos/rams/systemui/statusbar/RamsStatusLineController.kt` — Direct-Boot-safe live Android observer (`ACTION_BATTERY_CHANGED`, `Settings.Global.AIRPLANE_MODE_ON` + `ACTION_AIRPLANE_MODE_CHANGED`, `ConnectivityManager` default network `NET_CAPABILITY_INTERNET`, `TelecomManager.isInCall`, clock ticks) plus `openControls()` (`StatusBarManager.expandSettingsPanel()`) and `returnToCall()` (`TelecomManager.showInCallScreen(false)`).
  - `src/org/vibeos/rams/systemui/statusbar/RamsStatusLine.kt` — Stateless `RamsStatusLine`, live `LiveRamsStatusLine`, and `RamsStatusLineViewFactory.create(...)` for P3.7 `StatusBarRootFactory`.
- **Behaviour (`guidelines/components/StatusLine/README.md`):**
  - Two text halves flanking `displayCutout.boundingRectTop` with `8 dp` clearance each side and `24 dp` horizontal margins in the `47 dp` (`Device.HoleCentre * 2`) cutout band (`Grid.Top = 59 dp`).
  - Left half: `14 sp` Medium tabular time + `14 sp` Regular `QuietInk` date (`Sun 13 Dec` → `13 Dec` → `13` under `font_scale = 1.3`), replaced by `Ink` `"Flight mode"` or `"No connection"` (notice keeps full words and time gives way if space is tight). Omitted on Lockscreen and RamsLauncher Home face.
  - Right half: silent when normal (zero icons for Wi-Fi, signal, battery > 20%, charging, or notifications); `"Battery 18%"` in `QuietInk` when `<= 20%` and not charging; `"Battery 7%"` in `Rams.Red` when `<= 10%` and not charging; `"On a call  06:02"` in `Rams.Green` (`14 sp` Medium tabular) when a call continues in the background (tapping returns to the call via `TelecomManager.showInCallScreen(false)`).
  - Tapping anywhere (outside the green call notice) or pulling down anywhere on the line opens Controls (`Scenes.QuickSettings`).

## Building

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsSystemUILib RamsStatusLineRoboTests
```

## Testing

- **Pure-JVM host tests (also run automatically by `./vos test`):**
  ```bash
  ./vos shell bash vendor/vibeos/ui/systemui/statusbar-tests/run.sh
  ```
- **Host Robolectric Native Graphics (RNG) Compose & golden screenshot tests (`1272 x 2800 px @ 480 dpi`):**
  ```bash
  ./vos shell bash vendor/vibeos/ui/systemui/statusbar-robotests/run.sh
  ```

## Usage (P3.7 `StatusBarRootFactory` hook)

When `context.resources.getBoolean(R.bool.config_vibeosRamsUiEnabled)` is true in `StatusBarRootFactory.create(...)`:

1. Map `OngoingCallInteractor.ongoingCallState` to `StateFlow<OngoingCallBridgeState?>` (`isInCall`, `startTimeMs`, `isCallUiVisible`, optional `onReturnToCall`).
2. Pass `isLockscreenVisible` (from `KeyguardInteractor` / Flexiglass scene) and `isHomeFaceVisible` (top activity == `org.vibeos.launcher/.MainActivity`) as `StateFlow<Boolean>`.
3. Mount `RamsStatusLineViewFactory.create(...)` (or compose `LiveRamsStatusLine` directly inside `StatusBarRoot`), forwarding `onOpenControls` / `onPullDownControls` to Flexiglass `Scenes.QuickSettings` (or `ShadeInteractor`).

## What Is Not Done Yet

- `controls` (`RamsControlsSheet` — P3.3), `keyguard` (`RamsLockscreen` — P3.4), `bouncer` (`RamsBouncer` — P3.5), and `dialogs` (`RamsVolumeDialog` / `RamsPowerMenu` — P3.6) are built in parallel Phase 3 tasks.
- Wiring `RamsSystemUILib` into `SystemUI-core` via gated patch `0021-systemui-rams-surfaces.patch` and enabling `R.bool.config_vibeosRamsUiEnabled` in `VibeOSRamsSystemUIRes` happens in Phase 3 gate task `P3.7`.
- On-device verification on OnePlus 15R (`macan`) will run after `P3.7` wires the surfaces into `SystemUI`.

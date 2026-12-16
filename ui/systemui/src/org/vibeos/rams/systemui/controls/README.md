# RamsControls (`org.vibeos.rams.systemui.controls`, Task P3.3)

System-wide RamsOS pull-down **Controls** surface inside `RamsSystemUILib` (`vendor/vibeos/ui/systemui/`), built strictly on `RamsDesignSystem` with zero Material dependencies.

## What It Is

Replaces Android's Quick Settings shade and notification pull-down panel across the OS with the settled RamsOS Controls sheet (`ControlsMockup`, `Screens.kt:231-252`, plus the owner's Auto-brightness switch):

- **1:1 pull-down sheet & scrim (`RamsControlsSheet.kt`):**
  - Slides down 1:1 from the top over a `0.22f` `Rams.Ink` dimmed scrim (`RAMS_CONTROLS_SCRIM_ALPHA`), keeping the underlying screen in view.
  - Dismisses in `200 ms` (`Motion.standard()`) on scrim tap, `CloseKey`, system `Back` (`onPreviewKeyEvent` / `dispatchKeyEvent`), or upward drag/fling.
  - Exposes `RamsControlsContent` (stateless panel body), `RamsControlsSheet` (`DrawerState`-driven overlay), `RamsControlsSheetFrame` (progress-driven Flexiglass scene host for `Scenes.QuickSettings` / `Scenes.Shade`), `LiveRamsControlsSheet`, and `RamsControlsViewFactory`.
- **Controls & Hardware Integration (`RamsControlsController.kt`, `RamsControlsLogic.kt`):**
  - `DeviceFacts` (`"Battery 100%, charging  ·  Wi-Fi"`): live sticky battery broadcast + active default network transport (`Wi-Fi`, `Mobile data`, `Cable`, `Flight mode`, `No connection`).
  - `Brightness` `CalibratedSlider`: binds to `DisplayManager` `BrightnessInfo` / `setBrightness()` (or P3.7 `ScreenBrightnessInteractor` via `RamsControlsSystemBridge`), matching linear slider patch `0002` when `ro.vibeos.display.brightness_slider_linear=true` (`macan`) and AOSP's HLG curve otherwise; dragging never forcibly disables Auto-brightness.
  - `Auto-brightness` `SwitchRow` (owner requirement): toggles `Settings.System.SCREEN_BRIGHTNESS_MODE` (`"Adjusts to the light around you"` / `"Set by hand"`).
  - `Media` `CalibratedSlider`: binds to `AudioManager.STREAM_MUSIC` across native `[min, max]` (`0..160` stepless range from patch `0007` on `macan`).
  - `Silence` `SwitchRow`: priority-only Do Not Disturb via `NotificationManager.setZenMode(ZEN_MODE_IMPORTANT_INTERRUPTIONS)` (`"Only people and alarms may interrupt"` / `"Everything may interrupt"`).
  - `Torch` `SwitchRow`: binds to `CameraManager` (or P3.7 `FlashlightInteractor`), preserving `macan` Oplus persisted multi-level strength (`Settings.Secure.flashlight_strength_level` via `turnOnTorchWithStrengthLevel`, patch `0009`) and thermal lockout (`Settings.System.flashlight_hide_icon` on user 0 -> `"Unavailable, phone is too warm"`, patch `0019`).
  - `Internet` `PageRow`: launches `org.vibeos.settings.ACTION_INTERNET` (`RamsSettings`, P4.1) with fallback to `Settings.Panel.ACTION_INTERNET_CONNECTIVITY` / `Settings.ACTION_WIRELESS_SETTINGS`.
  - `Flight mode` `SwitchRow`: privileged `ConnectivityManager.setAirplaneMode(enabled)` (`"Calls and messages arrive"` / `"All radios off"`).
  - `Bluetooth` `PageRow`: launches `org.vibeos.settings.ACTION_BLUETOOTH` (`RamsSettings`, P4.1) with fallback to `Settings.ACTION_BLUETOOTH_SETTINGS`.
- **Shared Expansion Hook (`RamsControlsTrigger`, `RamsControlsExpandReceiver`):**
  - `RamsLauncher`'s Home `Controls` button and `RamsStatusLine` both call `StatusBarManager.expandSettingsPanel()` (reaching Flexiglass `Scenes.QuickSettings` via `CommandQueue.animateExpandSettingsPanel()`), with `ACTION_EXPAND_CONTROLS` (`STATUS_BAR`-protected) broadcast fallback for non-Flexiglass/overlay callers.

## Building

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsSystemUILib RamsControlsRoboTests
```

## Testing

- Pure-JVM host unit tests (also executed automatically by `./vos test` via `tools/vblobs/tests/test_rams_controls_host.py`):
  ```bash
  ./vos shell bash vendor/vibeos/ui/systemui/controls-tests/run.sh
  ```
- Host Robolectric Native Graphics (RNG) Compose, interaction, controller, and `1272 x 2800` golden screenshot tests:
  ```bash
  ./vos shell bash vendor/vibeos/ui/systemui/controls-robotests/run.sh
  ```

## Usage (P3.7 `SystemUI` Hook)

Inside `QuickSettingsScene` / `ShadeScene` when `R.bool.config_vibeosRamsUiEnabled` is `true`:

1. Construct a `RamsControlsSystemBridge` forwarding `onSetTemporaryBrightnessPercent` / `onSetBrightnessPercent` to `ScreenBrightnessInteractor`, `onSetTorch` to `FlashlightInteractor.setEnabled`, `onSetSilence` to `ZenModeController.setZen`, and `onStartActivity` to `ActivityStarter.postStartActivityDismissingKeyguard`.
2. Stream `RamsControlsBridgeOverrides` from `ScreenBrightnessInteractor.gammaBrightness`, `FlashlightInteractor.state` (mapping `FlashlightModel.Unavailable.Temporarily.HighTemperature` -> `TorchUnavailableReason.HighTemperature`), and `ZenModeController`.
3. Render `LiveRamsControlsSheet(onClose = { shadeInteractor.collapseQuickSettingsShade(...) }, bridge = ..., overridesFlow = ...)`.

## What Is Not Done Yet

- Wiring `LiveRamsControlsSheet` into `SystemUI-core`'s `QuickSettingsScene` / `ShadeScene` behind `R.bool.config_vibeosRamsUiEnabled` happens in Phase 3 gate task `P3.7`.
- `RamsSettings`'s dedicated `ACTION_INTERNET` and `ACTION_BLUETOOTH` pages land in `P4.1` (until then, Controls falls back cleanly to system connectivity/Bluetooth settings).
- Live on-device verification on OnePlus 15R (`macan`) runs once `P3.7` wires `RamsSystemUILib` into `SystemUI`.

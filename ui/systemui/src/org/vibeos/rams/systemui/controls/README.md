# RamsControls (`org.vibeos.rams.systemui.controls`)

VibeOS v5 pull-down Quick Settings & Notification Shade surface inside `RamsSystemUILib` (`vendor/vibeos/ui/systemui/`), implementing mockups **`PanelShade`**, **`PanelExpanded`**, **`PanelEdit`**, **`PanelInternet`**, and **`PanelBluetooth`** strictly on `RamsDesignSystem` (`com.vibeos.ui.*`) with zero Material dependencies.

## What Changed (v5 Migration)

- **Five v5 Panel Surfaces (`VibePanelScreens.kt`, `VibePanelModels.kt`):**
  - `PanelShade`: `52 sp` clock, date, Wi-Fi/battery status, 6 round `56 dp` tiles with `6 dp` orange active `AccentDot`, centred grabber bar to expand, scrolling `24 dp` outlined notification cards with CSS border-box snapped padding (`snappedOutlineInset()`), and bottom `Manage` / `Clear all` pills.
  - `PanelExpanded`: `34 sp` clock + date + status, responsive `Brightness` `LevelSlider` (preserving `macan` linear slider curve patch `0002`), 2-column grid of `64 dp` pill tiles, optional `Now playing` media card (only when real media is present), and bottom `Edit` / page dots / `Settings` / `Power` circular buttons.
  - `PanelEdit`: `ScreenHeader("Edit tiles")` with `Done` pill, 4-column `Active` and `Available` `60 dp` tile grids with `22 dp` cream remove/add badges, persisted to Direct-Boot-safe Device Encrypted storage (`createDeviceProtectedStorageContext()`).
  - `PanelInternet` & `PanelBluetooth`: bottom-aligned `32 dp` rounded outlined sheets with `Mobile data` / `Wi-Fi` / `Bluetooth` `SwitchRow`s, live network/device rows with orange connected dot, `See all networks` / `Pair new device`, `Settings`, and `Done`.
- **Owner-Required Page 2 (`RamsControlsSheet.kt`):** Tapping the page dots switches to Page 2 showing `Auto-brightness` (`SwitchRow`, full row clickable) and stepless `Media` volume (`LevelSlider`, `0..160` patch `0007`).
- **Real Hardware Wiring (`RamsControlsController.kt`):** Wired `Brightness`, `Auto-brightness`, `Media`, `Torch` (Oplus multi-level strength & thermal lockout), `Do Not Disturb`, `Auto-rotate`, `Battery Saver`, `Airplane mode`, `Location`, `Night Light`, `Wi-Fi`, `Mobile data`, `Bluetooth`, `Settings`, `Notifications settings`, and `Power menu` (`WindowManagerGlobal.getWindowManagerService().showGlobalActions()`).

## Deviations from Mockups

- `PanelShade.dc.html` hardcodes `left: 182px` on its grabber and `PanelExpanded.dc.html` hardcodes `W = 340px` on its brightness slider for a `412 px` frame; shipped screens stay responsive to `424 dp` (`macan`).
- `Hotspot`, `Screen record`, and `Cast` tiles open Internet/Settings until SystemUI exposes their controllers through `RamsControlsSystemBridge`; `Now playing` and `PanelShade` notification lists are empty unless real data is supplied (no fake items).

## Build & Test

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsSystemUILib RamsControlsRoboTests
vendor/vibeos/ui/systemui/controls-robotests/run.sh
```

## On-Phone Checks

- Pull down from status bar and verify `Brightness` slider linearity, tile toggles (`Torch` thermal lockout, `DND`, `Auto-rotate`, `Battery Saver`, `Airplane mode`, `Location`, `Night Light`), `Internet` and `Bluetooth` sheets, `Edit tiles` persistence across reboot, Page 2 `Auto-brightness` + stepless `Media` slider, and `Power` / `Settings` buttons.

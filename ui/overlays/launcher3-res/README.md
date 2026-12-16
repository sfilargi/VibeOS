# VibeOSRamsLauncher3Res

Static product Runtime Resource Overlay (RRO) targeting `com.android.launcher3` (`Launcher3QuickStep`) at priority `980`.

## What it does
Implements `DECISION-4` Option A (headless QuickStep for gesture navigation + Paper-styled Recents while `RamsLauncher` owns `ROLE_HOME`), paired with `vendor/vibeos/patches/packages/apps/Launcher3/0001-rams-headless-quickstep.patch`:

- Enables `config_rams_headless_quickstep = true` so `RecentsActivity` and `RecentsSurfaceManager` always use the light `AppTheme.DarkText` theme (dark status/navigation icons on `#F2F2F0` Paper, ignoring dark mode and wallpaper hints), keep depth/blur at `0`, stay on `OverviewBlurFallbackStyle`, and suppress `SPLIT_SELECT` and `SAVE_APP_PAIR` shortcuts in Recents.
- Overrides `customColorSurfaceEffect0Fallback`, `overview_scrim_blur`, and `launcher_scrim_color` to opaque `#FFF2F2F0` (`Rams.Paper`) in both day and `-night` qualifiers so `ScrimView.isFullyOpaque()` disables cross-window blur and Recents sits on flat Paper.
- Sets `materialColorSurfaceBright` (`Clear all`, `Screenshot`, and task chips) to `#FFDBDBD9` (`Rams.LightTone`) with `#FF262626` (`Rams.Ink`) labels via `overview_button.xml` and `materialColorOnSurface`, and clears the decorative 12-sided cookie shape behind empty Recents (`overview_empty_recents_background_color.xml`).
- Sets `max_depth_blur_radius_enhanced = 0dp`, `config_wallpaperMaxScale = 1.0`, `reduce_workspace_blur_usage = true`, `config_widgets_enabled = false`, and `config_notification_dots_enabled = false`.
- Contains zero `<style>` overrides so AOSP style bags in `Launcher3QuickStep` remain 100% intact.

The companion patches (`0001-rams-headless-quickstep.patch` and `0002-Launcher3-gate-QuickstepLauncher-HOME-priority-to-Ra.patch`) lower `QuickstepLauncher`'s `CATEGORY_HOME` priority to `-500` (between `RamsLauncher` at `10` and `Settings/.FallbackHome` at `-1000`) exclusively on RamsOS builds via `AndroidManifest-rams.xml` gated by `soong_config_variable("vibeos", "rams_ui")` (leaving non-RamsOS targets on stock `AndroidManifest.xml` priority `0`), while keeping `TouchInteractionService` (`ACTION_QUICKSTEP_SERVICE`) and `com.android.quickstep.RecentsActivity` (`config_recentsComponentName`) active.

## How to build
```sh
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug ./vos build Launcher3QuickStep VibeOSRamsLauncher3Res vibeos-removed-apps
```

## How to use
Not yet wired into `vendor/vibeos/ui/rams.mk`; task `P2.6` adds `VibeOSRamsLauncher3Res` alongside `RamsLauncher` and `RamsKeyboard`. Once installed on a device, verify with:
```sh
adb shell cmd overlay list com.android.launcher3
adb shell cmd role get-role-holders android.app.role.HOME
```
Expected: `org.vibeos.overlay.rams.launcher3res` is `[x]` enabled, `ROLE_HOME` resolves to `org.vibeos.launcher`, bottom swipe-up returns to `RamsLauncher`, and swipe-up-and-hold opens flat Paper-styled Recents without blur or split actions.

## What is not done yet
- Task `P2.6` wires `VibeOSRamsLauncher3Res` into `vendor/vibeos/ui/rams.mk`.
- On-device verification of gesture swipe-up-to-home and Paper-styled Recents runs after `P2.6`.

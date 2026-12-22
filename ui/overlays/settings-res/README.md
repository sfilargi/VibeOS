# VibeOSSettingsRes

Static product Runtime Resource Overlay (`com.android.settings`, priority `980`) for VibeOS v5.

## What is themed and how

VibeOS keeps the platform in light mode (`MODE_NIGHT_NO`, `config_defaultNightMode = 1`) so third-party apps keep their light themes (using the v5 Warm Cream Paper light palette in `VibeOSFrameworkRes` `system_*_light`), while every VibeOS-drawn system surface — including every AOSP Settings surface reached from VibeOS (`org.vibeos.settings` handoffs and external `android.settings.*` deep links) — explicitly resolves the VibeOS v5 dark palette:

| Token | Hex | Role |
|---|---|---|
| Background / Canvas | `#FF000000` | Page background, surface, surfaceContainer, surfaceBright |
| Content / Cream | `#FFF4ECDB` | Primary text, icons, filled controls, active switch tracks |
| Muted (70% cream) | `#B3F4ECDB` | Secondary text, outlines, inactive icons |
| Hairline (35% cream) | `#59F4ECDB` | Dividers, outlineVariant |
| Tint (14% cream) | `#FF22211F` | Containers, cards, dialogs, switches off-track, fixed surfaces |
| Artwork (20% cream) | `#FF312F2C` | Fixed-dim surfaces, off switch thumb |
| Accent / Error Orange | `#FFF26B1F` | Tertiary accents, errors, links, activated controls, switch thumb on |

All overrides are pure scalar `<color>` resources (448 total, **zero `<style>` overlays** to avoid Android RRO full-style-bag replacement regressions), identical across day and night qualifiers:

1. **Classic `PreferenceFragment` pages (`res/values/colors.xml`, `res/values-night/colors.xml`)**
   - Overrides `settingslib_materialColor*`, `settingslib_colorSurface*`, `settingslib_dialog_*`, `settingslib_spinner_*`, `settingslib_list_divider_color`, switch tokens, Safety Center (`sc_materialColor*`), and homepage icon tints.
   - Overrides `materialColor*` (67 Material semantic aliases from `frameworks/libs/systemui/dynamiccolors`, used by `Theme.Settings`, `Theme.Settings.Expressive`, `themes_suw.xml`, and cards) so they no longer resolve through `ThemeManagerService`'s light-lavender `android:dynamic_<userId>` fabricated framework overlay.
2. **SPA Compose & API 34+ `SettingsTheme` pages (`res/values-v34/colors.xml`, `res/values-night-v34/colors.xml`)**
   - Overrides all 80 `m3_sys_color_dynamic_light_*`, `m3_sys_color_dynamic_dark_*`, and `m3_sys_color_dynamic_*_fixed*` resources from `com.google.android.material` (`material-1.14.0` `values-v34`), plus all `settingslib_materialColor*`, `settingslib_text_color_*`, and `settingslib_track_off_color` tokens from `SettingsLib/SettingsTheme` (`values-v34`) so `AssetManager2` config precedence (`values-v34` over `values`) never falls back to `system_*_light` Warm Cream Paper in `MODE_NIGHT_NO`.
   - Paired with `frameworks/base` patch (`SettingsLib/Spa`: `MaterialColors.kt`, `BrowseActivity.kt`, `LottieColorUtils.kt`), which resolves `SettingsTheme`'s Material 3 `ColorScheme` on API 34+ through the host package's `m3_sys_color_dynamic_*` resources (defaulting to `@android:color/system_*` on stock AOSP) instead of directly reading `android.R.color.system_*`, and derives dark edge-to-edge system-bar contrast and Lottie color mapping from the resolved `surfaceContainer` luminance.
3. **Biometric & credential SetupDesign/Glif flows (`res/values/colors.xml`, `res/values-night/colors.xml`)**
   - Overrides `sud_color_*`, `sud_system_*`, `sud_glif_*`, `biometric_enroll_*`, `fingerprint_enrollment_*`, `sfps_enrollment_*`, and `udfps_*` for `BiometricEnrollActivity` (`GlifTheme.Light`), `ChooseLockGeneric`, and expressive dialogs.
4. **No collisions**: zero overlapping keys with `device NFC settings overlays` (`priority="950"`), `device display overlays`, or `device face overlays`.
5. **Launcher icon**: hiding AOSP `com.android.settings/.Settings`'s launcher alias is performed once per user by `VibeSettings`'s `SettingsLauncherMigrationReceiver`.

## AOSP references

- `frameworks/base/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/framework/theme/SettingsTheme.kt:34` (`isSystemInDarkTheme()` -> `materialColorScheme(isDarkTheme)`)
- `frameworks/base/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/framework/theme/MaterialColors.kt:32-44` (host-package `m3_sys_color_dynamic_*` resolution on API 34+)
- `frameworks/base/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/framework/BrowseActivity.kt:83-94` (`enableEdgeToEdge` dark system bars when `isDarkSurfaceContainer(this)` is true)
- `frameworks/base/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/widget/ui/LottieColorUtils.kt:103` (luminance-based dark Lottie guard)
- `frameworks/base/packages/SettingsLib/SettingsTheme/res/values-v34/colors.xml` & `values-night-v34/colors.xml` (`settingslib_materialColor*` pattern)
- `build/release/aconfig/cp4a/android.server/enable_theme_service_flag_values.textproto:4` & `frameworks/base/services/java/com/android/server/SystemServer.java:2493-2497` (`ThemeManagerService` supersedes SystemUI's `ThemeOverlayController` / `flag_monet`)
- `frameworks/base/services/core/java/com/android/server/theming/ThemeOverlayHelper.java:326-386` & `frameworks/base/services/core/java/com/android/server/om/OverlayManagerServiceImpl.java:646-648` (`android:dynamic_<userId>` fabricated overlay at `OverlayConfig.DEFAULT_PRIORITY = Integer.MAX_VALUE` overrides static `android` RROs)
- `prebuilts/sdk/current/androidx/m2repository/androidx/compose/material3/material3-android/1.5.0-alpha25/material3-android-1.5.0-alpha25-sources.jar` (`DynamicTonalPalette.android.kt:308-393, 453-541`)
- `prebuilts/sdk/current/extras/material-design-x/com/google/android/material/material/1.14.0/material-1.14.0.aar` (`res/values-v34/values-v34.xml`)

## How it is built and tested

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_<device>-cp4a-userdebug \
  ./vos build VibeOSSettingsRes SpaLib Settings VibeOSSettingsResRoboTests

bash vendor/vibeos/ui/overlays/settings-res/robotests/run.sh
./vos test
```

Host Robolectric tests (`VibeOSSettingsResRoboTests`, never shipped in `PRODUCT_PACKAGES`) verify that `SettingsTheme` and `BrowseActivity` (App notifications, App info, All apps) resolve the v5 dark palette and dark system-bar contrast in system light mode (`notnight`), match in night mode, and leave classic `SettingsLib` tokens unchanged.

## On-phone checks

1. Confirm overlay is enabled on `com.android.settings`:
   ```bash
   adb shell cmd overlay list com.android.settings
   ```
2. Open **Notifications -> App notifications** (or `adb shell am start -a android.settings.ALL_APPS_NOTIFICATION_SETTINGS`): verify pure `#000000` black canvas, `#F4ECDB` cream text/icons, `#22211F` containers, and light/readable status bar icons.
3. Open **Apps -> tap any app** (App info, or `adb shell am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:org.vibeos.launcher`): verify pure `#000000` black background, cream text, dark action buttons, and light status bar icons.
4. Open **Apps -> See all apps** (`MANAGE_ALL_APPLICATIONS_SETTINGS`), **Connected devices -> Printing** (`ACTION_PRINT_SETTINGS`), and **Apps -> Special app access** (`MANAGE_OVERLAY_PERMISSION` / `MANAGE_ALL_FILES_ACCESS_PERMISSION`): verify all SPA pages are dark.
5. Open classic pages (**Network -> VPN**, **Display -> Screen color temperature**, **Sound**, **More settings**, **Lock -> Change PIN / Fingerprint**): verify all remain dark with zero light-lavender bleed.
6. Verify a third-party light-mode app is unaffected (platform remains in `MODE_NIGHT_NO`).

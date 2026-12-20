# RamsDesignSystem (`vendor/vibeos/ui/design`) — VibeOS v5 Design System

Shared Jetpack Compose design system library (`RamsDesignSystem`, module name retained for compatibility) and Soong Compose build defaults (`RamsCompose-defaults`) for **VibeOS v5** on AOSP 17. Runtime layout adapts dynamically to each device via AOSP `WindowInsets.statusBarsIgnoringVisibility`, `WindowInsets.displayCutout`, and `android.view.RoundedCorner` (zero device-specific constants in runtime code).

Following the 2026-12-17 owner decision, the **VibeOS v5** dark Black (`#000000`) / Cream (`#F4ECDB`) / Orange (`#F26B1F`) / Inter 4.1 design system replaces the former RamsOS Paper/Ink look everywhere.

## What changed

### 1. VibeOS v5 theme, components, icons, and Inter 4.1 (`com.vibeos.ui.*`)
Ported directly from the v5 handover app (`ui-v5/VibeOS-v5/app/src/main/java/com/vibeos/`):
- **Theme (`src/com/vibeos/ui/theme/`)**:
  - `Color.kt`: `VibePalette` (`Black` `#000000`, `Cream` `#F4ECDB`, `Orange` `#F26B1F`, `CreamHighlight` `#FBF6EC`, `CreamShade` `#EEE4CF`), `VibeAlpha` (`Muted`, `Soft`, `Quiet`, `Faint`, `Placeholder`, `Line`, `Tint`, `KeyCap`, `Artwork`, plus v5.1 camera viewfinder alphas `ViewfinderSurface = 0.05f`, `ViewfinderForeground = 0.16f`, `ViewfinderGrid = 0.3f`, `ViewfinderOverlay = 0.85f`), and `VibeColors`.
  - `Type.kt`: `Inter` (`FontFamily` with Inter 4.1 ExtraLight 200 & Light 300), `VibeTypography` (including v5.1 camera text styles `cameraLabel`, `cameraControl`, `cameraMode`, `cameraZoom`, `cameraRecordingTime`, `cameraCountdown`), `interNormalLineHeightPx` / `interNormalLineHeight` (matching Blink's `SimpleFontData::PlatformInit` CSS `line-height: normal` for Inter 4.1, fixing Android's `-46.5 -> -46` half-integer ascent rounding at 16 sp / 3x), `resolveBlinkLineHeight(style, density)` (general Blink-matched baseline & normal line-height resolver fixing Android's half-integer negative ascent rounding and Compose's pre-split `ceil(lineHeight)` on fractional line heights such as `19 / 1.45em`, `14 / 1.45em`, `13 / 1.45em`, applied automatically in `VibeText`, `VibeTextLine`, and `VibeTextField`), and `vibeTextStyle(...)` reproducing CSS line boxes (`LineHeightStyle.Mode.Tight` + `Trim.Both` + `includeFontPadding = false`) and HiDPI subpixel linear glyph positioning (`TextMotion.Animated` = `SUBPIXEL_TEXT_FLAG | LINEAR_TEXT_FLAG | HINTING_OFF`, matching Blink/HarfBuzz advances to `< 0.05 px` over 34-character lines).
  - `Dimens.kt`: `VibeDimens` (`screenPadding = 24.dp`, `headerHeight = 104.dp`, `outlineWidth = 1.5.dp`, `dividerWidth = 1.dp`, `circleButtonSize = 48.dp`, `pillRadius = 999.dp`, etc.).
  - `Theme.kt` & `Indication.kt`: `VibeTheme`, `VibeTheme.colors / typography / dimens`, `LocalVibeColors / LocalVibeTypography / LocalVibeDimens`, and `VibePressIndication` (zero Material ripple).
- **Components (`src/com/vibeos/ui/components/`)**:
  - `VibeText.kt` (`VibeText`, `VibeTextLine`), `VibeIcon.kt` (`VibeIcon`), `Buttons.kt` (`snapBorderWidth`, `cssBorderInset`, `Modifier.vibeOutline` with optional `color`, `Modifier.vibeClickable`, `CircleButton`, `CircleIconButton`, `PillButton` with v5.1 `iconGap`, `contentAlpha`, opaque outlined fill, and `LocalFloatingOverlay` halo inheritance, `Chip`, `FloatingCircleButton`, `FloatingPillButton`, `ActionRow`), `Halo.kt` (`LocalFloatingOverlay`, `Modifier.blackHalo`, `Modifier.floatingSurface`), `Screen.kt` (`VibeScreen`, `HeaderNav`, `ScreenHeader` with optional `halo`, `ListScreen`, `BottomFloating` propagating `LocalFloatingOverlay`), `PinnedScreen.kt` (`PinnedHeaderScaffold`, `PinnedListScreen`), `Rows.kt` (`bottomDivider`, `topDivider`, `Divider`, `ListRow`, `RowTitle`, `RowSubtitle`, `SwitchRow`, `RowValue`, `IconBadge`, `InitialBadge`, `SectionLabel`, `AccentDot`), `Controls.kt` (`VibeSwitch`, `BottomBar`, `SegmentedTabs`, `dashedCircleOutline`), `ScaleSlider.kt` (`ScaleSlider` with v5.1 `labelStyle`, `tickIntervals`, `scaleWidth`, `roundTickPositions`, `keyboardEnabled`, `LevelSlider`), `SwipeKnob.kt` (`SwipeDirection`, `SwipeKnobState`, `rememberSwipeKnobState`, `KnobDisc`, `SwipeKnob` with v5.1 `forwardActionDelayMillis` and `keyboardEnabled`, `SwipeTrack` with `completionDelayMillis` and `keyboardEnabled`, `TwoWaySwipeTrack`), `Keyboard.kt` (`KeyboardLanguage`, `KeyboardMode`, `KeyboardState`, `rememberKeyboardState`, `VibeKeyboard`, `HomeBar`, `TextWithCaret`), and `Fields.kt` (`VibeTextField`, `UnderlineTextField`, `FloatingSearchPill`, `FloatingSearchField`).
- **Icons (`src/com/vibeos/ui/icons/VibeIcons.kt`)**: All 104 generated monoline `ImageVector`s (including v5.1 `I106` `Zap`) plus `tools/genicons.py` (do not hand-edit `VibeIcons.kt`).
- **Bundled Font & Licence**:
  - `res/font/inter_extralight.ttf` (weight 200) and `res/font/inter_light.ttf` (weight 300), Inter 4.1 static TTFs.
  - SIL Open Font License 1.1 shipped at `INTER-LICENSE.txt`, embedded as `res/raw/inter_license.txt`, and declared in `Android.bp` (`vibeos_design_inter_license` / `SPDX-license-identifier-OFL-1.1`).

### 2. Legacy RamsOS APIs (`org.vibeos.rams.design`)
- All legacy RamsOS look tokens and composables (`Rams`, `RamsScreen`, `Header`, `Footer`, `HairlineButton`, `ForwardButton`, `PageRow`, `SwitchRow`, `FactRow`, `Toggle`, `CalibratedSlider`, `Keypad`, `Glyph`, etc.) are `@Deprecated` and re-pointed to the VibeOS v5 Black/Cream/Orange palette and Inter 4.1 typography so no app can render the old RamsOS Paper/Ink look while app tracks migrate to `com.vibeos.ui.*`.
- Non-look infrastructure remains active and undeprecated: `ComposeViewOwner` (`ComposeViewHost.kt`), `rememberStatusBarHeightDp` / `rememberTopDisplayCutoutRect` / `rememberDisplayCornerRadiusDp` (`Screen.kt`), `KeyHitArea` / `KeyHitSpec`, `DrawerState` / `DrawerSpec`, `Haptics`, and `VibeSpec`. Device-specific reference dimensions live only in `ui/screenshot`'s `DisplayProfile`.
- `res/values/colors.xml` contains only v5 colors (`vibe_*`); all `rams_*` XML colors were removed.
- `res/values/themes.xml` defines `Theme.VibeOS` (inheriting `android:Theme.DeviceDefault.NoActionBar`, zero Material, dark black background, cream text, orange accent, dark system bars, `forceDarkAllowed=false`) and aliases `Theme.RamsOS` to `parent="Theme.VibeOS"`.

### 3. System-wide overlays (`vendor/vibeos/ui/overlays/*`)
All 7 RRO overlays (`framework-res` including pure `#000000` `default_wallpaper.png`, `systemui-res`, `settings-res`, `documentsui-res`, `intentresolver-res`, `permission-res`, `openeuicc-res`) now target the VibeOS v5 dark Black/Cream/Orange palette in both `values/` and `values-night/`.

### 4. Containerized offline pixelmatch scorer (`vendor/vibeos/tools/pixelmatch/`)
- Separate Docker image (`vendor/vibeos/tools/pixelmatch/Dockerfile`, outside `vendor/vibeos/docker/` so the AOSP build container hash is unaffected), pinned to `debian:bookworm`, running as non-root `uid:gid 1000:1000` with `--network=none`.
- Bundles SRI-verified React 18.3.1, ReactDOM 18.3.1, and `@babel/standalone` 7.29.0 plus their MIT licences under `vendor/vibeos/tools/pixelmatch/vendor/`, served to headless Chromium via CDP `Fetch.fulfillRequest`.
- Renders each HTML mockup at `1272 × 2800` (DPR 3, reference phone profile) with the app's bundled Inter 4.1 TTFs and frozen `window.Date` / timezone matching each Robolectric capture's `<Name>.meta.json`, masks system bars (`status: 0,0,1272,141`, `navigation: 0,2728,1272,2800`), and scores `%` matching pixels (`<= 24` per-channel tolerance, `PASS >= 99.00%`).

## Deviations from mockups and known deltas

- **`Type.kt` resource import**: Changed `import com.vibeos.R` to `import org.vibeos.rams.design.R` because `RamsDesignSystem`'s manifest package is `org.vibeos.rams.design`.
- **System-wide AOSP View font**: Inter 4.1 is bundled for all Compose screens via `Inter` (`Type.kt`). System `/product/etc/fonts_customization.xml` was not overridden globally because the v5 handover bundles only weights 200 and 300 (not 400/500/700 expected by AOSP View dialogs); tracked as `DECISION` in the v5-design report.
- **Floating controls opaque + haloed defaults (v5.1 floating fix, 2026-12-18):**
  - Outlined `CircleButton`, `CircleIconButton`, `PillButton`, and `Chip` now paint an opaque `VibeTheme.colors.background` fill (while borderless variants remain transparent).
  - `BottomFloating` provides `LocalFloatingOverlay = true` so floating buttons/pills/chips placed inside inherit an opaque fill plus the mockups' `20 dp / 14 dp` `blackHalo`; containers that draw their own halo and fill (`ScreenHeader`, `BottomBar`, `FloatingSearchPill`) reset `LocalFloatingOverlay` to `false` so halos never double-stack.
  - Added `Modifier.floatingSurface(shape, blur, spread, color)`, `FloatingSearchPill`, and `FloatingSearchField` (opaque black fill + `20 dp / 14 dp` halo by default).
  - `FloatingCircleButton` and `FloatingPillButton` retain the mockups' `16 dp / 10 dp` halo and support both filled cream and outlined opaque-black variants.
  - `PinnedHeaderScaffold` and `PinnedListScreen` default `pinnedTop` to `VibeTheme.dimens.headerHeight` (`104 dp`, expanding dynamically below taller status bars/cutouts via `rememberVibeDimens()`), placing pinned search/chip bars `16 dp` below the title row as part of the header block with one opaque surface and one halo below the whole block only (owner decision 2026-12-19).
  - Measured across all 16 apps (`111` mockup screens): `110/111 PASS` (`>= 99.00%`); `PhoneVideoCall` (`96.05%`, `-3.33%` vs baseline `99.38%`) is owner-accepted because its diff is exclusively the requested black halos around the self-view PiP and 4 floating video-call buttons.
- **Measured all-app v5 score (`v5-design-3`)**: Across all 15 shipped v5 apps (**108 screens**) scored with `tools/pixelmatch/score.sh`, **`108/108 PASS`** (`>= 99.00%`, mean `99.403%`, `0 FAIL`, `0 ERROR`, zero app regressions). Two irreducible cross-engine layout/rasterization differences remain documented as owner `DECISION` items in `~/.cache/vibeos/home/agents/v5-design-3-report.md`:
  1. **Compose integer `LayoutNode` vs Blink `LayoutUnit` fractional propagation**: Compose rounds every child height to `Int` px (`Placeable.height: Int`), so a fractional `<p>` height (e.g. `SetDisplayText` preview card `19 / 1.45em = 82.640625 px -> 83 px`, `+0.359 px`) cannot carry a fractional offset into downstream flex rows (`72/76 dp`, `Alignment.CenterVertically` rounding `.5 -> +1`). Measured cost on `SetDisplayText`: `0.405%` (`13,333 px`) across Rows 1–4 while the screen still passes at `99.05%`.
  2. **Chromium Linux `SkFontHinting::kSlight` vs Android `HINTING_OFF` (`kNone`)**: Android `Paint` does not expose `kSlight` (`FT_LOAD_TARGET_LIGHT`, vertical-only cap-height grid-fitting), leaving a `~0.2–0.4 px` cap-height centroid difference even when baselines match to `0.00 px`.

## How to build, test, and score

Build the design system, screenshot harness, and overlays:

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=${VIBEOS_LUNCH:-vibeos_<device>-cp4a-userdebug} \
  ./vos build RamsDesignSystem RamsDesignControlsRoboTests RamsScreenshotRuleLib \
  VibeOSRamsFrameworkRes VibeOSRamsSystemUIRes VibeOSRamsSettingsRes \
  VibeOSRamsDocumentsUIRes VibeOSRamsIntentResolverRes \
  VibeOSRamsPermissionRes VibeOSRamsOpenEuiccRes
```

Run all host unit tests:

```bash
./vos test
```

Run the Robolectric Compose component & semantics tests:

```bash
./vos shell bash vendor/vibeos/ui/design/robotests/run.sh
```

Score **one screen** of an app (captures via Robolectric RNG + scores offline in container):

```bash
vendor/vibeos/tools/pixelmatch/score.sh \
  --robo vendor/vibeos/apps/<App>/robotests/run.sh \
  --test <FullyQualifiedScreenshotTestClass> \
  --out out/host/linux-x86/v5-scores/<App> \
  <ScreenName>
```

Score **all screens** of an app:

```bash
vendor/vibeos/tools/pixelmatch/score.sh \
  --robo vendor/vibeos/apps/<App>/robotests/run.sh \
  --test <FullyQualifiedScreenshotTestClass> \
  --out out/host/linux-x86/v5-scores/<App>
```

## How to use (for app tracks)

In your app's `Android.bp`:

```bp
android_app {
    name: "RamsExample",
    defaults: ["RamsCompose-defaults"],
    static_libs: ["RamsDesignSystem"],
    ...
}
```

Set `android:theme="@style/Theme.VibeOS"` in your manifest, wrap your root composable in `VibeTheme { ... }`, and import from `com.vibeos.ui.theme.*`, `com.vibeos.ui.components.*`, and `com.vibeos.ui.icons.VibeIcons`.

## On-phone checks (untested on hardware)

Agents do not have physical device (`adb`) access. After flashing a build containing these changes, verify on device:
1. Boot splash / default wallpaper renders pure `#000000` OLED black with cream status bar icons (`windowLightStatusBar=false`, `windowLightNavigationBar=false`).
2. System dialogs (Power menu, PermissionController, IntentResolver, DocumentsUI, OpenEUICC, Settings RRO surfaces) render dark `#000000` surfaces with `#F4ECDB` cream text and `#F26B1F` orange accents — no remaining light Paper (`#F2F2F0`) flashes on cold start or night-mode toggle.
3. Inter 4.1 ExtraLight (200) and Light (300) glyphs render crisply with zero fallback to Roboto on Latin, tabular numerals (`tnum`), and Greek characters (`Ευχαριστώ μαμά!`).
4. `VibePressIndication` press states, `SwipeTrack` drag-and-snap physics (with AOSP `SEGMENT_FREQUENT_TICK` / `GESTURE_THRESHOLD_ACTIVATE` haptics), and `ScaleSlider` / `LevelSlider` touch tracking feel crisp and smooth across target devices.
5. SIL OFL 1.1 licence (`res/raw/inter_license.txt`) is visible in the OS legal/open-source notices where licences are surfaced.
6. **Robolectric RNG vs on-phone text parity check**: Robolectric runs host-compiled AOSP 16 `libandroid_runtime.so` (CPU Skia + Minikin + FreeType + HarfBuzz, loading the exact same bundled `res/font/inter_{light,extralight}.ttf`), whereas devices run AOSP 17 HWUI on GPU Skia (Ganesh/Vulkan). Glyph positioning (`Minikin` + `HarfBuzz` + `FreeType linearHoriAdvance`) is identical, but GPU vs CPU mask gamma/blending can differ slightly. After flashing, capture one text-dense screen on device and compare it directly against its Robolectric capture:
   ```bash
   # On device (e.g. Settings -> SetMain):
   adb shell am start -n org.vibeos.settings/.SettingsActivity
   adb shell screencap -p /sdcard/SetMain_device.png
   adb pull /sdcard/SetMain_device.png /tmp/device_captures/SetMain.png
   # Compare against Robolectric capture (or score directly against mockup):
   vendor/vibeos/tools/pixelmatch/score.sh --app-dir /tmp/device_captures --out /tmp/device_scores SetMain
   ```
   Verify `SetMain.png` from `screencap` matches both the Robolectric capture (`>= 99.5%` inside the unmasked viewport, zero horizontal glyph shift) and the HTML mockup (`>= 99.0%`).
7. **Floating controls opacity and halo check on hardware**: Scroll long lists under floating controls — Launcher All apps drawer (`Search apps` pill), Files Move/Copy (`New folder` + `Move` pills), Ledger (`N new` + `All done`), Phone Contacts (FAB + bottom tab bar), Volume overlay, and Video call — and confirm zero list bleed-through inside any floating button/pill and a smooth progressive black halo ring around each floating control.

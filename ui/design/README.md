# RamsDesignSystem (`vendor/vibeos/ui/design`) — VibeOS v5 Design System

Shared Jetpack Compose design system library (`RamsDesignSystem`, module name retained for compatibility) and Soong Compose build defaults (`RamsCompose-defaults`) for **VibeOS v5** on AOSP 17 (OnePlus 15R `macan`, `424 × 933 dp` / `1272 × 2800 px` at `480 dpi` / DPR 3).

Following the 2026-12-17 owner decision, the **VibeOS v5** dark Black (`#000000`) / Cream (`#F4ECDB`) / Orange (`#F26B1F`) / Inter 4.1 design system replaces the former RamsOS Paper/Ink look everywhere.

## What changed

### 1. VibeOS v5 theme, components, icons, and Inter 4.1 (`com.vibeos.ui.*`)
Ported directly from the v5 handover app (`ui-v5/VibeOS-v5/app/src/main/java/com/vibeos/`):
- **Theme (`src/com/vibeos/ui/theme/`)**:
  - `Color.kt`: `VibePalette` (`Bg` `#000000`, `Fg` `#F4ECDB`, `Accent` `#F26B1F`, `KnobHighlight` `#FBF6EC`, `KnobShade` `#EEE4CF`), `VibeAlpha` (`0.70`, `0.55`, `0.50`, `0.35`, `0.25`, `0.20`, `0.14`, `0.12`, `0.08`, `0.06`), and `VibeColors`.
  - `Type.kt`: `Inter` (`FontFamily` with Inter 4.1 ExtraLight 200 & Light 300), `VibeTypography`, and `vibeTextStyle(...)` reproducing CSS line boxes (`LineHeightStyle.Mode.Tight` + `Trim.Both` + `includeFontPadding = false`).
  - `Dimens.kt`: `VibeDimens` (`screenPadding = 24.dp`, `headerHeight = 104.dp`, `outlineWidth = 1.5.dp`, `dividerWidth = 1.dp`, `circleButtonSize = 48.dp`, `pillRadius = 999.dp`, etc.).
  - `Theme.kt` & `Indication.kt`: `VibeTheme`, `VibeTheme.colors / typography / dimens`, `LocalVibeColors / LocalVibeTypography / LocalVibeDimens`, and `VibePressIndication` (zero Material ripple).
- **Components (`src/com/vibeos/ui/components/`)**:
  - `VibeText.kt` (`VibeText`, `VibeTextLine`), `VibeIcon.kt` (`VibeIcon`), `Buttons.kt` (`Modifier.vibeOutline`, `Modifier.vibeClickable`, `CircleButton`, `CircleIconButton`, `PillButton`, `Chip`, `FloatingCircleButton`, `FloatingPillButton`, `ActionRow`), `Halo.kt` (`Modifier.blackHalo`), `Screen.kt` (`VibeScreen`, `HeaderNav`, `ScreenHeader`, `ListScreen`), `Rows.kt` (`bottomDivider`, `topDivider`, `Divider`, `ListRow`, `RowTitle`, `RowSubtitle`, `SwitchRow`, `RowValue`, `IconBadge`, `InitialBadge`, `SectionLabel`, `AccentDot`), `Controls.kt` (`VibeSwitch`, `BottomBar`, `dashedCircleOutline`), `ScaleSlider.kt` (`ScaleSlider`, `LevelSlider`), `SwipeKnob.kt` (`SwipeDirection`, `SwipeKnobState`, `rememberSwipeKnobState`, `KnobDisc`, `SwipeKnob`, `SwipeTrack`, `TwoWaySwipeTrack`), `Keyboard.kt` (`KeyboardLanguage`, `KeyboardMode`, `KeyboardState`, `rememberKeyboardState`, `VibeKeyboard`, `HomeBar`, `TextWithCaret`), and `Fields.kt` (`VibeTextField`, `UnderlineTextField`).
- **Icons (`src/com/vibeos/ui/icons/VibeIcons.kt`)**: All 103 generated monoline `ImageVector`s plus `tools/genicons.py` (do not hand-edit `VibeIcons.kt`).
- **Bundled Font & Licence**:
  - `res/font/inter_extralight.ttf` (weight 200) and `res/font/inter_light.ttf` (weight 300), Inter 4.1 static TTFs.
  - SIL Open Font License 1.1 shipped at `INTER-LICENSE.txt`, embedded as `res/raw/inter_license.txt`, and declared in `Android.bp` (`vibeos_design_inter_license` / `SPDX-license-identifier-OFL-1.1`).

### 2. Legacy RamsOS APIs (`org.vibeos.rams.design`)
- All legacy RamsOS look tokens and composables (`Rams`, `RamsScreen`, `Header`, `Footer`, `HairlineButton`, `ForwardButton`, `PageRow`, `SwitchRow`, `FactRow`, `Toggle`, `CalibratedSlider`, `Keypad`, `Glyph`, etc.) are `@Deprecated` and re-pointed to the VibeOS v5 Black/Cream/Orange palette and Inter 4.1 typography so no app can render the old RamsOS Paper/Ink look while app tracks migrate to `com.vibeos.ui.*`.
- Non-look infrastructure remains active and undeprecated: `ComposeViewOwner` (`ComposeViewHost.kt`), `Device` / `DeviceSpec` (`Geometry.kt` / `Spec.kt`), `KeyHitArea` / `KeyHitSpec`, `DrawerState` / `DrawerSpec`, `Haptics`, and `VibeSpec`.
- `res/values/colors.xml` contains only v5 colors (`vibe_*`); all `rams_*` XML colors were removed.
- `res/values/themes.xml` defines `Theme.VibeOS` (inheriting `android:Theme.DeviceDefault.NoActionBar`, zero Material, dark black background, cream text, orange accent, dark system bars, `forceDarkAllowed=false`) and aliases `Theme.RamsOS` to `parent="Theme.VibeOS"`.

### 3. System-wide overlays (`vendor/vibeos/ui/overlays/*`)
All 7 RRO overlays (`framework-res` including pure `#000000` `default_wallpaper.png`, `systemui-res`, `settings-res`, `documentsui-res`, `intentresolver-res`, `permission-res`, `openeuicc-res`) now target the VibeOS v5 dark Black/Cream/Orange palette in both `values/` and `values-night/`.

### 4. Containerized offline pixelmatch scorer (`vendor/vibeos/tools/pixelmatch/`)
- Separate Docker image (`vendor/vibeos/tools/pixelmatch/Dockerfile`, outside `vendor/vibeos/docker/` so the AOSP build container hash is unaffected), pinned to `debian:bookworm`, running as non-root `uid:gid 1000:1000` with `--network=none`.
- Bundles SRI-verified React 18.3.1, ReactDOM 18.3.1, and `@babel/standalone` 7.29.0 plus their MIT licences under `vendor/vibeos/tools/pixelmatch/vendor/`, served to headless Chromium via CDP `Fetch.fulfillRequest`.
- Renders each HTML mockup at `1272 × 2800` (DPR 3) with the app's bundled Inter 4.1 TTFs and frozen `window.Date` / timezone matching each Robolectric capture's `<Name>.meta.json`, masks macan system bars (`status: 0,0,1272,141`, `navigation: 0,2728,1272,2800`), and scores `%` matching pixels (`<= 24` per-channel tolerance, `PASS >= 99.00%`).

## Deviations from mockups and known deltas

- **`Type.kt` resource import**: Changed `import com.vibeos.R` to `import org.vibeos.rams.design.R` because `RamsDesignSystem`'s manifest package is `org.vibeos.rams.design`.
- **System-wide AOSP View font**: Inter 4.1 is bundled for all Compose screens via `Inter` (`Type.kt`). System `/product/etc/fonts_customization.xml` was not overridden globally because the v5 handover bundles only weights 200 and 300 (not 400/500/700 expected by AOSP View dialogs); tracked as `DECISION` in the v5-design report.
- **Measured 104-screen handover baseline deltas**: On `1272 × 2800` @ DPR 3, the unmodified handover screens score `15/104 PASS >= 99%` (`mean 98.07%`, `median 98.38%`, `range 94.33%..99.68%`, `0 ERROR`). Root causes documented for app tracks:
  1. CSS `border: 1.5px; box-sizing: border-box` insets child padding by `1.5 dp` (`4 px`), whereas Compose `Modifier.vibeOutline(...).padding(...)` does not inset padding.
  2. `Modifier.vibeOutline` rounds `1.5 dp` stroke via `ceil(4.5) = 5 px`, whereas Chromium Blink floors `1.5px` at DPR 3 to `4 px` (tracked as `DECISION`).
  3. Several mockups hardcode `412 px` frame offsets/widths (`Main.dc.html` `left: 160px`, `Settings.dc.html` `364px` slider) that differ on `macan`'s `424 dp` width.
  4. Cumulative 1–3 dp per-row/card height drift on long lists (`PhoneRecents`, `MailRead`, `PanelShade`), narrow-box wrapping (`CalWeek`), and ~1–3 px cross-engine Blink/FreeType vs Android Skia glyph advance differences on long strings.

## How to build, test, and score

Build the design system, screenshot harness, and overlays for `macan`:

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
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

Agents do not have physical device (`adb`) access. After flashing a `macan` build containing these changes, verify on device:
1. Boot splash / default wallpaper renders pure `#000000` OLED black with cream status bar icons (`windowLightStatusBar=false`, `windowLightNavigationBar=false`).
2. System dialogs (Power menu, PermissionController, IntentResolver, DocumentsUI, OpenEUICC, Settings RRO surfaces) render dark `#000000` surfaces with `#F4ECDB` cream text and `#F26B1F` orange accents — no remaining light Paper (`#F2F2F0`) flashes on cold start or night-mode toggle.
3. Inter 4.1 ExtraLight (200) and Light (300) glyphs render crisply at `480 dpi` (`424 × 933 dp`) with zero fallback to Roboto on Latin, tabular numerals (`tnum`), and Greek characters (`Ευχαριστώ μαμά!`).
4. `VibePressIndication` press states, `SwipeTrack` drag-and-snap physics, and `ScaleSlider` / `LevelSlider` touch/haptic tracking feel smooth at 120 Hz on `macan`.
5. SIL OFL 1.1 licence (`res/raw/inter_license.txt`) is visible in the OS legal/open-source notices where licences are surfaced.

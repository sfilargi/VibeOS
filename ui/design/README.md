# RamsDesignSystem (`vendor/vibeos/ui/design`)

Shared Jetpack Compose design system library (`org.vibeos.rams.design`) and Soong Compose build defaults (`RamsCompose-defaults`) for **RamsOS** on VibeOS (AOSP 17, targeting OnePlus 15R `macan`, `424 × 933 dp` / `1272 × 2800 px` at `480 dpi`).

## What it provides (Phase 1.1)

- **`RamsCompose-defaults` (`Android.bp`)**: `java_defaults` bundling `androidx.compose.runtime_runtime` (required directly in each module's `static_libs` so Soong attaches `kotlin-compose-compiler-plugin`), `runtime-saveable`, `ui*`, `foundation*`, `animation*`, `-Xjvm-default=all`, and `use_resource_processor: true`, with **zero** Material (`androidx.compose.material*` / `com.google.android.material*`) dependencies.
- **`RamsDesignSystem` (`android_library`, `sdk_version: "current"`, `min_sdk_version: "35"`)**: linkable from both standard SDK apps (`RamsKeyboard`, `RamsCalculator`, `RamsNotes`) and `platform_apis: true` privileged modules (`SystemUI-core`, `RamsLauncher`, `RamsSettings`).
- **Specification & Tokens (`Spec.kt`, `Tokens.kt`, `res/values/colors.xml`)**:
  - One paper palette day and night (`Rams.Paper` `#F2F2F0`, `Rams.Ink` `#262626`, `Rams.QuietInk` `#6B6B6B`, `Rams.Hairline` `#D2D2D0`, `Rams.LightTone` `#DBDBD9`, `Rams.DarkTone` `#C5C5C3`, `Rams.KeyboardTray` `#E5E1D8`).
  - Three functional signals (`Rams.Orange` `#F08A1D` / `Rams.OnOrange` `#1E1E1E`, `Rams.Green` `#3C7A22`, `Rams.Red` `#B43619`).
  - Owner contrast sub-tokens strictly for the two flagged `LightTone` pairs: `Rams.FieldExampleInk` `#5B5B5B` (`4.90:1` on `LightTone`) and `Rams.RedWordOnTone` `#A33015` (`5.06:1` on `LightTone`); `QuietInk` and `Red` remain unchanged everywhere else.
  - Four Places tints (`Place.Communication`, `Place.Entertainment`, `Place.Tools`, `Place.Machine`) for Home and All apps tiles only.
  - `Motion` (`0ms` press snap, `120ms` release, `200ms` standard, `250ms` emphasized, `cubic-bezier(0.2, 0, 0, 1)`) and `Haptics`.
- **Typography (`Typography.kt`)**: All 15 named `TextStyle`s from `tokens.json` in `RamsType`, `Label` composables (parameter and `TextStyle` overloads with `tnum` support), and `internal DrawScope.drawCenteredText(...)` for canvas text.
- **Verified `macan` Geometry (`Geometry.kt`)**: `Device` (`424 × 933 dp`, verified `Corner = 45.dp` [`135 px`], `HoleWidth = 25.33.dp` [`76 px`], `HoleHeight = 47.dp` [`141 px`], `HoleCentre = 23.5.dp`, `HoleClearance = 8.dp`, and ultrasonic UDFPS coordinates `[212dp, 696.33dp, r=32.67dp]`), `ButtonWidth` (`183.5.dp`), and `Grid`.
- **Glyphs & Tiles (`Glyphs.kt`)**: All 20 monoline 64-unit `Glyph` drawings (`2.5`-unit stroke, round caps/joins, dynamic `Calendar` day, `Monogram`) plus `Glyph.Machine` (`drawMachineSignal`), `AppTile`, `drawTile`, `PlaceTile`, and `drawPlaceTile`.
- **Theme (`res/values/themes.xml`)**: `Theme.RamsOS` with `#F2F2F0` window background, light system bars, and `android:forceDarkAllowed="false"`.

## How to build and test

Build the library for `macan`:

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug ./vos build RamsDesignSystem
```

Run all host unit tests (including pure-JVM WCAG contrast, Oklab lerp, grid/button math, verified `macan` geometry, and zero-Material checks):

```bash
./vos test
```

## How to use

In any RamsOS `android_library`, `android_app`, or Compose test module's `Android.bp`:

```bp
android_app {
    name: "RamsExample",
    defaults: ["RamsCompose-defaults"],
    static_libs: ["RamsDesignSystem"],
    ...
}
```

Set `android:theme="@style/Theme.RamsOS"` in your manifest and import `org.vibeos.rams.design.*`.

## What is not done yet

- **Interactive UI controls (Task P1.2):** `RamsScreen`, `MockScreen`, `StatusLine`, `Header`, `Name`, `Footer`, `PairRow`, `HairlineButton`, `ForwardButton`, `LightButton`, `BackKey`, `CloseKey`, `Toggle`, `SwitchRow`, `PageRow`, `FactRow`, `AppRow`, `TimeRow`, `CalibratedSlider`/`Scale`, `Field`/`FormField`/`FieldPair`, `Choice`, `Keypad`, `Face`, `DrawerState`, and `ComposeViewHost`.
- **Robolectric Native Graphics screenshot harness (Task P1.3):** Headless `424 × 933 dp` golden PNG comparison against `guidelines/assets/Screens/*.png`.
- **Product inclusion (Task P1.6):** Not yet wired into `vendor/vibeos/ui/rams.mk` or `config/common.mk`.

# RamsDesignSystem (`vendor/vibeos/ui/design`)

Shared Jetpack Compose design system library (`org.vibeos.rams.design`) and Soong Compose build defaults (`RamsCompose-defaults`) for **RamsOS** on VibeOS (AOSP 17, targeting OnePlus 15R `macan`, `424 × 933 dp` / `1272 × 2800 px` at `480 dpi`).

## What it provides

### Foundations (Phase 1.1)
- **`RamsCompose-defaults` (`Android.bp`)**: `java_defaults` bundling `androidx.compose.runtime_runtime` (required directly in each module's `static_libs` so Soong attaches `kotlin-compose-compiler-plugin`), `runtime-saveable`, `ui*`, `foundation*`, `animation*`, `-Xjvm-default=all`, and `use_resource_processor: true`, with **zero** Material (`androidx.compose.material*` / `com.google.android.material*`) dependencies.
- **`RamsDesignSystem` (`android_library`, `sdk_version: "current"`, `min_sdk_version: "35"`)**: linkable from both standard SDK apps (`RamsKeyboard`, `RamsCalculator`, `RamsNotes`) and `platform_apis: true` privileged modules (`SystemUI-core`, `RamsLauncher`, `RamsSettings`).
- **Specification & Tokens (`Spec.kt`, `Tokens.kt`, `res/values/colors.xml`)**:
  - One paper palette day and night (`Rams.Paper` `#F2F2F0`, `Rams.Ink` `#262626`, `Rams.QuietInk` `#6B6B6B`, `Rams.Hairline` `#D2D2D0`, `Rams.LightTone` `#DBDBD9`, `Rams.DarkTone` `#C5C5C3`, `Rams.KeyboardTray` `#E5E1D8`).
  - Three functional signals (`Rams.Orange` `#F08A1D` / `Rams.OnOrange` `#1E1E1E`, `Rams.Green` `#3C7A22`, `Rams.Red` `#B43619`).
  - Owner contrast sub-tokens strictly for the two flagged `LightTone` pairs: `Rams.FieldExampleInk` `#5B5B5B` (`4.90:1` on `LightTone`) and `Rams.RedWordOnTone` `#A33015` (`5.06:1` on `LightTone`); `QuietInk` and `Red` remain unchanged everywhere else.
  - Four Places tints (`Place.Communication`, `Place.Entertainment`, `Place.Tools`, `Place.Machine`) for Home and All apps tiles only.
  - `Motion` (`0ms` press snap, `120ms` release, `200ms` standard, `250ms` emphasized, `cubic-bezier(0.2, 0, 0, 1)`) and `Haptics`.
- **Typography (`Typography.kt`)**: All 15 named `TextStyle`s from `tokens.json` in `RamsType`, `Label` composables (parameter and `TextStyle` overloads with `tnum` support), and `DrawScope.drawCenteredText(...)` for canvas text.
- **Verified `macan` Geometry (`Geometry.kt`)**: `Device` (`424 × 933 dp`, verified `Corner = 45.dp` [`135 px`], `HoleWidth = 25.33.dp` [`76 px`], `HoleHeight = 47.dp` [`141 px`], `HoleCentre = 23.5.dp`, `HoleClearance = 8.dp`, and ultrasonic UDFPS coordinates `[212dp, 696.33dp, r=32.67dp]`), `ButtonWidth` (`183.5.dp`), and `Grid`.
- **Glyphs & Tiles (`Glyphs.kt`)**: All 20 monoline 64-unit `Glyph` drawings (`2.5`-unit stroke, round caps/joins, dynamic `Calendar` day, `Monogram`) plus `Glyph.Machine` (`drawMachineSignal`), `AppTile`, `drawTile`, `PlaceTile`, and `drawPlaceTile`.
- **Theme (`res/values/themes.xml`)**: `Theme.RamsOS` with `#F2F2F0` window background, light system bars, and `android:forceDarkAllowed="false"`.

### Interactive Controls & Hosts (Phase 1.2)
- **Buttons & Header Keys (`Buttons.kt`)**:
  - `HairlineButton` (fixed `183.5 × 48 dp` round-ended body, `0ms` press invert / `120ms` release, ordinary / destructive red-word `RedWordOnTone` side act / filled `main = true` `Red` or `Green` / idle `QuietInk` outlined states via `ButtonSpec.resolve`).
  - `ForwardButton`, `Light`, `Lamp` (`8dp` ink socket + `5dp` orange lamp / `1.5dp` unlit ink ring), `LightButton` (`0ms` press invert, haptics, `Role.Switch` / `Role.RadioButton`), `BackKey` (`"Back to $destination"`), `CloseKey`, `Arrow`, `Cross`.
- **Screen Frame, Status Line & Face (`Screen.kt`)**:
  - `RamsScreen` (live `WindowInsets` & `displayCutout` padding, `#F2F2F0` Paper surface, `Grid.Top` / `Grid.Bottom` minimums).
  - `MockScreen` & `Glass` (verified `macan` `45dp` corner & `25.33dp` hole mask for golden storybook tests).
  - `StatusLine` (live `StatusLineState` with large-font date shortening via `TextMeasurer`, flight/offline/low-battery/green `"On a call"` notices, plus static preview overload).
  - `Face` (shared Home / Lock clock face with nullable `nextEvent`).
- **Header, Footer & Dividers (`HeaderFooter.kt`)**:
  - `hairline()`, `Hairline`, `RowLine`, `SectionTitle`, `Section`, `DayLabel`, `Header` (left `BackKey`, `28sp` Medium place title at `85dp`, right `CloseKey`), `Name` (`34sp` Light thing title at margin), `PairRow`, `Footer`.
- **List Rows (`Rows.kt`)**:
  - `SwitchRow` (`62dp`, supporting both single-target row toggle and dual-action `onOpen` text tap + independent right-edge `Toggle`), `PageRow` (`62dp`), `FactRow` (`62dp`), `AppRow` (`64dp`, optional `Place`, subtitle, `"Work"` badge text, unread lamp), `PlaceRow` (`72dp`), `TimeRow`.
- **Forms & Choices (`Forms.kt`)**:
  - `Field`, `FieldLabel`, `Written`, `FormField`, `FieldPair`, `Choice` (`selectableGroup` + `Role.RadioButton`), `BackNote`, and `RamsTextSelectionColors`. All interactive fields use `BasicTextField` with `Rams.Ink` cursor/selection handles, `48dp` `LightTone` `10dp`-corner fill, and `Rams.FieldExampleInk` (`#5B5B5B`) empty example text. Static preview overloads match `mockup/Parts.kt` signatures directly.
- **Instruments (`Instruments.kt`)**:
  - `Toggle` (`56 × 32 dp` Braun lamp-revealing switch centered inside a `56 × 48 dp` minimum touch target, `200ms` ease-out travel, `Haptics.tick`) & `drawToggle`.
  - `CalibratedSlider` / `Scale` (0–100% scale with 5/10 ticks, haptic detents, `ProgressBarRangeInfo` & `setProgress`, plus arbitrary-range minute-tick overload & `drawPositionScale` for `Listen`).
- **Keypad & Figures (`Keypad.kt`)**:
  - `Key`, `Keypad` (`5 × 68 dp` round keys, `9dp` gap, `24dp` above footer, `*`/`#` toggle, `Erase` callback, empty spacers preserving key positions), and `LargeFigure` (`88sp` Light right-filling tabular groups with optional unit sub-labels).
- **Sheet Physics & Non-Activity Compose Host (`DrawerState.kt`, `ComposeViewHost.kt`)**:
  - `DrawerState` + `rememberDrawerState` (`1:1` drag, midpoint haptic tick, `200ms` ease-out settle, zero overshoot).
  - `ComposeViewOwner` (`LifecycleOwner` + `ViewModelStoreOwner` + `SavedStateRegistryOwner` with `attachTo`/`detachFrom`/`createComposeView` for `InputMethodService` and SystemUI overlays).

## How to build and test

Build the library and Robolectric control test suite for `macan`:

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsDesignSystem RamsDesignControlsRoboTests
```

Run the fast host test suite (pure-JVM spec/contrast/button/keypad/scale/status/drawer JUnit tests + Python structural/semantics/zero-Material checks):

```bash
./vos test
```

Run the live Robolectric Compose semantics & touch-target assertions (`>= 48dp` bounds, spoken `contentDescription`, interactive clicks/typing/`setProgress`, `ComposeViewOwner` lifecycle) on the host:

```bash
./vos shell bash vendor/vibeos/ui/design/robotests/run.sh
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

- **Robolectric Native Graphics golden storybook screenshot harness (Task P1.3):** Headless `424 × 933 dp` golden PNG comparison against `guidelines/assets/Screens/*.png` in `vendor/vibeos/ui/screenshot/`.
- **Product inclusion (Task P1.6):** Not yet wired into `vendor/vibeos/ui/rams.mk` or `config/common.mk`.

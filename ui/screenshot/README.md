# RamsOS Host Screenshot Harness (`vendor/vibeos/ui/screenshot/`)

Headless host-side Robolectric Native Graphics (RNG) screenshot harness and 165-screen storybook golden catalog for **VibeOS**, parameterized by `DisplayProfile` (default `DisplayProfile.REFERENCE_PHONE` / `MACAN`: `1272 × 2800 px` at `480 dpi` / `424 × 933 dp`; plus `DisplayProfile.GRIZZLY` placeholder: `1280 × 2856 px` at `480 dpi`).

Every Phase 2–6 RamsOS app and SystemUI surface uses this harness to render Compose screens directly on the Linux build container and diff them with `platform-screenshot-diff-core`'s `MSSIMMatcher` without needing `adb`, an emulator, or physical hardware.

## Modules (`Android.bp`)

| Module | Type | Purpose |
| --- | --- | --- |
| `RamsDisplayProfile` | `java_library` (`sdk_version: "current"`) | Test-only `DisplayProfile` reference phone profiles (`DisplayProfile.MACAN`, `DisplayProfile.GRIZZLY`, `DisplayProfile.REFERENCE_PHONE`). |
| `RamsStorybookCatalog` | `android_library` (`sdk_version: "current"`, `min_sdk_version: "35"`) | Test-only port of all **165** non-study RamsOS storybook mockups (`9` core `Screens.kt` + `6` Four-Places `CategoryStudy.kt` + `150` app screens across `16` apps in `apps/*.kt`) plus `MockScreen`/`Glass`, built strictly on `RamsDesignSystem` and `DisplayProfile`. |
| `RamsScreenshotRuleLib` | `android_library` (`platform_apis: true`) | Reusable JUnit `RamsScreenshotRule(profile = DisplayProfile.REFERENCE_PHONE)` for all Robolectric screenshot suites: configures Robolectric to the requested `DisplayProfile`, disables cursor blink, supports multiple `captureScreen()` calls per test, diffs via `MSSIMMatcher`, and writes 3-panel `[Expected | Actual | Highlighted Diff]` PNGs on regression. |
| `RamsScreenshotStubApp` | `android_app` (`sdk_version: "current"`, `min_sdk_version: "35"`) | Minimal host test APK providing `ComponentActivity` under `Theme.RamsOS` for `RamsDesignSystemRoboTests`. |
| `RamsDesignSystemRoboTests` | `android_robolectric_test` | Golden verification suite (`StorybookGoldenTest` + `FullStorybookRenderTest`) configured with `graphicsMode=NATIVE` and `sdk=36`. |

## Why This Differs Slightly From the Plan Notes

1. **Direct `platform-screenshot-diff-core` instead of `ScreenshotComposeUtilsLib`:** In AOSP 17 (`cp4a`), `ScreenshotComposeUtilsLib` depends on `androidx.compose.material3_material3` and `SystemUI-res`, and wraps test content in Material 3 `PlatformTheme`/`Surface`. Linking `platform-screenshot-diff-core` (`MSSIMMatcher`, `PixelPerfectMatcher`, `ViewCapture`, `HardwareRenderingRule`) directly preserves RamsOS's zero-Material Paper-surface contract.
2. **`sdk=36` in `config/robolectric.properties` instead of `sdk=NEWEST_SDK` (`37`):** In AOSP 17 `cp4a`, `android-all-current-robolectric-r0.jar` (`sdk=37`) migrated `ViewRootImpl.addToDisplayAsUser` to return `AddWindowResult`, while `external/robolectric`'s `ShadowWindowManagerGlobal` checks `sdk > CINNAMON_BUN` (`> 37`), throwing `NoSuchElementException` when launching `ComponentActivity` under `createAndroidComposeRule()`. Pinning `sdk=36` (Baklava) with `android-all-16-robolectric-*.jar` and setting `min_sdk_version: "35"` on stub APKs runs cleanly with `graphicsMode=NATIVE`.
3. **Direct JUnit runner (`run.sh`) instead of `atest-dev`:** Running `atest-dev` invokes Soong to regenerate `module-info.json` (conflicting with concurrent builds unless wrapped in `build.lock`). `run.sh` executes the compiled `RamsDesignSystemRoboTests.jar` directly against `android-all-16-robolectric-*.jar` in ~14 seconds with zero Soong invocation.
4. **Reference profile geometry vs Dec 14 emulator captures:** The handover `handover/RamsOS/mockups/apps/<key>.png` files were captured via `adb screencap` on an emulator with estimated `40 dp` corners, `20 dp` punch-hole at `26 dp`, SystemUI's bottom gesture-nav handle pill, and `#B43619`/`#6B6B6B` on `LightTone`. `DisplayProfile.REFERENCE_PHONE` (`DisplayProfile.MACAN`) keeps the `1272 × 2800` test profile (`45 dp` corners, `25.33 × 47 dp` cutout centred at `23.5 dp`) strictly inside `ui/screenshot` (never read by runtime production code). When comparing against external `adb screencap` handover PNGs, `RamsScreenshotRule` exposes `ignoreEmulatorNavPill = true` to mask only the bottom `440 × 36 px` gesture handle (`y = 2752..2788`, strictly below `KeyboardLow = 22 dp = 66 px`); all Robolectric-to-Robolectric golden diffs run completely unmasked (`ignoreEmulatorNavPill = false`).

## How to Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=${VIBEOS_LUNCH:-vibeos_<device>-cp4a-userdebug} \
  ./vos build RamsDesignSystemRoboTests
```

## How to Run

Run the fast 9-screen representative golden suite + catalog integrity + synthetic regression diff test (~14 s):

```bash
./vos shell bash vendor/vibeos/ui/screenshot/run.sh
```

Run the full 165-screen sweep (optionally diffing all 150 app screens against mounted handover PNGs or saving all rendered PNGs):

```bash
./vos shell env RAMS_SCREENSHOT_JVM_OPTS="-Drams.screenshot.diffAllHandover=true" \
  bash vendor/vibeos/ui/screenshot/run.sh \
  org.vibeos.rams.screenshot.FullStorybookRenderTest
```

Optional JVM properties via `RAMS_SCREENSHOT_JVM_OPTS`:
- `-Drams.screenshot.outputDir=/path`: override output root (default `out/host/linux-x86/rams-screenshots`).
- `-Drams.screenshot.referenceDir=/path`: override handover `mockups/apps` PNG directory (auto-detected at `/home/builder/ui-redesign/handover/RamsOS/mockups/apps` inside `./vos`).
- `-Drams.screenshot.saveRendered=true`: save every captured screen under `<outputDir>/rendered/<name>.png`.
- `-Drams.screenshot.diffAllHandover=true`: enable 150-screen handover diffing inside `FullStorybookRenderTest`.

Output artifacts under `out/host/linux-x86/rams-screenshots/`:
- `representative/<key>.png`: the 9 representative captures from `StorybookGoldenTest`.
- `diffs/<name>.{expected,actual,diff}.png`: 3-panel `[Expected | Actual | Highlighted Diff]` inspection PNGs written on any SSIM failure.
- `regression-check/home-synthetic-regression.diff.png`: synthetic regression proof artifact.

## Using `RamsScreenshotRule` in Phase 2–6 Apps

In your app's `robotests/Android.bp`, define a stub `android_app` (`sdk_version: "current"`, `min_sdk_version: "35"`, `Theme.RamsOS`, declaring `ComponentActivity`) and an `android_robolectric_test` inheriting `RamsCompose-defaults` and linking `RamsScreenshotRuleLib` (plus `RamsStorybookCatalog` if comparing directly against a storybook composable):

```bp
android_robolectric_test {
    name: "RamsCalculatorRoboTests",
    defaults: ["RamsCompose-defaults"],
    srcs: ["src/**/*.kt"],
    static_libs: [
        "RamsDesignSystem",
        "RamsScreenshotRuleLib",
        "RamsStorybookCatalog",
        "platform-screenshot-diff-core",
        "androidx.compose.ui_ui-test",
        "androidx.compose.ui_ui-test-junit4",
        "androidx.test.core",
        "androidx.test.ext.junit",
    ],
    libs: [
        "android.test.runner.stubs.system",
        "android.test.base.stubs.system",
        "android.test.mock.stubs.system",
    ],
    java_resource_dirs: ["config"], // copy config/robolectric.properties (sdk=36, graphicsMode=NATIVE)
    instrumentation_for: "RamsCalculatorRoboApp",
    strict_mode: false,
}
```

In your Kotlin JUnit test:

```kotlin
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class CalculatorScreenshotTest {
    @get:Rule val screenshotRule = RamsScreenshotRule()

    @Test
    fun sumStateMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "calculator-sum",
            expectedContent = StorybookScreens.getValue("calculator-sum"),
            actualContent = { MockScreen(status = "20:14") { CalculatorScreen(sumState) } },
        )
    }
}
```

## What Is Not Done Yet

- Live app & SystemUI screenshot suites (owned by Phases 2–6 tasks as each app/surface lands).
- Physical device hardware GPU vs host RNG cross-check across supported devices (`macan` and `grizzly`).
- Wiring any RamsOS modules into product makefiles (explicitly deferred to `P1.6`; test-only screenshot modules are never shipped on device).

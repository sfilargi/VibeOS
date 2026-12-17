# Phone Navigation Bar in RamsLauncher (`fix23-navbar`)

Implements the phone-mode `TYPE_NAVIGATION_BAR` window, provided insets, gesture navigation handle, and 3-button navigation bar inside `RamsLauncher` (`vendor/vibeos/apps/Launcher/`), started from `RamsTouchInteractionService` just as AOSP `Launcher3` starts `TaskbarManager` from `TouchInteractionService`.

## Why This Track Was Needed

- `com.android.wm.shell.enable_taskbar_on_phones` is `ENABLED, READ_ONLY` in VibeOS (and in stock `CPH2771_17.0.1.200EX01`).
- AOSP 17 SystemUI (`frameworks/base/packages/SystemUI/src/com/android/systemui/navigationbar/NavigationBarControllerImpl.java:269-296`) therefore disables SystemUI's own `NavigationBar0` window on phones and activates `TaskbarDelegate`, delegating the phone navigation bar window to the QuickStep launcher.
- After `Launcher3` / `Launcher3QuickStep` was removed in Release 22, `RamsLauncher` had no `TYPE_NAVIGATION_BAR` window, causing 0 px `navigationBars` insets system-wide, no gesture handle, no 3-button controls, and IME Back-strip overlap on the keyboard.

## What Was Ported

| Component | Location | Reference |
| --- | --- | --- |
| Pure-Kotlin window, insets, visibility, touchability & 3-button ordering spec | `apps/Launcher/src/org/vibeos/launcher/navbar/PhoneNavBarSpec.kt` | `Launcher3` `TaskbarActivityContext.java:956-1054, 1785-1792`, `TaskbarInsetsController.kt:268-369, 449-546`, `TaskbarStashController.java:391-395, 696-775`, `NavbarButtonsViewController.java:370-374, 535-610, 703-752` |
| `TYPE_NAVIGATION_BAR` `LayoutParams`, 4-rotation `paramsForRotation`, and 5 `InsetsFrameProvider`s | `apps/Launcher/src/org/vibeos/launcher/navbar/PhoneNavBarWindowParams.kt` | `Launcher3` `TaskbarActivityContext.java:956-1054`, `TaskbarInsetsController.kt:143-187, 268-369`, `WindowManagerService.java:2710-2721` |
| Stock OnePlus 15R gesture handle view + `RegionSamplingHelper` luma sampling & dark intensity | `apps/Launcher/src/org/vibeos/launcher/navbar/GestureHandleView.kt` | Stock `SystemUI.apk` `OplusNavigationHandle.java:131-149, 548-558`, `oplus-framework-res.apk` (`120dp`/`200dp`), stock `OplusLauncher.apk` `StashedHandleView.java:30-31, 70-83` (`#E6FFFFFF` / `#80000000`, 120 ms), `Launcher3` `StashedHandleViewController.java:155-379` |
| Phone 3-button layout (portrait, landscape `ROTATION_90`, seascape `ROTATION_270`), Back/Home/Recents, IME dismiss rotation, IME switcher, Accessibility button, screen-unpin combo, `BarTransitions` & `KeyButtonRipple` | `apps/Launcher/src/org/vibeos/launcher/navbar/ThreeButtonNavView.kt` | `Launcher3` `NavbarButtonsViewController.java`, `TaskbarNavButtonController.java`, `PhonePortraitNavLayoutter.kt`, `PhoneLandscapeNavLayoutter.kt`, `PhoneSeascapeNavLayoutter.kt`, `TaskbarTransitions.java` |
| Phone navbar window lifecycle manager + `OnComputeInternalInsetsListener` | `apps/Launcher/src/org/vibeos/launcher/navbar/PhoneNavBarController.kt` | `Launcher3` `TaskbarManagerImpl.java`, `PerDisplayTaskbarResource.kt`, `SafeViewManager.kt` |
| `ILauncherProxy` & nav-mode wiring | `apps/Launcher/src/org/vibeos/launcher/quickstep/RamsTouchInteractionService.kt`, `QuickStepController.kt` | `Launcher3` `TISBinder.kt`, `TaskbarNavButtonCallbacksImpl.kt` |
| Permissions & privapp allowlist (`INTERNAL_SYSTEM_WINDOW`, `ALLOW_SLIPPERY_TOUCHES`) | `apps/Launcher/AndroidManifest.xml`, `apps/Launcher/etc/privapp-permissions-org.vibeos.launcher.xml` | `DisplayPolicy.java:1175-1240`, `WindowManagerService.java:10397-10407`, `Session.java:160-165`, `Launcher3/AndroidManifest-common.xml:72-80` |
| Resources (`RamsLauncherRes`) | `apps/Launcher/Android.bp`, `apps/Launcher/robotests/Android.bp`, `apps/Launcher/res/{colors,dimens,strings,drawable/*}` | Stock `SystemUI.apk` / `OplusLauncher.apk` / `Launcher3` vectors |
| Host & Robolectric tests | `apps/Launcher/tests/src/org/vibeos/launcher/PhoneNavBarSpecTest.kt`, `apps/Launcher/robotests/src/org/vibeos/launcher/PhoneNavBarRoboTest.kt`, `tools/vblobs/tests/test_rams_launcher_host.py` | `macan` resolved dimens (`24 dp` / `48 dp` / `32 dp` @ 480 dpi) |

RE specification: `~/.cache/vibeos/home/review/fix23-navbar-spec-2026-12-14.md`.

## Deviations from Stock OxygenOS

1. **Owner process (Launcher vs SystemUI)**: Stock OnePlus 15R patched `SystemUI`'s `NavigationBarControllerImpl.supportsTaskbar()` to return `this.mIsLargeScreen` (false on phones), keeping the phone navbar inside `SystemUI.apk`. VibeOS runs AOSP 17 `SystemUI` where `enable_taskbar_on_phones` is read-only enabled and `TaskbarDelegate` is active, so `RamsLauncher` owns the phone `TYPE_NAVIGATION_BAR` window, matching AOSP 17 `Launcher3` phone mode.
2. **Resolved bar height dimens**: Stock `framework-res.apk` uses `16 dp` gestural / `44 dp` 3-button heights. VibeOS uses AOSP 17 `NavigationBarModeGesturalOverlay` / `NavigationBarMode3ButtonOverlay` dimens resolved dynamically (`24 dp` = `72 px` gestural `navigationBars`, `32 dp` = `96 px` `mandatorySystemGestures`, `48 dp` = `144 px` 3-button), matching AOSP `Launcher3` and the macan overlay contract.
3. **Gesture handle idle fade & OLED burn-in shift**: Stock `OplusNavigationHandle` fades the pill after 2 s idle (`#A8FFFFFF`/`#42000000`) and shifts it +/-1 dp via `ScreenBurnInProtector`. We match stock's active pill shape (`120 dp` portrait / `200 dp` landscape x `4 dp`, `2 dp` radius, `7 dp` bottom margin) and active colors (`#E6FFFFFF` / `#80000000`, 120 ms ARGB transition) driven by WM Shell `RegionSamplingHelper` (and `onNavButtonsDarkIntensityChanged` fallback when luma sampling is off), omitting the ColorOS-specific `OplusAppSwitchManager` idle-fade hook.

## Left Out (Out of Scope)

- Tablet / desktop taskbar with app icons, pinning, overflow, bubbles, education tooltips, Contextual Search / Breeno long-press overrides, and floating rotation suggestion button (`FloatingRotationButton`).
- `OplusLauncher` tablet-only `InsetsSizeOverride(TYPE_INPUT_METHOD)` (not used in AOSP 17 phone mode; IME receives `navigationBars` directly and draws its own `NavigationBarFrame` in gesture mode when `config_imeDrawsImeNavBar=true`).

## On-Phone Verification Checks

```bash
# 1. Verify TYPE_NAVIGATION_BAR ("Taskbar") window exists and provides 72 px (24 dp @ 480 dpi) navigationBars inset in gesture mode
adb shell dumpsys window | grep -E "InsetsSource.*navigationBars"
# Expected: InsetsSource ... type=navigationBars frame=[0,2728][1272,2800] (bottom = 72 px = 24 dp at 480 dpi) visible=true

adb shell dumpsys window windows | grep -E "Window #.*Taskbar|ty=NAVIGATION_BAR"
# Expected: Window #... Taskbar with ty=NAVIGATION_BAR owned by org.vibeos.launcher

# 2. Verify RamsTouchInteractionService & PhoneNavBarController state
adb shell dumpsys activity service org.vibeos.launcher/.quickstep.RamsTouchInteractionService
# Expected: boundToSystemUi=true, windowAttached=true, navBarMode=2, size=-1x72,
#           5 providedInsets (navigationBars 72px, tappableElement 0, mandatorySystemGestures 96px, systemGestures L/R)

# 3. Verify permissions granted on org.vibeos.launcher
adb shell dumpsys package org.vibeos.launcher | grep -E "STATUS_BAR_SERVICE|INTERNAL_SYSTEM_WINDOW|ALLOW_SLIPPERY_TOUCHES|READ_FRAME_BUFFER"
# Expected: all granted=true

# 4. Visual & IME checks (interactive)
# - Gesture handle (120 dp x 4 dp pill, dark #80000000 on Paper, light #E6FFFFFF on dark apps) is visible on Home and in apps.
# - Open RamsSettings and scroll to bottom: content ends cleanly above the gesture handle.
# - Open any text input with RamsKeyboard: the IME Back/dismiss strip sits cleanly below the bottom key row and does not overlap keys.

# 5. Verify 3-button mode and switch back to gestural
adb shell cmd overlay enable com.android.internal.systemui.navbar.threebutton
adb shell dumpsys window | grep -E "InsetsSource.*navigationBars"
# Expected: bottom = 144 px (48 dp at 480 dpi); Back, Home, and Overview buttons render and function;
#           opening keyboard rotates Back down and shows IME switcher when multiple IMEs exist.

# Switch back to gesture navigation
adb shell cmd overlay enable com.android.internal.systemui.navbar.gestural
adb shell dumpsys window | grep -E "InsetsSource.*navigationBars"
# Expected: bottom = 72 px (24 dp at 480 dpi); swipe-up Home, swipe-up-and-hold Recents,
#           bottom quick-switch, and side edge-back gestures all work normally.
```

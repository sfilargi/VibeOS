# RamsLauncher (`vendor/vibeos/apps/Launcher/`)

Privileged system unified **Home + QuickStep + Recents** app for **RamsOS** (`org.vibeos.launcher`, installed to `/system_ext/priv-app/RamsLauncher`, overriding `Launcher3QuickStep` and `Launcher3`).

Implements:
- The settled RamsOS **Four Places** Home (`CategoryHomeMockup`), shelved `All apps` (`CategoryAppsMockup`), and live Place pages (`Communication`, `Entertainment`, `Tools`) promoted in Phase 6 (`P6.6`, Owner `DECISION-1` Option A, omitting unbuilt `Watch`, `Read`, and `Machine` per `DECISION-2` & Rule 7), while keeping the Five-Tools Index (`HomeMockup`) + alphabetical `AllAppsDrawer` selectable via `PrimaryToolsStore`.
- **Transparent Home over System Wallpaper (`Theme.RamsLauncher.Home` + `WallpaperContrast.kt`)**: per Owner decision (2026-12-17), the system default wallpaper is plain RamsOS Paper white (`#F2F2F0`, set via `VibeOSRamsFrameworkRes` `default_wallpaper.png`, with no wallpaper picker shipped), and both Lockscreen and Home render transparently over it. `MainActivity` and fallback `RecentsActivity` use `Theme.RamsLauncher.Home` (`windowBackground = @android:color/transparent`, `windowShowWallpaper = true`, `windowIsTranslucent = false`, matching stock `OplusLauncher` `BaseLauncherTheme` / `ActivityTheme` and AOSP Launcher3 `BaseLauncherTheme`). Home renders its text and tiles directly over the system wallpaper with foreground colors, text shadow (`#B0000000` on dark wallpapers, none on light/paper white), and system bar icon contrast driven live by `WallpaperManager` `HINT_SUPPORTS_DARK_TEXT` (`LauncherWallpaperColorHints` + `LauncherSystemUiController`, sharing `RamsWallpaperContrastSpec` with `RamsLockscreen`). All apps, Places drawer, Place detail, and Ledger keep opaque `Rams.Paper` (`#F2F2F0`) surfaces and flip system bar icons to dark while open.
- **Unified QuickStep & Gesture Navigation (`RamsTouchInteractionService` + `QuickStepController`)**: replaces `Launcher3QuickStep` completely (reversing legacy `DECISION-4`). Bound by SystemUI's `LauncherProxyService` via `android.intent.action.QUICKSTEP_SERVICE` and framework `config_recentsComponentName`. Because Home and QuickStep live in one app:
  - Bottom-edge swipe-up on Home is handled **in-process** inside `MainActivity` with no WM `RecentsTransition` — eliminating the two-launcher window shrink completely.
  - Swipe up from an app smoothly animates the app leash into Home over the system wallpaper (`toHome = true, sendUserLeaveHint = true`).
  - Swipe up and hold (from an app or Home) opens **Recents** (`RecentsOverlay`) over the wallpaper scrim.
  - Horizontal swipe along the bottom bar quick-switches between recent tasks (or from Home into the most recent app).
  - 3-button Overview button (`onOverviewToggle` / `onOverviewShown` / `onOverviewHidden`) opens and toggles Recents.
  - Back edges remain owned by SystemUI `EdgeBackGestureHandler`.
- **Wallpaper-Scrim Recents (`RecentsOverlay` + `RecentsActivity`)**: translucent `#401B1B1B` scrim over the live system wallpaper (matching stock `OplusLauncher` `OverviewState.java:201` 25% `wallpaper_popup_scrim`), hiding Home underneath while open (Launcher3 `OverviewState.java:110-117`), horizontal snap-scrolling task cards (newest centered first, older to the left), live task snapshots via `TaskSnapshotManager` / WM Shell `IRecentTasks`, Work and fail-closed Private Space profile handling, lock-task / screen-pinning rules, swipe-up-to-dismiss, tap-to-open, tap empty background or Back/Close to return Home, and `"Clear all"`. Hosted directly inside `MainActivity` when `RamsLauncher` holds `ROLE_HOME`, and inside `RecentsActivity` (`ACTIVITY_TYPE_RECENTS`, `Theme.RamsLauncher.Home`) when a third-party launcher holds `ROLE_HOME`.

## Structure

| File | Role |
| --- | --- |
| `Android.bp` | Builds `RamsLauncherLib` (linking `SystemUISharedLib`, `RamsDesignSystem`, `RamsKeyboardLib`, `RamsLedgerLib`), `RamsLauncher` (`android_app`, `/system_ext/priv-app`, `platform_apis: true`, `certificate: "platform"`, `overrides: ["Launcher3QuickStep", "Launcher3"]`), and `/system_ext/etc/{permissions,default-permissions}/*`. |
| `AndroidManifest.xml` | Declares `.MainActivity` (`CATEGORY_HOME` `priority="10"`, `directBootAware="true"`, no `CATEGORY_LAUNCHER`), `.quickstep.RamsTouchInteractionService` (`ACTION_QUICKSTEP_SERVICE`, `STATUS_BAR_SERVICE`, `directBootAware="true"`), `.recents.RecentsActivity` (`excludeFromRecents="true"`, `launchMode="singleTask"`, `taskAffinity=""`), Ledger service/provider, and QuickStep/Recents permissions. |
| `etc/privapp-permissions-org.vibeos.launcher.xml` | Allowlists the 5 privileged QuickStep/Recents permissions (`ACCESS_HIDDEN_PROFILES_FULL`, `BROADCAST_CLOSE_SYSTEM_DIALOGS`, `CONTROL_REMOTE_APP_TRANSITION_ANIMATIONS`, `START_TASKS_FROM_RECENTS`, `STOP_APP_SWITCHES`). |
| `etc/default-permissions-org.vibeos.launcher.xml` | Pre-grants `READ_CALENDAR`, `READ_CONTACTS`, and `READ_MEDIA_IMAGES` (`fixed="false"`, user-revocable). |
| `res/values/styles.xml` | Declares `Theme.RamsLauncher.Home` (`windowBackground = @android:color/transparent`, `windowShowWallpaper = true`, `windowIsTranslucent = false`, `colorBackgroundCacheHint = @null`) without modifying `Theme.RamsOS` for other apps. |
| `res/values/arrays.xml` | Declares empty `back_gesture_blocking_activities` read by SystemUI `EdgeBackGestureHandler`. |
| `src/org/vibeos/launcher/WallpaperContrastSpec.kt`, `WallpaperContrast.kt` | Pure-JVM wallpaper-hint palette and 5-slot `SystemUiStateResolver` (host-tested via `./vos test`), plus `LauncherWallpaperColorHints` (`WallpaperManager.OnColorsChangedListener`) and `LauncherSystemUiController`. |
| `src/org/vibeos/launcher/quickstep/GestureStateMachine.kt` | Pure-Kotlin `NavBarMode`, `SystemUiGesturePolicy`, `HitRegionSpec`, `MotionPauseClassifier`, `GestureClassifier`, and `AppWindowTransformSpec` (host-tested via `./vos test`). |
| `src/org/vibeos/launcher/quickstep/QuickStepController.kt` | Process-wide coordinator bridging `ILauncherProxy`, `ISystemUiProxy`, WM Shell `IRecentTasks` / `IRecentsAnimationRunner` / `IRecentsAnimationController`, `SurfaceControl.Transaction` drag/settle animations, in-process Home gestures, and 3-button Overview. |
| `src/org/vibeos/launcher/quickstep/RamsTouchInteractionService.kt` | `QUICKSTEP_SERVICE` bound by SystemUI `LauncherProxyService`; manages `InputMonitorCompat` lifecycle in sync with navigation mode (`Settings.Secure.navigation_mode` / overlay config), replies to `onUnbind`, and implements `dumpsys` diagnostics. |
| `src/org/vibeos/launcher/recents/RecentsModel.kt` | Pure-Kotlin task filtering, fail-closed Private Space hiding, Work/Private/Split card formatting, dismissal, and quick-switch ordering rules (host-tested via `./vos test`). |
| `src/org/vibeos/launcher/recents/RecentsRepository.kt` | Queries WM Shell `IRecentTasks.getRecentTasks()`, captures/loads `TaskSnapshot` bitmaps via `ActivityManagerWrapper` / `TaskSnapshotManager`, resolves cross-profile labels, and executes task launch/remove/clear-all. |
| `src/org/vibeos/launcher/recents/RecentsOverlay.kt` | Wallpaper-scrim Compose Recents UI (horizontal snap carousel, swipe-up-to-dismiss, tap-to-open, `"Clear all"`, empty state, wallpaper-hint contrast). |
| `src/org/vibeos/launcher/recents/RecentsActivity.kt` | Fallback `ACTIVITY_TYPE_RECENTS` activity named in framework `config_recentsComponentName` for third-party launcher `ROLE_HOME` users. |
| `src/org/vibeos/launcher/LauncherCatalogSpec.kt` | Pure-Kotlin package-to-tool mapping, monogram fallback, profile suffixes, locale-aware sorting, Private Space sectioning, and `LauncherLayerState` (including `recentsOpen`). |
| `src/org/vibeos/launcher/InstalledAppsRepository.kt` | Live `LauncherApps` catalog across Personal, Work, and Private Space profiles. |
| `src/org/vibeos/launcher/HomeScreen.kt`, `AllAppsDrawer.kt`, `LauncherRoot.kt`, `places/`, `MainActivity.kt` | Four Places Home, All apps shelves/drawer, Place pages, Ledger sheet, and unified Home+Recents coordinator. |
| `tests/` | Pure-JVM JUnit suite (`run.sh`, invoked by `./vos test` via `tools/vblobs/tests/test_rams_launcher_host.py`). |
| `robotests/` | Host Robolectric Android, Compose, and Native Graphics (`graphicsMode=NATIVE`, `sdk=36`) test & golden screenshot suite (`RamsLauncherRoboTests`). |

## Deviations from Stock OxygenOS

- **Visual design**: Home draws transparently over the system wallpaper with RamsOS typography, Four-Places tiles, and stock/Launcher3 `HINT_SUPPORTS_DARK_TEXT` contrast; Recents draws a translucent `#401B1B1B` scrim over the live wallpaper without OxygenOS static wallpaper blur cache, split-pair creation, Breeno, or floating-window shortcuts (Owner Rules 3 & 7). All apps, Places drawer, Place detail, and Ledger keep flat opaque `Rams.Paper` (`#F2F2F0`) surfaces.
- **Wallpaper brightness sampling**: Uses standard AOSP/stock `WallpaperManager.getWallpaperColors(FLAG_SYSTEM)` + `OnColorsChangedListener` (`HINT_SUPPORTS_DARK_TEXT`) rather than stock OplusLauncher's privileged bitmap brightness sampler (`d0c.java`).
- **Wallpaper zoom, Monet, & wallpaper picker**: Per Owner decision (2026-12-17), `VibeOSRamsSystemUIRes` keeps `config_wallpaperZoomEnabled = false` and `flag_monet = false`, `RamsLauncher` does not drive `WallpaperManager.setWallpaperZoomOut()`, and `LiveWallpapersPicker` / `ThemePicker` / `WallpaperCropper` remain removed (`config/removed-apps.txt:9-13`). The default wallpaper is plain paper white (`#F2F2F0`).
- **Split-screen creation**: Split-pair *display*, launch, and dismissal in Recents are supported (`GroupedTaskInfo.TYPE_SPLIT`), while interactive split-screen entry shortcuts from Recents are omitted (matching RamsOS single-task focus).
- **OTA `ROLE_HOME` migration**: Because `Launcher3QuickStep` is completely removed via `overrides`, AOSP `RoleService` + `HomeRoleBehavior` automatically purges the absent `com.android.launcher3` and grants `ROLE_HOME` to `org.vibeos.launcher` (`priority="10"`) on first boot after OTA for all users with zero prompt; the legacy synchronous `RamsHomeRoleUpgradeService` (W-22) has been removed.

## How to Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsLauncher VibeOSRamsFrameworkRes SystemUI services RamsLauncherRoboTests
```

## How to Test

```bash
./vos test
./vos shell bash vendor/vibeos/apps/Launcher/robotests/run.sh
./vos blobs policy-check macan
```

## On-Phone Verification Checks

```bash
# 1. Confirm Launcher3 is completely gone from the device
adb shell pm list packages | grep -i launcher3
# Expected: empty output (exit code 1).

# 2. Confirm ROLE_HOME is org.vibeos.launcher (user 0 and any secondary user)
adb shell cmd role get-role-holders android.app.role.HOME
# Expected: org.vibeos.launcher

# 3. Confirm framework config_recentsComponentName & SystemUI LauncherProxyService binding
adb shell dumpsys activity service com.android.systemui/.SystemUIService | grep -A15 -E "LauncherProxyService|mRecentsComponentName"
# Expected: mRecentsComponentName=ComponentInfo{org.vibeos.launcher/org.vibeos.launcher.recents.RecentsActivity},
#           mIsEnabled=true, mBound=true, mLauncherProxy!=null.

adb shell dumpsys activity service org.vibeos.launcher/.quickstep.RamsTouchInteractionService
# Expected: boundToSystemUi=true, inputMonitor=true (in gesture mode),
#           defaultHome=true, systemUiProxy=true, recentTasks=true, shellTransitions=true.

# 4. Confirm privileged & recents permissions on org.vibeos.launcher
adb shell dumpsys package org.vibeos.launcher | grep -E "MANAGE_ACTIVITY_TASKS|MONITOR_INPUT|CONTROL_REMOTE_APP_TRANSITION_ANIMATIONS|START_TASKS_FROM_RECENTS|REMOVE_TASKS|READ_FRAME_BUFFER|BROADCAST_CLOSE_SYSTEM_DIALOGS|STOP_APP_SWITCHES|ACCESS_HIDDEN_PROFILES_FULL|STATUS_BAR_SERVICE"
# Expected: all listed permissions granted=true.

# 5. Transparent Home over wallpaper & contrast checks
adb shell dumpsys window windows | grep -A3 org.vibeos.launcher
# Expected: SHOW_WALLPAPER present in the org.vibeos.launcher/.MainActivity window flags.
#
# Interactive wallpaper checks:
# - Boot: the wallpaper visible before Home is the exact same wallpaper Home then shows
#   behind its clock, Places rows, and buttons (no opaque paper flash on boot).
# - Dark wallpaper: Home text is crisp white with a subtle dark drop shadow; transient status
#   bar icons and navigation bar handle/buttons are light.
# - Switch to a light wallpaper: Home text flips to dark with no shadow, and status bar /
#   navigation bar icons flip to dark automatically without restarting the launcher.
# - Open All apps, Place detail, or Ledger: opaque Paper (#F2F2F0) surface covers Home and
#   system bar icons stay dark; closing returns to wallpaper-driven contrast.
# - Swipe up and hold for Recents: translucent dark scrim over live wallpaper shows recent
#   task cards cleanly without Home text bleeding through behind them.
#
# 6. Gesture navigation & Recents checks (interactive)
# - Swipe up from bottom bar while on Home (quick flick): Home stays calm over the wallpaper; zero window shrink.
# - Swipe up and hold from bottom bar while on Home: Recents opens smoothly over the wallpaper scrim.
# - Open an app -> swipe up from bottom bar: app shrinks smoothly into Home over the wallpaper.
# - Open an app -> swipe up and hold: Recents opens showing the app's snapshot card over the wallpaper scrim.
# - In Recents: swipe horizontally to browse cards, swipe a card up to dismiss, tap a card to open, tap "Clear all" to clear.
# - Open two apps -> swipe right/left along the bottom bar: quick-switches between them.
# - Switch Settings -> System -> Navigation mode -> 3-button navigation -> tap Overview button: opens Recents cleanly; tap again to return.
# - Switch back to Gesture navigation -> confirm gestures resume immediately without reboot.
#
# 7. Drawer, Places, and Place detail slow-drag scrolling & touch-blocking checks (interactive)
# - Open All apps (both Four Places shelves and Five-Tools A-Z list), drag slowly up and down:
#   the list follows the finger from the first pixels past touch slop without stalling.
# - Pull down when the list is at the top: the drawer follows 1:1 and closes past halfway (or on downward flick).
# - While the drawer is partially open, push up on the list: it finishes opening and hands remaining travel to the list.
# - Open a Place detail page (e.g. Tools) with overflowing rows and drag slowly up and down: the list scrolls smoothly.
# - Tap and long-press empty Paper areas in open All apps or Place detail: Home underneath never opens or reacts.
```

## What Is Not Done Yet

- On-device verification of gesture navigation physics, OTA removal of `com.android.launcher3` from Release 21, and 3-button Overview on `macan` hardware.
- `Watch`, `Read`, and `Machine` tiles/surfaces (hidden per Owner `DECISION-2` & Rule 7).
- User-facing Settings UI for switching between Four Places (default) and Five-Tools Index or editing custom primary Home tools.

# RamsLauncher (`vendor/vibeos/apps/Launcher/`)

Privileged system unified **Home + QuickStep + Recents** app for **RamsOS** (`org.vibeos.launcher`, installed to `/system_ext/priv-app/RamsLauncher`, overriding `Launcher3QuickStep` and `Launcher3`).

Implements:
- The settled RamsOS **Four Places** Home (`CategoryHomeMockup`), shelved `All apps` (`CategoryAppsMockup`), and live Place pages (`Communication`, `Entertainment`, `Tools`) promoted in Phase 6 (`P6.6`, Owner `DECISION-1` Option A, omitting unbuilt `Watch`, `Read`, and `Machine` per `DECISION-2` & Rule 7), while keeping the Five-Tools Index (`HomeMockup`) + alphabetical `AllAppsDrawer` selectable via `PrimaryToolsStore`.
- **Unified QuickStep & Gesture Navigation (`RamsTouchInteractionService` + `QuickStepController`)**: replaces `Launcher3QuickStep` completely (reversing legacy `DECISION-4`). Bound by SystemUI's `LauncherProxyService` via `android.intent.action.QUICKSTEP_SERVICE` and framework `config_recentsComponentName`. Because Home and QuickStep live in one app:
  - Bottom-edge swipe-up on Home is handled **in-process** inside `MainActivity` with no WM `RecentsTransition` — eliminating the two-launcher window shrink and AOSP wallpaper flash completely.
  - Swipe up from an app smoothly animates the app leash into flat Paper Home (`toHome = true, sendUserLeaveHint = true`).
  - Swipe up and hold (from an app or Home) opens Paper-styled **Recents** (`RecentsOverlay`).
  - Horizontal swipe along the bottom bar quick-switches between recent tasks (or from Home into the most recent app).
  - 3-button Overview button (`onOverviewToggle` / `onOverviewShown` / `onOverviewHidden`) opens and toggles Paper Recents.
  - Back edges remain owned by SystemUI `EdgeBackGestureHandler`.
- **Paper-Styled Recents (`RecentsOverlay` + `RecentsActivity`)**: flat opaque `Rams.Paper` (`#F2F2F0`) surface, horizontal snap-scrolling task cards (newest centered first, older to the left), live task snapshots via `TaskSnapshotManager` / WM Shell `IRecentTasks`, Work and fail-closed Private Space profile handling, lock-task / screen-pinning rules, swipe-up-to-dismiss, tap-to-open, tap empty paper or Back/Close to return Home, and `"Clear all"`. Hosted directly inside `MainActivity` when `RamsLauncher` holds `ROLE_HOME`, and inside `RecentsActivity` (`ACTIVITY_TYPE_RECENTS`) when a third-party launcher holds `ROLE_HOME`.

## Structure

| File | Role |
| --- | --- |
| `Android.bp` | Builds `RamsLauncherLib` (linking `SystemUISharedLib`, `RamsDesignSystem`, `RamsKeyboardLib`, `RamsLedgerLib`), `RamsLauncher` (`android_app`, `/system_ext/priv-app`, `platform_apis: true`, `certificate: "platform"`, `overrides: ["Launcher3QuickStep", "Launcher3"]`), and `/system_ext/etc/{permissions,default-permissions}/*`. |
| `AndroidManifest.xml` | Declares `.MainActivity` (`CATEGORY_HOME` `priority="10"`, `directBootAware="true"`, no `CATEGORY_LAUNCHER`), `.quickstep.RamsTouchInteractionService` (`ACTION_QUICKSTEP_SERVICE`, `STATUS_BAR_SERVICE`, `directBootAware="true"`), `.recents.RecentsActivity` (`excludeFromRecents="true"`, `launchMode="singleTask"`, `taskAffinity=""`), Ledger service/provider, and QuickStep/Recents permissions. |
| `etc/privapp-permissions-org.vibeos.launcher.xml` | Allowlists the 5 privileged QuickStep/Recents permissions (`ACCESS_HIDDEN_PROFILES_FULL`, `BROADCAST_CLOSE_SYSTEM_DIALOGS`, `CONTROL_REMOTE_APP_TRANSITION_ANIMATIONS`, `START_TASKS_FROM_RECENTS`, `STOP_APP_SWITCHES`). |
| `etc/default-permissions-org.vibeos.launcher.xml` | Pre-grants `READ_CALENDAR`, `READ_CONTACTS`, and `READ_MEDIA_IMAGES` (`fixed="false"`, user-revocable). |
| `res/values/arrays.xml` | Declares empty `back_gesture_blocking_activities` read by SystemUI `EdgeBackGestureHandler`. |
| `src/org/vibeos/launcher/quickstep/GestureStateMachine.kt` | Pure-Kotlin `NavBarMode`, `SystemUiGesturePolicy`, `HitRegionSpec`, `MotionPauseClassifier`, `GestureClassifier`, and `AppWindowTransformSpec` (host-tested via `./vos test`). |
| `src/org/vibeos/launcher/quickstep/QuickStepController.kt` | Process-wide coordinator bridging `ILauncherProxy`, `ISystemUiProxy`, WM Shell `IRecentTasks` / `IRecentsAnimationRunner` / `IRecentsAnimationController`, `SurfaceControl.Transaction` drag/settle animations, in-process Home gestures, and 3-button Overview. |
| `src/org/vibeos/launcher/quickstep/RamsTouchInteractionService.kt` | `QUICKSTEP_SERVICE` bound by SystemUI `LauncherProxyService`; manages `InputMonitorCompat` lifecycle in sync with navigation mode (`Settings.Secure.navigation_mode` / overlay config), replies to `onUnbind`, and implements `dumpsys` diagnostics. |
| `src/org/vibeos/launcher/recents/RecentsModel.kt` | Pure-Kotlin task filtering, fail-closed Private Space hiding, Work/Private/Split card formatting, dismissal, and quick-switch ordering rules (host-tested via `./vos test`). |
| `src/org/vibeos/launcher/recents/RecentsRepository.kt` | Queries WM Shell `IRecentTasks.getRecentTasks()`, captures/loads `TaskSnapshot` bitmaps via `ActivityManagerWrapper` / `TaskSnapshotManager`, resolves cross-profile labels, and executes task launch/remove/clear-all. |
| `src/org/vibeos/launcher/recents/RecentsOverlay.kt` | Paper-styled Compose Recents UI (horizontal snap carousel, swipe-up-to-dismiss, tap-to-open, `"Clear all"`, empty state). |
| `src/org/vibeos/launcher/recents/RecentsActivity.kt` | Fallback `ACTIVITY_TYPE_RECENTS` activity named in framework `config_recentsComponentName` for third-party launcher `ROLE_HOME` users. |
| `src/org/vibeos/launcher/LauncherCatalogSpec.kt` | Pure-Kotlin package-to-tool mapping, monogram fallback, profile suffixes, locale-aware sorting, Private Space sectioning, and `LauncherLayerState` (including `recentsOpen`). |
| `src/org/vibeos/launcher/InstalledAppsRepository.kt` | Live `LauncherApps` catalog across Personal, Work, and Private Space profiles. |
| `src/org/vibeos/launcher/HomeScreen.kt`, `AllAppsDrawer.kt`, `LauncherRoot.kt`, `places/`, `MainActivity.kt` | Four Places Home, All apps shelves/drawer, Place pages, Ledger sheet, and unified Home+Recents coordinator. |
| `tests/` | Pure-JVM JUnit suite (`run.sh`, invoked by `./vos test` via `tools/vblobs/tests/test_rams_launcher_host.py`). |
| `robotests/` | Host Robolectric Android, Compose, and Native Graphics (`graphicsMode=NATIVE`, `sdk=36`) test & golden screenshot suite (`RamsLauncherRoboTests`). |

## Deviations from Stock OxygenOS

- **Visual design**: Flat opaque `Rams.Paper` (`#F2F2F0`) surface with RamsOS typography, monochrome glyphs, and `Clear all` footer button instead of OxygenOS blurred wallpaper carousel / split-pair creation / Breeno / floating-window shortcuts (RamsOS `DESIGN-RULES.md`, Owner Rules 3 & 7).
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

# 5. Gesture navigation & Recents checks (interactive)
# - Swipe up from bottom bar while on Home (quick flick): Home stays calm on Paper; zero window shrink, zero wallpaper flash.
# - Swipe up and hold from bottom bar while on Home: Paper Recents opens smoothly with zero wallpaper flash.
# - Open an app -> swipe up from bottom bar: app shrinks smoothly into Paper Home with zero wallpaper flash.
# - Open an app -> swipe up and hold: Paper Recents opens showing the app's snapshot card.
# - In Recents: swipe horizontally to browse cards, swipe a card up to dismiss, tap a card to open, tap "Clear all" to clear.
# - Open two apps -> swipe right/left along the bottom bar: quick-switches between them.
# - Switch Settings -> System -> Navigation mode -> 3-button navigation -> tap Overview button: opens Paper Recents cleanly; tap again to return.
# - Switch back to Gesture navigation -> confirm gestures resume immediately without reboot.
#
# 6. Drawer, Places, and Place detail slow-drag scrolling & touch-blocking checks (interactive)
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

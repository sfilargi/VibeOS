# RamsLauncher (`vendor/vibeos/apps/Launcher/`)

Privileged system unified **Home + QuickStep + Recents** app for **VibeOS v5.1** (`org.vibeos.launcher`, installed to `/system_ext/priv-app/RamsLauncher`, overriding `Launcher3QuickStep` and `Launcher3`).

## What Changed in VibeOS v5.1

Replaced the hardcoded four-row Home screen (`Communication`, `Entertainment`, `Tools`, `Machine`) and removed the `Communication` category screen (per owner decision 2026-12-18) with a stock-Android-style **free-placement Home screen** built strictly from the VibeOS v5 design system (`com.vibeos.ui.*` in `RamsDesignSystem`), preserving all QuickStep, Recents, gesture navigation, 3-button nav bar, and Private Space behaviour. In release 30, the Ledger (`ui/ledger`) was removed: Home keeps the status bar visible (so the first top-edge swipe reaches SystemUI Dual Shade directly) and pulling down anywhere in the middle of Home opens the Notifications shade (`StatusBarManager.expandNotificationsPanel()`).

### Surfaces
- **Free-Placement Home (`workspace/WorkspaceHomeScreen.kt`, `workspace/WorkspaceSpec.kt`, `workspace/WorkspaceDatabase.kt`, `workspace/WorkspaceRepository.kt`):**
  - Multi-page `4 × 5` free grid (`HorizontalPager`) with page indicator dots, `56 dp` outlined-circle app icons + captions, and a fixed 4-slot bottom dock (`BottomFloating` look: opaque black circles with `20 dp / 14 dp` `blackHalo`).
  - Direct-Boot-safe SQLite `favorites` table (`rams_launcher_workspace.db`, matching AOSP Launcher3 `LauncherSettings.Favorites`: `container`, `screen`, `cellX`, `cellY`, `spanX`, `spanY`, `itemType`, `appWidgetId`, `appWidgetProvider`, `profileId`, `rank`).
  - First run seeds once from the prior v5.1 Home contents (minus the removed `Communication` entry): fixed dock holds **Phone**, **Messages**, **Camera**, **Settings**; page 0 holds **Mail**, **Contacts**, **Photos**, **Listen**, **Calendar**, **Calculator**, **Notes**, **Clock**, **Files**, **Battery**, and **Network**.
  - Uninstalling a package (`LauncherApps.Callback.onPackageRemoved`) removes its workspace/dock/folder items, dissolves any folder left with one item, and releases its `appWidgetId`s.
  - **Drag and drop:** Long-press (`HapticFeedbackConstants.LONG_PRESS`) any app, folder, or widget to reorder (pushing conflicting items aside to nearest vacant cells), move between desktop and dock, edge-flip to adjacent/new pages, or drop onto floating top targets (`Remove` / `Cancel`, `App info` via `LauncherApps.startAppDetailsActivity`, and `Resize` for widgets), with `HapticFeedbackConstants.CONFIRM` on drop.
  - **Folders (`workspace/FolderOverlay.kt`):** Drop an app onto the center of another app or folder to create/append a folder; tap the 2×2 preview icon to open, rename inline, launch apps, long-press to move out, or remove items (dissolving automatically into the final remaining app when one item is left).
  - **Home options (`workspace/HomeOptionsOverlay.kt`):** Long-press empty workspace space to open `"Widgets"` and `"Wallpaper"` (`Intent.ACTION_SET_WALLPAPER`).
- **AppWidgets (`widgets/LauncherWidgetHost.kt`, `widgets/WidgetPickerScreen.kt`, `widgets/AppWidgetResizeOverlay.kt`):**
  - Hosts real Android AppWidgets via `AppWidgetHost` (`APPWIDGET_HOST_ID = 1024`), holding platform-privileged `BIND_APPWIDGET` (`privapp-permissions-org.vibeos.launcher.xml`), with `bindAppWidgetIdIfAllowed` + `ACTION_APPWIDGET_BIND` fallback and `startAppWidgetConfigureActivityForResult` configuration flow.
  - Searchable, app-grouped v5 `WidgetPickerScreen` (`PinnedHeaderScaffold` + `FloatingSearchField`).
  - Interactive `AppWidgetResizeOverlay` with 4 edge handles clamped to `minSpan`/`maxSpan` and grid bounds.
- **Bottom Search Bar & Universal On-Device Search (`search/HomeSearchScreen.kt`, `search/HomeSearchProviders.kt`, `search/HomeSearchSpec.kt`):**
  - Floating bottom `FloatingSearchPill` (`bottom = 48 dp`, opaque black fill, `1.5 dp` cream outline, `20 dp / 14 dp` `blackHalo`).
  - Opens `HomeSearchScreen` searching strictly on-device (no web results, zero network):
    - **Apps** from `InstalledAppsRepository`.
    - **Contacts** from `ContactsContract` (`READ_CONTACTS`, pre-granted & user-revocable; direct Call, Message, and Contact open actions).
    - **Settings pages** from `SearchIndexablesContract.PROVIDER_INTERFACE` (`READ_SEARCH_INDEXABLES`, matching AOSP `SettingsIntelligence`) merged with VibeOS `org.vibeos.settings` direct routes.
- **App Drawer / All Apps (`AllAppsDrawer.kt`):**
  - Opened via upward swipe on Home (`DrawerState`) or `ACTION_ALL_APPS`, using `PinnedHeaderScaffold` with opaque haloed `AllAppsSearchPill`, Work/Private Space support, and embedded `VibeKeyboard`.
  - Long-pressing any non-private app closes the drawer (`alpha = 0f` at `translationY = 0f` during pointer drag) so the user can drag and drop it straight onto Home or dock.
- **Recents & Nav Bar (`recents/*`, `quickstep/*`, `navbar/*`):**
  - Unchanged v5 dark styling, QuickStep gesture handling, and RegionSampling navbar contrast.
- **Orange Notification Dots (`notifications/NotificationDotSpec.kt`, `notifications/LauncherNotificationListener.kt`, `notifications/NotificationDotUi.kt`):**
  - Ports AOSP Launcher3's `NotificationListener` + `DotInfo` + `FolderDotInfo` + `PopupDataProvider` + `DotRenderer` geometry and AOSP `BadgeExtractor` filtering rules (channel `canShowBadge`, DND `SUPPRESSED_EFFECT_BADGE`, suppressed bubbles, ongoing on `"miscellaneous"`, group summaries, empty title/text, profile scoping by user serial, excluding direct Settings shortcuts).
  - Declared as `.notifications.LauncherNotificationListener` (`BIND_NOTIFICATION_LISTENER_SERVICE`) in `AndroidManifest.xml` and registered as a privileged system listener via `NotificationListenerService.registerAsSystemService` (authorized by `STATUS_BAR_SERVICE`, matching SystemUI and stock OnePlus `OplusLauncher`) so dots work immediately on clean install and OTA without `config_defaultListenerAccessPackages`.
  - Observes `Settings.Secure.NOTIFICATION_BADGING` ("Notification dots", default on `1`): toggling off immediately hides all dots and unregisters the listener; toggling back on re-registers and refreshes.
  - Renders v5 orange `AccentDot` (`VibeTheme.colors.accent` = `#F26B1F`, no numeric counts) with a `1.5 dp` black cutout ring at the 45° top-right perimeter of circular icons (mirrored in RTL) across every app icon surface: Home grid, fixed dock, closed folders (when any contained app has a dot), open folder cells, All apps drawer, and Home search results.

## Deviations from Mockups (with Reasons)

1. **`Home.dc.html` retired:** The hardcoded four-row Home mockup no longer applies after moving to the free-placement workspace with widgets, folders, dock, and bottom search bar (owner decision 2026-12-18). `v5-launcher` has been removed from `v5-score-list.txt`; all new screens are built solely from v5 design tokens/components and captured as Robolectric visual review PNGs (`FreeHome_*`).
2. **`Communication.dc.html` removed:** Retired per owner decision 2026-12-18 (`CommunicationScreen.kt`, `CommunicationContactsProvider.kt`, `CommunicationScreenTest.kt` deleted). Phone, Messages, and Contacts remain regular apps.
3. **No dead controls / no web search:** Search is strictly on-device (Apps, Contacts, Settings); contacts are omitted cleanly when `READ_CONTACTS` is denied or the address book is empty.

## Structure

| File | Role |
| --- | --- |
| `Android.bp` | Builds `RamsLauncherLib`, `RamsLauncher` (`/system_ext/priv-app`, overrides `Launcher3`/`Launcher3QuickStep`), and `/system_ext/etc/{permissions,default-permissions}/*`. |
| `AndroidManifest.xml`, `etc/privapp-permissions-org.vibeos.launcher.xml` | Declares `.MainActivity` (`CATEGORY_HOME`), QuickStep/Recents components, and privileged `BIND_APPWIDGET` + `READ_SEARCH_INDEXABLES` allowlist entries. |
| `src/org/vibeos/launcher/workspace/*` | `WorkspaceSpec.kt` (pure-JVM grid/folder/seeding engine), `WorkspaceDatabase.kt` (SQLite `favorites`), `WorkspaceRepository.kt`, `WorkspaceHomeScreen.kt`, `FolderOverlay.kt`, `HomeOptionsOverlay.kt`. |
| `src/org/vibeos/launcher/notifications/*` | `NotificationDotSpec.kt` (pure-JVM `DotInfo`, filter, folder aggregation), `LauncherNotificationListener.kt` (`NotificationListenerService`, `NotificationDotRepository`, `NotificationDotController`), `NotificationDotUi.kt` (v5 orange `AccentDot` overlay). |
| `src/org/vibeos/launcher/widgets/*` | `LauncherWidgetHost.kt` (`AppWidgetHost` + bind/configure facade), `WidgetPickerScreen.kt`, `AppWidgetResizeOverlay.kt`. |
| `src/org/vibeos/launcher/search/*` | `HomeSearchSpec.kt` (pure-JVM filter & VibeOS Settings routes), `HomeSearchProviders.kt` (`ContactsContract` + `SearchIndexablesContract`), `HomeSearchScreen.kt`. |
| `src/org/vibeos/launcher/AllAppsDrawer.kt` | Pinned-search v5 All apps drawer with long-press drag-to-home. |
| `src/org/vibeos/launcher/LauncherRoot.kt`, `MainActivity.kt` | Unified layer coordinator and `ROLE_HOME` Activity. |
| `tests/`, `robotests/` | Pure-JVM host JUnit suite (`./vos test`) and Robolectric Native Graphics (SDK 36) suite (`RamsLauncherRoboTests`). |

## How to Build & Test

```bash
# Build for macan
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsLauncher RamsLauncherRoboTests

# Host unit & policy tests
./vos test

# Robolectric UI, persistence, widget, search & screenshot tests
./vos shell bash vendor/vibeos/apps/Launcher/robotests/run.sh
```

## On-Phone Verification Checks

```bash
# 1. Confirm Launcher3 is absent, ROLE_HOME is org.vibeos.launcher, and privapp permissions granted
adb shell pm list packages | grep -i launcher3
adb shell cmd role get-role-holders android.app.role.HOME
adb shell dumpsys package org.vibeos.launcher | grep -E "BIND_APPWIDGET|READ_SEARCH_INDEXABLES|READ_CONTACTS"
# Expected: Launcher3 absent; ROLE_HOME = org.vibeos.launcher; all three permissions granted=true.

# 2. Interactive checks on OnePlus 15R (macan):
# - First boot seeds 4-slot dock (Phone, Messages, Camera, Settings) and page 0 apps (no Communication screen).
# - Long-press any icon: haptic fires, top floating "Remove" and "App info" pills appear above row 0;
#   drag to reorder (other icons push aside), drag to right edge to create/flip to page 2, drop on "App info"
#   to open system App info, drop on "Remove" to delete from Home; reboot and verify layout persists.
# - Drop one app onto the center of another app to create a Folder; open folder, tap rename, edit name,
#   launch an app, remove/drag out until 1 app remains and confirm folder dissolves cleanly.
# - Long-press empty space on Home: "Home options" opens with "Widgets" and "Wallpaper";
#   verify "Wallpaper" launches chooser and "Widgets" lists real installed widgets.
# - Add a widget (including one with a configuration activity if installed), verify live RemoteViews render,
#   long-press -> drop on "Resize" to show orange resize frame and drag edge handles, then tap "Done".
# - Swipe up to open All apps, long-press any non-private app, drag it onto Home (drawer closes cleanly).
# - Uninstall a third-party app placed on Home (or in a folder) and confirm it disappears automatically.
# - Tap the bottom floating "Search" bar: type queries matching installed apps, real contacts (verify Call,
#   Message, and open contact), and Settings pages (verify VibeOS and AOSP Settings deep links open cleanly),
#   and confirm zero network traffic / web results.
# - Pinned search bars (AllAppsDrawer, HomeSearchScreen, WidgetPickerScreen, owner 2026-12-19):
#   removed per-screen +8 dp pinnedTop overrides so all three inherit PinnedHeaderScaffold's headerHeight
#   default (16 dp below the title row, single opaque block with one halo below). Verify on All apps,
#   Home search, and Widgets that the search bar sits right under the title at full brightness, stays put
#   while the list scrolls, and rows fade cleanly under the block.
# - Notification dots:
#   - Post a notification (e.g. SMS / Mail / 3rd-party app): verify an orange (#F26B1F) dot appears at the
#     top-right of the icon circle on Home, in the dock, on any folder containing the app, inside the open
#     folder, in All apps, and in Home search results.
#   - Dismiss the notification from the Notifications shade: verify the orange dot disappears immediately.
#   - Toggle Settings -> Notifications -> Notification dot on app icon off (`settings put secure notification_badging 0`):
#     verify all dots hide immediately; toggle back on (`1`) and verify dots reappear.
#   - Verify ongoing notifications on channels with showBadge=false (e.g. foreground services) and DND with
#     badge suppression do not show dots, and Work-profile notifications only badge the Work-profile icon.
```

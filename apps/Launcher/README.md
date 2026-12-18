# RamsLauncher (`vendor/vibeos/apps/Launcher/`)

Privileged system unified **Home + QuickStep + Recents** app for **VibeOS v5** (`org.vibeos.launcher`, installed to `/system_ext/priv-app/RamsLauncher`, overriding `Launcher3QuickStep` and `Launcher3`).

## What Changed in VibeOS v5

Replaced the entire RamsOS UI layer (Paper/Ink/Braun Four Places tiles, legacy Five-Tools Index, RamsKeyboard tray, Paper Recents, and light-theme window parent) with the **VibeOS v5** design system (`com.vibeos.ui.*` in `RamsDesignSystem` — pure `#000000` black, `#F4ECDB` cream ink/outlines, `#F26B1F` orange accent, Inter 4.1 ExtraLight/Light), while preserving all real system behaviour (default `ROLE_HOME`, QuickStep/Recents provider, gesture navigation, 3-button nav bar, Private Space fail-closed handling, and Ledger notification listener/provider).

### Surfaces
- **Home (`HomeScreen.kt`, mockup `Home.dc.html` — 99.58% pixel match):**
  - Top grabber (`"Open notifications and quick settings"`) invokes `StatusBarManager.expandNotificationsPanel()` (matching `PanelShade`).
  - Live 12-hour clock (`VibeTheme.type.displayClock`) at `top = 72 dp`, optional weather glance slot (`top = 132 dp`, omitted in production until a real weather provider exists), and real next calendar event glance (`top = 164 dp`, queried from `CalendarContract.Instances` via `READ_CALENDAR`).
  - Four categorised groups (`Communication` at `244 dp`, `Entertainment` at `372 dp`, `Tools` at `500 dp`, `Machine` at `771 dp`) with `64 dp` outlined `CircleIconButton`s (`26 dp` icons) wired to real apps/intents (v5.1 adds `Camera` to `Entertainment`):
    - **Communication:** Phone (`org.vibeos.phone`), Messages (`org.vibeos.messages`), Mail (`org.vibeos.mail`), Contacts (`org.vibeos.people`). Tapping the `"Communication"` heading opens the v5 `Communication` category screen.
    - **Entertainment (v5.1):** Camera (`com.oplus.camera` / `VibeOSCamera`, fallback `MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA`), Photos (`org.vibeos.photos`), Videos (`org.vibeos.photos`), Music (`org.vibeos.listen`), Podcasts (`org.vibeos.listen`).
    - **Tools:** Calendar (`org.vibeos.calendar`), Calculator (`org.vibeos.calculator`), Notes (`org.vibeos.notes`), Clock (`org.vibeos.clock`).
    - **Machine:** Settings (`org.vibeos.settings`), Files (`org.vibeos.files`), Battery (`org.vibeos.settings.ACTION_BATTERY` with `ACTION_POWER_USAGE_SUMMARY` / `ACTION_SETTINGS` fallback), Network (`org.vibeos.settings.ACTION_INTERNET` with `ACTION_WIRELESS_SETTINGS` fallback).
  - Renders transparently (`Theme.RamsLauncher.Home`, `windowShowWallpaper = true`, dark parent `android:Theme.DeviceDefault.NoActionBar`) over the pure `#000000` default system wallpaper.
- **Communication (`CommunicationScreen.kt` + `CommunicationContactsProvider.kt`, mockup `Communication.dc.html` — 99.15% pixel match):**
  - Three floating pill tabs (`Recent`, `Favorites`, `Everyone`) using real `ContactsContract` data (`STARRED = 1` for `Favorites`, all contacts alphabetically for `Everyone`, and unread Phone/Messages `LedgerRepository` notices merged with `LAST_TIME_CONTACTED` for `Recent`).
  - Every person row provides direct `Call` (`ACTION_DIAL`) and `Message` (`ACTION_SENDTO`) buttons, and tapping a contact row opens it in Contacts (`ACTION_VIEW`).
  - Shows honest empty states when a tab has no real contacts or permission is revoked.
- **App Drawer / All Apps (`AllAppsDrawer.kt`, no mockup — built in v5):**
  - Opened via upward vertical swipe anywhere on Home (1:1 finger tracking via `DrawerState`) or `Intent.ACTION_ALL_APPS`; closed via pull-down at the top of the list, dragging the header, Close button, or predictive back.
  - Built from v5 `ScreenHeader`, opaque haloed floating search pill (`AllAppsSearchPill` using shared `FloatingSearchPill`, `20 dp / 14 dp` black halo with a top backdrop bridging the 8 dp header gap so scrolled rows fade cleanly beneath it and never show through), alphabetical `SectionLabel`s, `ListRow`s with `IconBadge` (for known VibeOS/AOSP tools) and `InitialBadge` (for third-party apps such as F-Droid and Fennec), Work profile subtitles, Private Space lock/unlock controls, hardware keyboard support, and embedded `VibeKeyboard`.
- **Recents (`recents/RecentsOverlay.kt` + `recents/RecentsActivity.kt`, no mockup — restyled in v5):**
  - v5 `ScreenHeader("Recent", HeaderNav.close(...))`, horizontal snap-scrolling task cards wearing `18 dp` rounded `vibeOutline` cream frames and `IconBadge`/`InitialBadge` headers, swipe-up-to-dismiss, tap-to-open, and floating v5 `PillButton("Clear all")`.
- **Gesture Navigation Bar & 3-Button Nav Bar (`navbar/*`, `res/values/colors.xml`):**
  - Gesture handle uses v5 cream (`#99F4ECDB`, matching `HomeBar`) on dark backgrounds and defaults to dark-region assumption on first boot; switches dynamically to `#80000000` over bright third-party apps via `RegionSamplingHelper`.
  - 3-button nav icons use v5 cream (`#FFF4ECDB`) on dark surfaces and `#99000000` on light surfaces.

## Deviations from the Mockups (with Reasons)

1. **Home weather glance line (`54° Partly cloudy`):** The UI slot is built and pixel-verified at `99.58%` against `Home.dc.html`, but `weather` is `null` in production (`MainActivity`) because VibeOS ships no weather provider and Owner rules forbid fake data or unsolicited network access (`DECISION`).
2. **Home calendar glance line (`Design review 3:30 PM`):** Wired to real `CalendarContract.Instances`; omitted honestly when no upcoming event exists or `READ_CALENDAR` is revoked.
3. **Home `Videos` and `Podcasts` targets:** VibeOS currently ships unified `Photos` (images + video) and `Listen` (music + podcasts); `Videos` launches `org.vibeos.photos` and `Podcasts` launches `org.vibeos.listen` until dedicated apps exist (`DECISION`).
4. **Home `Battery` and `Network` targets:** `Network` opens `org.vibeos.settings.ACTION_INTERNET` (`RamsSettings` Network page, with `ACTION_WIRELESS_SETTINGS` fallback); `Battery` opens `Intent.ACTION_POWER_USAGE_SUMMARY` (with `ACTION_SETTINGS` fallback).
5. **Communication screen entry & real data:** Opened by tapping the `"Communication"` group heading on Home (preserving `Home.dc.html` pixel fidelity). Production starts scrolled to top (`0 dp`) with real contacts/starred favorites/Ledger notices rather than sample `"Mom"`/`"Maya"` rows.
6. **App Drawer (`All apps`):** No mockup exists; built from v5 list/header/search/keyboard components and opened by swiping up on Home (`DECISION`).
7. **Outlined circular buttons (`OutlinedCircleIconButton`):** App-local wrapper omitting the redundant `.clip(CircleShape)` before `.vibeOutline(CircleShape)` in shared `CircleButton` (which caused Skia double-antialiasing on outer circle edges, `168` vs Blink `203`). Reported for `v5-design` upstream follow-up.

## Structure

| File | Role |
| --- | --- |
| `Android.bp` | Builds `RamsLauncherLib` (`RamsDesignSystem`, `RamsLauncherRes`, `RamsLedgerLib`, `SystemUISharedLib`), `RamsLauncher` (`/system_ext/priv-app`, `overrides: ["Launcher3QuickStep", "Launcher3"]`), and `/system_ext/etc/{permissions,default-permissions}/*`. |
| `AndroidManifest.xml` | Declares `.MainActivity` (`CATEGORY_HOME` `priority="10"`, `directBootAware="true"`, no `CATEGORY_LAUNCHER`), `.quickstep.RamsTouchInteractionService`, `.recents.RecentsActivity`, Ledger service/provider, and QuickStep/Recents permissions. |
| `res/values/styles.xml`, `res/values/colors.xml` | Dark `Theme.RamsLauncher.Home` (transparent over `#000000` default wallpaper) and v5 cream navbar handle/icon colors (`#99F4ECDB` / `#FFF4ECDB`). |
| `src/org/vibeos/launcher/VibeLauncherIcons.kt` | Maps `KnownTool` -> `VibeIcons.*` and resolves the 17 `HomeAppTarget`s to canonical apps or Settings/Camera intents. |
| `src/org/vibeos/launcher/HomeScreen.kt` | VibeOS v5 Home screen (`Home.dc.html`), live clock, and `CalendarContract.Instances` next-event query. |
| `src/org/vibeos/launcher/CommunicationScreen.kt`, `CommunicationContactsProvider.kt` | VibeOS v5 Communication screen (`Communication.dc.html`) and real `ContactsContract` + `LedgerRepository` provider. |
| `src/org/vibeos/launcher/AllAppsDrawer.kt` | VibeOS v5 searchable alphabetical All apps drawer with `IconBadge`/`InitialBadge`, Work/Private Space support, and embedded `VibeKeyboard`. |
| `src/org/vibeos/launcher/LauncherRoot.kt`, `MainActivity.kt` | Unified Home + Communication + All apps + Recents coordinator and `ROLE_HOME` Activity. |
| `src/org/vibeos/launcher/recents/*` | VibeOS v5 `RecentsOverlay`, fallback `RecentsActivity`, `RecentsModel`, and `RecentsRepository`. |
| `src/org/vibeos/launcher/quickstep/*`, `navbar/*` | QuickStep gesture state machine, `RamsTouchInteractionService`, `QuickStepController`, `PhoneNavBarController`, `GestureHandleView`, and `ThreeButtonNavView`. |
| `tests/`, `robotests/` | Pure-JVM host JUnit suite (`./vos test`) and Robolectric Native Graphics (SDK 36) UI + v5 pixelmatch screenshot tests (`RamsLauncherRoboTests`). |

## How to Build & Test

```bash
# Build for macan
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsLauncher RamsLauncherRoboTests

# Host unit & policy tests
./vos test

# Robolectric UI & screenshot tests
./vos shell bash vendor/vibeos/apps/Launcher/robotests/run.sh

# Offline v5 pixelmatch scoring (Home & Communication)
vendor/vibeos/tools/pixelmatch/score.sh \
  --robo vendor/vibeos/apps/Launcher/robotests/run.sh \
  --test org.vibeos.launcher.LauncherV5ScreenshotTest \
  --out out/host/linux-x86/v5-scores/Launcher \
  Home Communication
```

## On-Phone Verification Checks

```bash
# 1. Confirm Launcher3 is absent and ROLE_HOME is org.vibeos.launcher
adb shell pm list packages | grep -i launcher3
adb shell cmd role get-role-holders android.app.role.HOME
# Expected: Launcher3 absent; ROLE_HOME = org.vibeos.launcher.

# 2. Confirm QuickStep service binding and TYPE_NAVIGATION_BAR window
adb shell dumpsys activity service org.vibeos.launcher/.quickstep.RamsTouchInteractionService
adb shell dumpsys window windows | grep -E "Taskbar|org\.vibeos\.launcher"
# Expected: boundToSystemUi=true, inputMonitor=true (gesture mode), SHOW_WALLPAPER on MainActivity.

# 3. Interactive VibeOS v5 checks on OnePlus 15R (macan):
# - Home screen: pure #000000 backdrop with cream Inter clock, next real calendar event (when present),
#   and the 4 categorised groups (Communication, Entertainment, Tools, Machine).
# - Tap top grabber (or swipe down on Home): opens SystemUI notifications & quick settings panel.
# - Tap each of the 17 Home buttons (including Entertainment -> Camera): launches the real target app or Battery/Network Settings screen.
# - Tap "Communication" group heading: opens v5 Communication screen with real starred Favorites,
#   Recent activity, and Everyone tabs; verify Call (ACTION_DIAL), Message (ACTION_SENDTO), and row open.
# - Swipe up anywhere on Home: drags v5 All apps drawer open 1:1 (hosted on shared `PinnedHeaderScaffold`);
#   verify every installed app (including F-Droid, Fennec, Work profile, and Private Space lock/unlock)
#   is reachable and searchable with the embedded v5 keyboard; scroll the app list and verify items fade
#   cleanly under the opaque "Search apps" pill and header without showing through; pull down at top or
#   swipe Back to close.
# - Swipe up & hold from bottom bar (or tap 3-button Overview): opens v5 Recents with cream-outlined
#   cards, swipe-up-to-dismiss, tap-to-resume, and "Clear all".
# - Verify bottom gesture handle renders in v5 cream (#99F4ECDB) over dark apps and flips to dark
#   (#80000000) over bright third-party apps; verify 3-button nav icons render in v5 cream (#FFF4ECDB).
```

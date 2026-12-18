# RamsLedgerLib (`vendor/vibeos/ui/ledger/`)

`RamsLedgerLib` (package `org.vibeos.rams.ledger`) implements the VibeOS **Ledger** notification collector, People/Machines classifier, Direct-Boot-safe SQLite store, SystemUI count-only bridge, and VibeOS v5 Compose UI (`LedgerSheet.kt`, `LedgerEntryScreen.kt`).

## What Changed (v5 Migration)

All RamsOS paper-white (`#F2F2F0`) Ledger UI has been replaced with the VibeOS v5 design (`com.vibeos.ui.*`: `#000000` black canvas, `#F4ECDB` cream ink/outlines, `#F26B1F` orange `AccentDot` for unread entries, Inter 4.1 ExtraLight/Light, zero Material dependencies), following the `PanelShade` notification-card pattern while keeping all real data/system behavior intact:

- **Ledger List (`LedgerSheet.kt`):**
  - Full-bleed `#000000` `VibeScreen` with `ScreenHeader("Ledger", nav = HeaderNav.close(onClose))` and bottom `ActionRow` (`All done` filled cream `PillButton` when non-empty).
  - `SectionLabel("From people")` and `SectionLabel("From machines")` grouping `24 dp` rounded `vibeOutline` notification cards (`40 dp` `IconBadge`, source/app + time + `6 dp` orange `AccentDot` when unread, `17 sp` title, `15 sp` body preview).
  - Preserves the non-consuming `pointerInput(Unit) {}` touch-isolation modifier before `graphicsLayer` + header upward-drag dismiss so `RamsLauncher` Home underneath never intercepts taps and vertical list scrolling never stalls.
- **Ledger Entry Detail (`LedgerEntryScreen.kt`):**
  - Full-bleed `#000000` `VibeScreen` with `ScreenHeader(title, nav = HeaderNav.back(onBack))`, source/time + body card, `ListRow("In <App>")` deep-link action, machine-only `SwitchRow("Ledger entries")` wired to `LedgerMachinePolicy` (OS package notification toggle or CE per-sender mute), and bottom filled cream `Done` `PillButton`.
- **Unchanged Backend & Security Guarantees:**
  - `LedgerClassifier.kt`, `LedgerStateEngine.kt`, `LedgerStore.kt`, `LedgerRepository.kt`, `LedgerNotificationService.kt`, `LedgerCountProvider.kt`, `LedgerMachinePolicy.kt`, and `LedgerContract.kt` remain intact (Direct-Boot RAM-only counts before FBE unlock, CE SQLite after unlock, zero PII across `LedgerCountProvider`, private-profile isolation).

## Deviations from Mockups

- Ledger has no standalone v5 HTML mockup; its v5 list cards follow `PanelShade.dc.html` (`24 dp` rounded `1.5 dp` outlined cards, `40 dp` `IconBadge`, `6 dp` orange `AccentDot`, `17 sp` title, `15 sp` body at `0.85f` alpha) and its detail screen follows v5 `ScreenHeader` / `ListRow` / `SwitchRow` / `PillButton` patterns.

## Building & Testing

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsLedgerLib RamsLauncher RamsLedgerRoboTests

# Pure-JVM + integration host tests:
./vos test

# Robolectric Native Graphics (SDK 36) UI + SQLite/Provider/Policy tests:
vendor/vibeos/ui/ledger/robotests/run.sh
```

## On-Phone Verification Checks (OnePlus 15R / `macan`)

- Pull down from Home (or tap `Ledger`) and verify pure `#000000` canvas, `#F4ECDB` outlined cards, and orange `#F26B1F` unread dots grouped into `From people` and `From machines`.
- Scroll a full Ledger list up and down: verify smooth finger tracking and header upward-drag dismissal back to Home.
- Tap empty `#000000` areas on the open Ledger sheet: Home underneath must never react.
- Open a machine entry and toggle `"Ledger entries"`: verify OS notification state or per-sender mute updates cleanly, `"In <App>"` opens the source app, and `Done` / `All done` clears entries and cancels active system notifications.
- Verify Direct Boot lock-screen counts before FBE unlock expose only aggregate counts with zero sender/message text.

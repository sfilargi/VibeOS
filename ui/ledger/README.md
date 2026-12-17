# RamsLedgerLib (`vendor/vibeos/ui/ledger/`)

`RamsLedgerLib` (package `org.vibeos.rams.ledger`) implements the RamsOS **Ledger** notification collector, People/Machines classifier, Direct-Boot-safe SQLite store, SystemUI count-only bridge, and all five Compose UI screens from `mockup/apps/Ledger.kt` (Task P3.1).

## What It Is

- **Strict People / Machines Classifier (`LedgerClassifier.kt`):**
  - Routes missed/non-ongoing calls, active `ROLE_DIALER` / `ROLE_SMS` holders (resolved dynamically via `RoleManager` / `TelecomManager` / `Telephony.Sms` instead of hardcoded package lists), human messages (`CATEGORY_MESSAGE` / `MessagingStyle` without automated/bot flags), and human mail (`CATEGORY_EMAIL` without automated flag) into **From people**.
  - Routes calendar reminders, system notices, automated SMS/Mail (`LedgerContract.EXTRA_AUTOMATED`, bot `Person`, 4–6 digit shortcodes), and all other apps into **From machines**.
  - Suppresses group summaries and ongoing foreground surfaces (`MediaStyle`, active `CallStyle`, ongoing foreground services, ringing alarm full-screen alerts) that already have dedicated surfaces (`StatusLine` `"On a call"`, `Listen`, `Clock`).
- **Retention & Direct Boot Safety (`LedgerStateEngine.kt`, `LedgerStore.kt`):**
  - Before FBE unlock (Direct Boot / BFU), computes `(peopleCount, machineCount)` strictly in RAM without opening CE SQLite or exposing sender/body text; `isContextUserUnlocked` fails closed (`false`) if `UserManager` is unavailable or throws.
  - Once unlocked, persists entries in CE SQLite (`rams_ledger.db`) newest-first. System notification dismissal never removes a Ledger row; opening an entry or tapping `"In <App>"` extinguishes the orange `new` lamp without removing it. Only tapping `Done` or `All done` removes rows and cancels active system notifications.
- **Machine `"Ledger entries"` Control (`LedgerMachinePolicy.kt`):**
  - People entries never display a mute switch.
  - Standalone machine apps wire `"Ledger entries"` to `INotificationManager.setNotificationsEnabledForPackage(pkg, uid, enabled)` via `RamsLauncher`'s platform-signed `STATUS_BAR_SERVICE` permission, reading back the confirmed OS state and logging all UID/binder failures rather than flipping the switch on failure.
  - Automated SMS/Mail senders (`MachineControlScope.PER_SENDER`) wire `"Ledger entries"` to a CE per-sender mute table so muting `"Parcel service"` inside Messages never blocks human messages from Messages.
- **System Integration & OTA Upgrade:**
  - `LedgerNotificationService` (`directBootAware="true"`) and count-only `LedgerCountProvider` (`content://org.vibeos.launcher.ledger.counts`, `readPermission="android.permission.STATUS_BAR_SERVICE"`) are hosted in `RamsLauncher` (`org.vibeos.launcher`).
  - `VibeOSRamsFrameworkRes` sets `config_defaultListenerAccessPackages = org.vibeos.launcher`.
  - `VibeOSRamsSettingsProviderRes` sets `def_heads_up_enabled = 0` so SystemUI `PeekDisabledSuppressor` silences heads-up pop-ups while preserving `fullScreenIntent` for calls and alarms.
  - Framework patch `0050-NotificationManager-SettingsProvider-optional-one-ti.patch` adds gated one-time OTA upgrades (`ro.vibeos.ui.rams=true`) for devices upgrading from Release 18 (`vibeos_rams_heads_up_upgrade_v1` and per-user `vibeos_rams_ledger_listener_upgrade_v1`), never overriding a user's later choice.
- **Compose UI (`LedgerSheet.kt`, `LedgerEntryScreen.kt`):**
  - Implements all 5 storybook screens (`ledger-main`, `ledger-machines-only`, `ledger-empty`, `ledger-entry`, `ledger-entry-machine`) using `RamsDesignSystem` (zero Material dependencies) and plugs into `RamsLauncher`'s `LauncherRoot`.

## How to Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsLedgerLib RamsLauncher RamsLedgerRoboTests \
  VibeOSRamsFrameworkRes VibeOSRamsSettingsProviderRes services SettingsProvider selinux_policy
```

## How to Test

- **Pure-JVM host tests (classifier, retention, Direct Boot, OTA upgrade logic) + Python checks:**
  ```bash
  ./vos test
  ```
- **Robolectric Native Graphics (SDK 36) screenshot tests (all 5 `ledger-*` screens) + Android SQLite/Provider/Policy tests:**
  ```bash
  ./vos shell bash vendor/vibeos/ui/ledger/robotests/run.sh
  ```
- **SELinux policy check:**
  ```bash
  ./vos blobs policy-check macan
  ```

## On-Phone Verification Checks

- Pull down from Home (or tap `Ledger`) to open the notification sheet with enough entries to overflow the screen.
- Drag slowly up and down on the Ledger list: the list follows the finger reliably from the first pixels past touch slop without stalling.
- Drag upward on the `Ledger` header to dismiss the sheet back to Home.
- Tap and long-press empty Paper areas on the open Ledger sheet: Home underneath never opens or reacts.

## How to Use (Downstream Tasks)

- **SystemUI `RamsLockscreen` (P3.4):** Query `LedgerCountsClient.queryCounts(context)` and observe changes via `LedgerCountsClient.registerObserver(context) { counts -> ... }`, rendering `counts.toLockSentence()`.
- **`RamsMessages` (P4.8) & `RamsMail` (P6.3):** Attach `LedgerContract.EXTRA_AUTOMATED = true` and `LedgerContract.EXTRA_SENDER_KEY` on automated sender/header notifications so they classify deterministically into `From machines` with per-sender `"Ledger entries"` control.

## What Is Not Done Yet

- On-device verification on OnePlus 15R (`macan`) after OTA from Release 18 -> Release 19 (`settings get global heads_up_notifications_enabled == 0`, `cmd notification allow_listener` status, Direct Boot lock-screen counts before unlock, and posting live test notifications).
- SystemUI shade suppression and `RamsLockscreen` live count display (owned by P3.4 and P3.7).

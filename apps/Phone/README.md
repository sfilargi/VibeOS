# RamsPhone (`org.vibeos.phone`)

Privileged RamsOS phone, call-log, and dialer application for VibeOS, built strictly on `RamsDesignSystem` (zero Material dependencies, zero network access, keeping AOSP `TeleService` and `Telecom` untouched).

## Scope (Phase 4, Task P4.6 — Part 1 of 2)

This task implements the 5 browse, caller, and dial screens of `mockup/apps/Phone.kt` plus unified reversible `Delete calls` → `Deleted` (`Put back`) and 2-step `Erase`:

- **Recent calls (`phone-recent`, `phone-empty`):** Queries `CallLog.Calls` grouped by day (`Today`, `Yesterday`, `This week`, `Earlier`) in `TimeRow`s. Tapping a row opens the caller's page and **never dials on single touch**. Unseen missed calls (`CallLog.Calls.IS_READ == 0`) show an orange `Light(true)` at the right of the name line and `"N new"` at footer left, clearing when the caller's page is opened.
- **Caller page (`phone-caller`):** Untitled header (`Back to Phone`, `CloseKey`), `Name` (contact name or tabular number for unknown callers), `"In People"` `PageRow` opening the person in `RamsPeople` (`ACTION_VIEW`) or `"Not in People"` + `"Add to People"` (`ACTION_INSERT` prefilled), per-caller call history, soft `Delete calls` at footer left, and filled green `Call` (`TelecomManager.placeCall`) at footer right.
- **Dial pad (`phone-dial-empty`, `phone-dial`):** `Header("Dial", back = "Phone")`, centred `40sp` Light tabular display, live `ContactsContract.PhoneLookup` match (`"<Name>  ·  <Kind>"` or `"Not in People"` when unmatched), `RamsDesignSystem`'s unified 5-row round-ended `Keypad(starHash = true, erase = true)`, and `Call` at footer right (`QuietInk` outline when empty, filled green `main = true` once digits are entered).
- **Unified Delete & Erase (`Deleted`, `DeletedBatch`, `Erase`):** `Delete calls` removes the caller's rows from `CallLog.Calls` and preserves them in local SQLite (`rams_phone_deleted.db`, never auto-emptied) until `Put back` re-inserts them or 2-step `Erase` wipes them permanently.
- **Intents & Emergency Calling:**
  - `PhoneActivity` handles `MAIN` (`LAUNCHER`, `APP_PHONE`), `ACTION_DIAL` (empty, `tel:`, and contact URIs), `ACTION_VIEW` (`tel:` and `vnd.android.cursor.dir/calls`), `ACTION_CALL_BUTTON`, and explicit `ACTION_CALL` (`tel:`).
  - Matching AOSP `Dialer`, implicit `android.intent.action.CALL` stays owned by `Telecom`'s `UserCallActivity` so outgoing call intents from `RamsPeople` and other apps never trigger a chooser dialog.
  - Emergency numbers are always routed to `TelecomManager.createLaunchEmergencyDialerIntent` / `com.android.phone.EmergencyDialer.DIAL` (`TeleService`).

## How to Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsPhone RamsPhoneRoboTests
```

Installed output: `/product/priv-app/RamsPhone/RamsPhone.apk` (`overrides: ["Dialer"]`), plus `/product/etc/permissions/privapp-permissions-org.vibeos.phone.xml` and `/product/etc/default-permissions/default-permissions-org.vibeos.phone.xml`.

## How to Test

- **Pure-JVM unit tests (and `./vos test`):**
  ```bash
  bash vendor/vibeos/apps/Phone/tests/run.sh
  ./vos test
  ```
- **Robolectric Native Graphics (`1272 × 2800 px @ 480 dpi`) golden screenshot & UI flow tests:**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Phone/robotests/run.sh
  ```

## Not Done Yet (Deferred to P4.7)

- `RamsInCallService` (`android.telecom.InCallService`, `BIND_INCALL_SERVICE`, `IN_CALL_SERVICE_UI=true`), `InCallActivity` (`showWhenLocked`, `turnScreenOn`, `fullScreenIntent` incoming call presentation, proximity wake lock), incoming/active/DTMF call screens (`phone-incoming`, `phone-incoming-unknown`, `phone-call`, `phone-call-keypad`, `phone-call-elsewhere`), and live `"On a call MM:SS"` `StatusLine` bridge.
- Wiring `RamsPhone` into `vendor/vibeos/ui/rams.mk`, adding `config_defaultDialer = "org.vibeos.phone"` in `VibeOSRamsFrameworkRes`, adding `org.vibeos.phone` (`stopped="false"`) to `sysconfig-vibeos-rams.xml`, and Release 18 → Release 19 `ROLE_DIALER` OTA verification (deferred to P4.7 so `Dialer` is not overridden until `RamsInCallService` is present).

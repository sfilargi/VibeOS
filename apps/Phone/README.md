# RamsPhone (`org.vibeos.phone`)

Privileged RamsOS phone, call-log, dialer, and `InCallService` application (`ROLE_DIALER`) for VibeOS, built strictly on `RamsDesignSystem` (zero Material dependencies, zero network access, keeping AOSP `TeleService` and `Telecom` untouched).

## Scope (Phase 4, Tasks P4.6 + P4.7 — Complete 10-Screen App)

Implements all 10 screens of `mockup/apps/Phone.kt` plus unified reversible `Delete calls` → `Deleted` (`Put back`) and 2-step `Erase`:

- **Recent calls (`phone-recent`, `phone-empty`):** Queries `CallLog.Calls` grouped by day (`Today`, `Yesterday`, `This week`, `Earlier`) in `TimeRow`s. Tapping a row opens the caller's page and **never dials on single touch**. Unseen missed calls (`CallLog.Calls.IS_READ == 0`) show an orange `Light(true)` at the right of the name line and `"N new"` at footer left, clearing when the caller's page is opened.
- **Caller page (`phone-caller`):** Untitled header (`Back to Phone`, `CloseKey`), `Name` (contact name or tabular number for unknown callers), `"In People"` `PageRow` opening the person in `RamsPeople` (`ACTION_VIEW`) or `"Not in People"` + `"Add to People"` (`ACTION_INSERT` prefilled), per-caller call history, soft `Delete calls` at footer left, and filled green `Call` (`TelecomManager.placeCall`) at footer right.
- **Dial pad (`phone-dial-empty`, `phone-dial`):** `Header("Dial", back = "Phone")`, centred `40sp` Light tabular display, live `ContactsContract.PhoneLookup` match (`"<Name>  ·  <Kind>"` or `"Not in People"` when unmatched), `RamsDesignSystem`'s unified 5-row round-ended `Keypad(starHash = true, erase = true)`, and `Call` at footer right (`QuietInk` outline when empty, filled green `main = true` once digits are entered).
- **Incoming call (`phone-incoming`, `phone-incoming-unknown`):** Full-screen `InCallActivity` (`showWhenLocked`, `turnScreenOn`, `directBootAware`) launched via `RamsInCallService` and `Notification.CallStyle.forIncomingCall` `fullScreenIntent` (presenting over Lockscreen and other apps even when `def_heads_up_enabled = 0`). No Back or Close; `Silence` (`TelecomManager.silenceRinger()`) in `PairRow` left; filled red `Decline` (`Call.reject`) at footer left and filled green `Answer` (`Call.answer`) at footer right (never swapping positions).
- **Active call & DTMF keypad (`phone-call`, `phone-call-keypad`, `phone-call-elsewhere`):** `Header(null, close = true)`, caller `Name` and subtitle locked to the exact same vertical position as the incoming screen, `88sp` Light tabular elapsed timer (`-4dp` optical offset), `Mute` `SwitchRow` (`InCallService.setMuted`), `Speaker` `SwitchRow` (`InCallService.requestCallEndpointChange` over `CallEndpoint` preferring Bluetooth → headset → earpiece when turning Speaker off), `Keypad` `PageRow` opening the DTMF `Keypad(starHash = true, erase = false)` (`Call.playDtmfTone` / `stopDtmfTone` paired via `DtmfToneScheduler`), inline Call Waiting (`Decline` / `Answer` + distinct `CallStyle` incoming notification ID `4702`), held-call `Swap` / `End held` and single-held-call `Resume`, and filled red `End call` (`Call.disconnect`) at footer left.
  - **Call continues elsewhere:** Pressing `CloseKey` finishes `InCallActivity` without ending the call; `RamsInCallService`'s foreground `Notification.CallStyle.forOngoingCall` (`FOREGROUND_SERVICE_TYPE_PHONE_CALL`, `setWhen(connectTimeMillis)`) feeds SystemUI's `OngoingCallInteractor` so `RamsStatusLine` renders green `"On a call  MM:SS"` on every screen (while `LedgerClassifier` suppresses `CallStyle` notifications from Ledger), and touching it calls `TelecomManager.showInCallScreen(false)` → `RamsInCallService.onBringToForeground` to reopen `InCallActivity`.
  - **Proximity sensor:** Follows stock AOSP Dialer (`ProximitySensor`): holds `PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK` whenever a dialing, active, or held call is routed to the earpiece (even when `InCallActivity` is closed or stopped), releasing with `RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY` on Speaker/Bluetooth/headset, incoming ringing, or disconnect.
- **Unified Delete & Erase (`Deleted`, `DeletedBatch`, `Erase`):** `Delete calls` checks `WRITE_CALL_LOG` first, chunks `CallLog.Calls` updates/deletes in batches of 500, and preserves soft-deleted rows in local SQLite (`rams_phone_deleted.db`, never auto-emptied) until `Put back` successfully re-inserts all rows or 2-step `Erase` wipes them permanently.
- **`ROLE_DIALER`, Telecom RRO, Direct Boot & OTA:**
  - `config_defaultDialer = "org.vibeos.phone"` in `VibeOSRamsFrameworkRes`, `incall_default_class = "org.vibeos.phone.incall.RamsInCallService"` and `dialer_default_class = "org.vibeos.phone.PhoneActivity"` in `VibeOSRamsTelecomRes`, `org.vibeos.phone` (`stopped="false"`) in `sysconfig-vibeos-rams.xml`, and `RamsPhone` + `VibeOSRamsTelecomRes` wired in `vendor/vibeos/ui/rams.mk`.
  - Because `RamsPhone` sets `overrides: ["Dialer"]` and AOSP 17 `android.app.role.DIALER` declares `fallBackToDefaultHolder="true"`, `RoleControllerServiceImpl.onGrantDefaultRoles()` removes absent `com.android.dialer` and automatically grants `ROLE_DIALER` to `org.vibeos.phone` on both clean installs and Release 18 → Release 19/20 OTA upgrades while preserving any user-chosen third-party dialer.
  - Emergency numbers are always routed to `TelecomManager.createLaunchEmergencyDialerIntent` / `com.android.phone.EmergencyDialer.DIAL` (`TeleService`). Implicit `ACTION_CALL` stays owned by `Telecom`'s `UserCallActivity` so calling intents from `RamsPeople` and other apps never trigger a chooser dialog.

## How to Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsPhone RamsPhoneRoboTests VibeOSRamsTelecomRes VibeOSRamsFrameworkRes sysconfig-vibeos-rams.xml
```

Installed outputs:
- `/product/priv-app/RamsPhone/RamsPhone.apk` (`overrides: ["Dialer"]`)
- `/product/overlay/VibeOSRamsTelecomRes.apk`
- `/product/etc/permissions/privapp-permissions-org.vibeos.phone.xml`
- `/product/etc/default-permissions/default-permissions-org.vibeos.phone.xml`

## How to Test

- **Pure-JVM unit tests (and `./vos test`):**
  ```bash
  bash vendor/vibeos/apps/Phone/tests/run.sh
  ./vos test
  ```
- **Robolectric Native Graphics (`1272 × 2800 px @ 480 dpi`) 10-screen golden screenshot & UI/InCall flow tests:**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Phone/robotests/run.sh
  ```

## Not Done Yet (Hardware Verification)

- On-device verification on OnePlus 15R (`macan`) after OTA to Release 20:
  - `adb shell cmd role get-role-holders android.app.role.DIALER` → `org.vibeos.phone` (and third-party dialer preservation).
  - `adb shell cmd overlay list com.android.server.telecom.resources` → `[x] org.vibeos.overlay.rams.telecomres` enabled; `adb shell dumpsys telecom | grep -i -E 'SystemDialer|InCallService'` → `org.vibeos.phone/org.vibeos.phone.incall.RamsInCallService` (`SYSTEM_UI`).
  - Live incoming & outgoing VoLTE calls, Call Waiting (second incoming call while active, Answer/Decline/Swap/End held), mid-call crash recovery (`adb shell am crash org.vibeos.phone` during an active call → Telecom automatically rebinds `RamsInCallService`), ringer silence, mute, speaker/Bluetooth/earpiece `CallEndpoint` switching, rapid DTMF menu tones, proximity screen-off on earpiece (including after `CloseKey` while viewing another app), `CloseKey` → green `"On a call  MM:SS"` tap return, and locked/unlocked emergency dialer + emergency in-call UI.
  - `adb logcat -d -s RamsInCallService RamsPhoneCallLog` during calls and emergency-dialer launches: verify `startForeground(FOREGROUND_SERVICE_TYPE_PHONE_CALL)` succeeds cleanly, mute state follows `onMuteStateChanged`, phone number formatting follows `TelephonyManager` (`networkCountryIso` → `simCountryIso` → locale), and any call/emergency-dialer launch failure is logged and surfaced in the UI.

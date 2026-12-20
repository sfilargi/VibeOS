# RamsPhone (`org.vibeos.phone`)

Privileged VibeOS v5 phone, call-log, contacts, dialer, and `InCallService` application (`ROLE_DIALER`) for OnePlus 15R (`macan`, `1272 x 2800 px @ 480 dpi` = `424 x 933 dp`), built strictly on `RamsDesignSystem` (`VibeTheme` / `com.vibeos.ui.*`, zero Material dependencies, zero network access, keeping AOSP `TeleService` and `Telecom` untouched).

## What Changed (VibeOS v5 Migration)

Replaced the entire RamsOS UI layer with the VibeOS v5 dark palette (`#000000` background, `#F4ECDB` cream ink/outlines, `#F26B1F` orange accent, Inter 4.1 typography) across all 17 Phone mockup screens and 3 native deleted-history screens, while preserving all real Telecom, CallLog, Direct Boot, proximity-wake-lock, CallStyle notification, and reversible soft-delete behavior:

- **Main 4-tab Phone shell (`PhoneFavorites`, `PhoneRecents`, `PhoneContacts`, `PhoneVoicemail`):**
  - `PhoneFavorites`: Live starred contacts from `ContactsContract.Contacts` (`STARRED = 1`) in a 3-column grid with dashed `Add` tile, plus frequent callers derived from call frequency (`Frequents`) with Message (`smsto:`) and Call (`TelecomManager.placeCall`) actions.
  - `PhoneRecents`: Live `CallLog.Calls` with `All` / `Missed` filter pills, day grouping (`Today`, `Yesterday`, weekday, `Earlier`), repeat-call collapsing (`Name (N)`), unread missed call orange `AccentDot` (`IS_READ == 0`), and trailing Call circle. Single-tapping a row opens `PhoneCallDetails` and **never dials on single touch**. When soft-deleted batches exist, a `Deleted calls` section appears at the bottom of the list.
  - `PhoneContacts`: Live contacts from `ContactsContract.Data` sorted and formatted according to persisted `PhoneDisplayOptions`, with `Create new contact` at top and alphabetical `SectionLabel`s.
  - `PhoneVoicemail`: Live visual voicemails queried from `VoicemailContract.Voicemails` (showing an honest empty state when no carrier voicemails exist) with transcript, interactive `PlaybackRuler`, `MediaPlayer` playback, speaker toggle, call back, message, and delete.
- **Dialpad & Search (`PhoneDialpad`, `PhoneSearch`):**
  - `PhoneDialpad`: Responsive centered `304 dp` 3x4 circular keypad, live `ContactsContract.PhoneLookup` match banner or `Create new contact`, double-tap backspace to clear, `TelecomManager.placeCall` with emergency-number routing to `com.android.phone.EmergencyDialer.DIAL`, and visible call-placement errors.
  - `PhoneSearch`: Live search across contacts and numbers with `Call <digits>` once 3+ digits are entered.
- **Details & Contact Editor (`PhoneCallDetails`, `PhoneContactDetails`, `PhoneEditContact`, `PhoneNewContact`):**
  - `PhoneCallDetails`: Marks unseen missed calls read on open, shows full per-caller history, action circles (`Call`, `Message`, `Video`, `Contact`), `Copy number`, `Edit number before call`, `Block or report spam`, and 1-step soft `Delete call history` into `PhoneDeletedStore`.
  - `PhoneContactDetails`: Real `ContactsContract` detail view with `Favorite` (`STARRED`) toggle, `Edit contact`, `Call`/`Text`/`Video`/`Email`, info rows (phones, emails, addresses with `geo:` directions, birthday), `Share contact`, `Add to emergency contacts`, `Call history`, `Block numbers`, and `Delete contact`.
  - `PhoneEditContact` & `PhoneNewContact`: Real 8-field contact editor saving local raw contacts (`ACCOUNT_TYPE = null, ACCOUNT_NAME = null`) via `ContactsContract` (`WRITE_CONTACTS` added to manifest and `default-permissions-org.vibeos.phone.xml`).
- **Call Settings (`PhoneSettings`, `PhoneDisplayOptions`, `PhoneQuickResponses`, `PhoneBlockedNumbers`):**
  - `PhoneSettings`: Routes to `PhoneDisplayOptions`, `PhoneQuickResponses`, `PhoneBlockedNumbers`, and AOSP system activities (`ACTION_SOUND_SETTINGS`, `ACTION_CHANGE_PHONE_ACCOUNTS`, `ACTION_CONFIGURE_VOICEMAIL`, `ACTION_SHOW_CALL_ACCESSIBILITY_SETTINGS`), with honest status notices for unsupported Google/carrier features (`Assisted dialing`, `Caller ID and spam`, `Nearby places`, `Advanced`).
  - `PhoneDisplayOptions`: Persisted `Sort by` and `Name format` (live-applied to `PhoneContacts`) and `Theme` preference in device-protected `SharedPreferences`.
  - `PhoneQuickResponses`: 4 editable quick responses persisted in `SharedPreferences` and wired to incoming-call `Decline with message` (`Call.reject(true, message)`).
  - `PhoneBlockedNumbers`: Backed by Android `BlockedNumberContract` (add/unblock numbers) plus persisted `Unknown` callers toggle.
- **In-Call Experience (`PhoneIncoming`, `PhoneInCall`, `PhoneVideoCall`):**
  - `PhoneIncoming`: Full-screen `InCallActivity` (`showWhenLocked`, `turnScreenOn`, `directBootAware`) with `TwoWaySwipeTrack` (swipe up to answer, down to decline), `Message` quick-reply picker (`Call.reject(true, reply)`), and `Remind me` (silences ringer).
  - `PhoneInCall`: 96 dp initial badge, caller name, live `MM:SS` / `On hold` / `Calling` status, 2x3 circular toggle grid (`Mute`, `Keypad`, `Speaker`, `Add call`, `Hold`, `Video`), inline DTMF keypad (`Call.playDtmfTone` / `stopDtmfTone` via `DtmfToneScheduler`) with `Hide keypad`, Call Waiting (`Answer` / `Decline`) and Held Call (`Swap` / `End held`) controls, and 80 dp orange `End call`. Pressing Back closes `InCallActivity` without ending the call while `RamsInCallService` keeps the `CallStyle` foreground notification and earpiece proximity wake lock active.
  - `PhoneVideoCall`: Full-screen video call surface layout with self-view PiP and floating `Mute`, `Camera off`, `Flip camera`, and orange `End call` controls.
- **Native Screens Without Mockups (VibeOS v5 Styled):**
  - `PhoneDeletedScreen`, `PhoneDeletedBatchScreen`, and `PhoneEraseScreen` preserve reversible 1-step `Delete call history` -> `Put back` and 2-step permanent `Erase` backed by local SQLite (`rams_phone_deleted.db`), rebuilt on `VibeTheme`, `ListScreen`, `ScreenHeader`, `ListRow`, `SectionLabel`, and `PhonePillButton`.

## Deviations from the Mockups

1. **Responsive `424 dp` layout on `macan` (vs `412 px` hardcoded mockup offsets):** `PhoneDialpad` (`Alignment.TopCenter` `60 dp` vs mockup hardcoded `left: 54px`) and `PhoneIncoming` (centered groove `166 dp` vs `left: 160px`, and right `Remind me` `end = 32.dp` vs `left: 284px`) stay responsive to `424 dp` per the 2026-12-18 settled rule.
2. **Real device data (no fake data):** Empty call logs, contacts, favorites, voicemails, and blocked lists show honest empty states rather than mockup sample entries (`Mom`, `Maya`, etc.).
3. **Mockup features without OS backing:** `PhoneIncoming`'s `Remind me` silences the ringer (no call-reminder daemon); `PhoneSettings` rows `Assisted dialing`, `Caller ID and spam`, `Nearby places`, and `Advanced` surface honest unavailable notices; `PhoneVideoCall` renders the v5 video UI shell (no carrier ViLTE `VideoCall` surface binding yet); `PhoneDisplayOptions -> Theme` persists the choice while VibeOS v5 remains dark-only; `AndroidManifest.xml` retains `@style/Theme.RamsOS` (an alias to `@style/Theme.VibeOS`) to keep shared host test `test_rams_phone_host.py` passing.

## How to Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsPhone RamsPhoneRoboTests
```

## How to Test

- **Pure-JVM unit tests and host checks:**
  ```bash
  bash vendor/vibeos/apps/Phone/tests/run.sh
  PYTHONPATH=vendor/vibeos/tools python3 -m unittest -v vblobs.tests.test_rams_phone_host
  ./vos test
  ```
- **Robolectric Native Graphics (`1272 x 2800 px @ 480 dpi`) flow, store, and 17-screen v5 capture tests:**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Phone/robotests/run.sh
  ```
- **Offline containerized `pixelmatch` scoring (all 17 Phone screens):**
  ```bash
  vendor/vibeos/tools/pixelmatch/score.sh \
    --robo vendor/vibeos/apps/Phone/robotests/run.sh \
    --test org.vibeos.phone.PhoneScreenshotTest \
    --out out/host/linux-x86/v5-scores/Phone
  ```

## On-Phone Checks (Hardware Verification on `macan`)

No `adb` / physical device access is available in the agent environment. After flashing a `macan` build, verify on hardware:

1. **Default dialer & overlays:** `adb shell cmd role get-role-holders android.app.role.DIALER` -> `org.vibeos.phone`; `adb shell dumpsys telecom | grep -i -E 'SystemDialer|InCallService'` -> `org.vibeos.phone/org.vibeos.phone.incall.RamsInCallService`.
2. **Dark v5 surfaces & zero light flash:** Cold-launch `PhoneActivity` and receive an incoming call over the lockscreen; verify `#000000` background, Inter 4.1 typography, cream outlines, and `#F26B1F` accents with no RamsOS paper flash.
3. **Live call flows:** Incoming call swipe-up Answer / swipe-down Decline, `Message` quick-reply rejection (`Call.reject(true, text)`), `Remind me` ringer silence, active call `Mute`, `Speaker`/Bluetooth/earpiece `CallEndpoint` routing, inline DTMF keypad tones, `Hold` / Call Waiting (`Answer`, `Decline`, `Swap`, `End held`), Back-to-background ongoing call notification return, and earpiece proximity screen-off wake lock.
4. **Contacts, call log, blocking, and Direct Boot:** Create/edit/star/delete contacts (`WRITE_CONTACTS`), single-tap Recents -> `Call details` (clears unread orange dot without dialing), soft `Delete call history` -> `Deleted calls` -> `Put back` and 2-step `Erase`, `Blocked numbers` add/unblock via `BlockedNumberContract`, and BFU emergency dialing via `com.android.phone.EmergencyDialer.DIAL`.
5. **Logs:** `adb logcat -d -s RamsInCallService RamsPhoneCallLog RamsPhoneAuxRepo RamsPhoneActivity` for clean `startForeground(FOREGROUND_SERVICE_TYPE_PHONE_CALL)` and zero unexpected exceptions.
6. **Pinned Recents filter pills (`PhoneRecents`, owner 2026-12-19):** `"All"` and `"Missed"` sit in shared `PinnedListScreen` at `headerHeight` (`16 dp` below the title row, single opaque block with one halo below). Scroll a long Recents history and confirm the filter pills sit right under the title at full brightness, stay put while call rows scroll, and rows fade cleanly under the block (`PhoneRecents` `92.69%` vs `99.05%` baseline solely from the owner-requested `16 dp` upward shift from `120 dp` to `104 dp`).

# RamsMessages (`org.vibeos.messages`)

Standalone RamsOS SMS/MMS messaging application (`ROLE_SMS`, `overrides: ["messaging"]`) for VibeOS.
Keeps AOSP `TelephonyProvider` and `MmsService` intact while replacing AOSP `messaging` with the settled
RamsOS no-bubble messaging experience (`MessagesMockup` & `ConversationMockup` in `Screens.kt`).

## Features

- **All 4 mandatory `ROLE_SMS` components** (`packages/modules/Permission/PermissionController/res/xml/roles.xml`):
  1. `SmsDeliverReceiver` (`BROADCAST_SMS` / `android.provider.Telephony.SMS_DELIVER`)
  2. `MmsWapPushReceiver` (`BROADCAST_WAP_PUSH` / `android.provider.Telephony.WAP_PUSH_DELIVER` `application/vnd.wap.mms-message`)
  3. `RespondViaMessageService` (`SEND_RESPOND_VIA_MESSAGE` / `android.intent.action.RESPOND_VIA_MESSAGE` `smsto:`)
  4. `ComposeSmsActivity` (`ACTION_SENDTO` / `ACTION_VIEW` for `sms:`, `smsto:`, `mms:`, `mmsto:`)
- **No-bubble conversation & day-grouped thread list:**
  - `MessagesListContent`: day-grouped `Section`s (`Today`, `Yesterday`, `This week`, `Earlier`), `TimeRow`s with `"Automated"` label on alphanumeric/shortcode senders and orange `Light(true)` at right end of name line for unread threads, `"N new"` / `"All read"` footer count, and `New message` contact/number picker.
  - `ConversationContent`: zero bubbles, received text flush-left from margin, sent text right-aligned with flush-left lines, honest delivery wording (`"Waiting for connection"`, `"Sending"`, `"Sent"`, `"Delivered"`, `"Read HH:mm"`, `"Not sent"`), automatic flight-mode/offline queue flush, 6-digit OTP `"Copy code NNN NNN"` copied with `ClipDescription.EXTRA_IS_SENSITIVE = true`, and `"Automated messages cannot be answered."` (no composer) on automated threads.
- **MMS & cross-app sharing:**
  - Clean-room OMA MMS PDU codec (`MmsPduCodec`) supporting `M-Notification.ind` download via `MmsService`, `M-Retrieve.conf` multipart decoding, and `M-Send.req` sending.
  - Accepts `ACTION_SEND` and `ACTION_SEND_MULTIPLE` from `RamsPhotos` and `RamsFiles`; received attachments open in `RamsPhotos` / `RamsFiles` via `ACTION_VIEW`.
- **Unified 1-step soft `Delete` & 2-step `Erase`:**
  - `Delete` moves conversations into `Deleted` (persisted in `rams_messages_deleted.db`, never auto-emptied) with 1-step `Put back`; 2-step `Erase` permanently removes deleted threads from `TelephonyProvider`.
- **Ledger integration (`MessagesNotifier`):**
  - Posts `Notification.MessagingStyle` with `org.vibeos.rams.extra.AUTOMATED`, `org.vibeos.rams.extra.SENDER_KEY`, and `org.vibeos.rams.extra.KEPT_APP = "Messages"` so `RamsLedgerLib` classifies human threads under `From people` and automated senders under `From machines` with per-sender `"Ledger entries"` control.
- **Release 18 → Release 19 OTA parity:**
  - `VibeOSRamsFrameworkRes` sets `config_defaultSms = "org.vibeos.messages"`, `sysconfig-vibeos-rams.xml` marks `org.vibeos.messages` `stopped="false"`, and `overrides: ["messaging"]` removes `com.android.messaging`. On OTA, AOSP `RoleService` detects the package-state hash change, removes the absent `com.android.messaging`, and `SmsRoleBehavior.getFallbackHolderAsUser()` grants `ROLE_SMS` to `org.vibeos.messages` (while leaving any user-chosen third-party SMS app untouched).

## Building

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsMessages RamsMessagesRoboTests VibeOSRamsFrameworkRes
```

## Testing

- **Pure-JVM unit tests & manifest/wiring checks (`./vos test`):**
  ```bash
  ./vos test
  ```
- **Host Robolectric Native Graphics (RNG) golden screenshots & Android behavior tests:**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Messages/robotests/run.sh
  ```

## On-Device Verification

- `adb shell cmd role get-role-holders android.app.role.SMS` → `org.vibeos.messages`
- Send & receive SMS across flight-mode transitions (`"Waiting for connection"` → `"Delivered"`), receive MMS photo attachments and open them in `RamsPhotos`, share a photo from `RamsPhotos → In Messages`, tap `"Copy code NNN NNN"` on an automated OTP message and verify `RamsKeyboard` masks it, and confirm human vs automated notifications appear under `From people` vs `From machines` in `Ledger`.

## What Is Not Done Yet

- Live on-phone verification of carrier SMS/MMS delivery reports, WAP Push MMS download over cellular MMSC, and Release 18 → 19 OTA role migration on OnePlus 15R (`macan`).
- Group MMS (multi-recipient thread UI) currently opens single-recipient conversations; multi-recipient group threads can be added if needed.

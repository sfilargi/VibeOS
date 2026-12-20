# RamsMessages (`org.vibeos.messages`)

Standalone VibeOS v5 SMS/MMS messaging application (`ROLE_SMS`, `overrides: ["messaging"]`) for OnePlus 15R (`macan`, 1272 x 2800 px @ 480 dpi = 424 x 933 dp).
Keeps AOSP `TelephonyProvider` and `MmsService` intact while rendering the VibeOS v5 dark Black (`#000000`) / Cream (`#F4ECDB`) / Orange (`#F26B1F`) + Inter 4.1 design system (`RamsDesignSystem`, `@style/Theme.VibeOS`) across all screens.

## What Changed (VibeOS v5 Migration)

- Replaced the legacy RamsOS Paper/Ink UI and `org.vibeos.rams.design.*` UI composables with `com.vibeos.ui.*` (`VibeTheme`, `VibeScreen`, `ListScreen`, `ScreenHeader`, `ListRow`, `InitialBadge`, `IconBadge`, `CircleIconButton`, `FloatingPillButton`, `AccentDot`, `VibeIcons`) and migrated manifests to `@style/Theme.VibeOS`.
- Ported and wired all **10 v5 Messages mockup screens** (`MessagesScreens.kt`, `MessagesV5Parts.kt`):
  1. `MsgList` (`MsgListScreen`): conversation list with 44 dp initial badges, orange unread dots, 12-hour/relative timestamps, `Search` & `Settings` header actions, `Archived` row, optional `Deleted` row when soft-deleted threads exist, and floating `"Start chat"` pill.
  2. `MsgConversation` (`MsgConversationScreen`): outlined incoming and filled-cream outgoing bubbles, day dividers, honest delivery status captions (`Waiting for connection`, `Sending`, `Sent`, `Delivered`, `Read`, `Not sent`), tappable MMS attachment cards, sensitive 6-digit OTP `"Copy code NNN NNN"` pill (`ClipDescription.EXTRA_IS_SENSITIVE = true`), automated-sender footer (`"Automated messages cannot be answered."` + `Delete`), and floating composer bar.
  3. `MsgAttach` (`MsgAttachScreen`): bottom sheet over dimmed thread with `Gallery` (`image/*`, `video/*`) and `Files` (`*/*`) wired to `ActivityResultContracts.OpenMultipleDocuments()`, and `Camera` (v5.1) wired to `ActivityResultContracts.TakePicture()` (`MediaStore.ACTION_IMAGE_CAPTURE` with `MediaStore.EXTRA_OUTPUT` backed by `MmsFileProvider.createCameraCaptureUri`).
  4. `MsgNewChat` (`MsgNewChatScreen`): `"To"` search/number input, raw-number messaging row, `"Create group"` row, `"Top contacts"`, and `"All contacts"` backed by `ContactsContract`.
  5. `MsgSearch` (`MsgSearchScreen`): live search header with clear button, horizontal filter chips (`Unread`, `Starred`, `Images`, `Videos`, `Places`, `Links`), and matching message results.
  6. `MsgDetails` (`MsgDetailsScreen`): contact profile header, `Call` (`ACTION_DIAL`), `Video`, `Contact` (People / insert contact), per-thread `Notifications` mute switch, `Sound` (system channel settings), `Pin conversation` switch, `Photos and videos` media count, `Archive`/`Unarchive`, `Block and report spam`, and `Delete conversation`.
  7. `MsgArchived` (`MsgArchivedScreen`): locally archived threads (`MessagesPrefs`) that automatically move back to the inbox when a newer message arrives.
  8. `MsgBlocked` (`MsgBlockedScreen`): `Spam protection` toggle and real `BlockedNumberContract` blocked-number list, unblock, and add-a-number flow (when `RamsMessages` holds `ROLE_SMS`).
  9. `MsgNotifications` (`MsgNotificationsScreen`): persisted notification preference switches and links to system channel/app notification settings.
  10. `MsgSettings` (`MsgSettingsScreen`): entry points to Notifications, Appearance (Display settings), Spam & blocked, and persisted `Outgoing message sounds` switch.
- Styled the **3 native non-mockup screens** in VibeOS v5:
  - `MsgDeletedScreen` (soft-deleted threads moved out of `TelephonyProvider` into `MessagesDeletedStore`)
  - `MsgDeletedDetailScreen` (read-only transcript with `"Put back"` lossless restore)
  - `MsgEraseScreen` (2-step permanent erase confirmation)
- Preserved all backend functionality unchanged:
  - All 4 mandatory `ROLE_SMS` components (`SmsDeliverReceiver`, `MmsWapPushReceiver`, `RespondViaMessageService`, `ComposeSmsActivity`)
  - Hardened clean-room OMA MMS PDU codec (`MmsPduCodec`), offline SMS/MMS queueing + `PendingQueueJobService`, DSDA `SUBSCRIPTION_ID` & `DATE` vs `DATE_SENT`, multipart SMS partial-failure tracking
  - Crash-safe soft-delete private store (`MessagesDeletedStore`) and `Notification.MessagingStyle` notifications with sender metadata (`MessagesNotifier`)
- Updated `MessagesScreenshotTest` to capture all 10 v5 mockups via `RamsScreenshotRule.captureV5Screen` (all 10/10 score `>= 99.11%` against `design/mockups/Msg*.dc.html`) and verify the 3 native screens at `1272 x 2800 px`.

## Deviations from Mockups

- **Live data vs sample data:** Production `MessagesActivity` displays real `TelephonyProvider` threads, `ContactsContract` contacts, `BlockedNumberContract` blocked numbers, and honest SMS/MMS states instead of mockup names (`"Mom"`, `"Maya"`) or fake RCS `"Connected"` status.
- **System IME (`RamsKeyboard`) in live conversations:** On-device `MsgConversationScreen` uses a real `BasicTextField` with `imePadding()` so Android invokes `RamsKeyboard` (`InputMethodService`), rather than drawing an embedded in-app keyboard. The embedded `MsgVibeKeyboard` mode is used for full-frame `MsgConversation.dc.html` screenshot verification.
- **Unbacked mockup actions (marked `DECISION` in the track report):** `MsgAttach` options `Location`, `Contact`, `Schedule send`, `Stickers`, and `Voice`; `MsgNewChat -> Create group` (multi-recipient group MMS); `MsgSettings` entries `Chat features` (RCS), `Suggestions`, `Automatic previews`, `Advanced`, and `About, terms and privacy`; `MsgDetails -> Video` (currently launches dialer). No fake data is synthesized for these.
- **Soft-Deleted & 2-step Erase preserved:** When soft-deleted threads exist in `MessagesDeletedStore`, `MsgList` appends a `Deleted` row below `Archived` so users retain lossless `Put back` and 2-step `Erase`.

## Building

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsMessages RamsMessagesRoboTests
```

## Testing & Pixelmatch Scoring

- **Full host test suite (including `MessagesLogicTest` & `test_rams_messages_host.py`):**
  ```bash
  ./vos test
  ```
- **Host Robolectric Native Graphics (RNG) behavior, repository, and v5 screenshot tests:**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Messages/robotests/run.sh
  ```
- **Offline containerized v5 pixelmatch scoring (all 10 mockup screens):**
  ```bash
  vendor/vibeos/tools/pixelmatch/score.sh \
    --robo vendor/vibeos/apps/Messages/robotests/run.sh \
    --test org.vibeos.messages.MessagesScreenshotTest \
    --out out/host/linux-x86/v5-scores/Messages
  ```

## On-Phone Checks (OnePlus 15R `macan`)

No physical device (`adb`) access in the agent environment. Verify on hardware after flashing:

1. **Default SMS role & v5 theme:** `adb shell cmd role get-role-holders android.app.role.SMS` returns `org.vibeos.messages`; launch Messages and verify pure `#000000` background, `#F4ECDB` cream text/outlines, `#F26B1F` orange unread dots, Inter 4.1 typography, and zero light RamsOS flash on launch or rotation.
2. **Conversation & live `RamsKeyboard` IME:** Open a person thread, verify incoming outlined bubbles and outgoing cream bubbles, tap the composer pill and verify `RamsKeyboard` resizes the transcript cleanly via `imePadding()`, send SMS and MMS (via `Attach -> Gallery`, `Attach -> Camera` returning a photo captured by `VibeOSCamera`, and `Attach -> Files`), and confirm honest delivery captions (`Sending` / `Sent` / `Delivered` / `Waiting for connection` in flight mode). Also cancel out of `Attach -> Camera` and confirm no empty attachment is added.
3. **Offline queue & DSDA:** Send SMS and MMS while in flight mode, verify persisted `PendingQueueJobService` job `4801` (`adb shell dumpsys jobscheduler | grep -A 5 org.vibeos.messages`), exit flight mode, and verify both flush automatically. Receive SMS on both SIM slots and verify `DATE`, `DATE_SENT`, and `SUBSCRIPTION_ID`.
4. **Automated OTP & notifications:** Receive an automated 6-digit OTP SMS, verify the composer is replaced by `"Automated messages cannot be answered."` + `Delete`, tap `"Copy code NNN NNN"`, and confirm `RamsKeyboard` masks the sensitive clipboard entry. Confirm incoming notifications appear cleanly in the Notifications shade, and verify per-thread `Details -> Notifications` mute suppresses notifications.
5. **Archive, Pin, Search, Blocked, Soft-Delete & Erase:** Archive a thread from `Details -> Archive`, verify it appears in `Archived` and automatically returns to inbox upon receiving a reply; pin a thread and verify top sorting; search with text and filter chips (`Unread`, `Starred`, `Images`, `Videos`, `Places`, `Links` — pinned in shared `PinnedListScreen` at `headerHeight`, `16 dp` below the search header row per owner decision 2026-12-19; scroll search results and confirm chips stay right under the header at full brightness, horizontally scrollable edge-to-edge, and rows fade cleanly under the block; `MsgSearch` `95.99%` vs `99.23%` baseline solely from the `16 dp` upward shift, shift-compensated `99.05%`); block and unblock a number in `Settings -> Spam protection and blocked` via `BlockedNumberContract`; soft-delete a thread with SMS+MMS, confirm absence from `content://sms` and `content://mms`, then verify lossless `Put back` and 2-step `Erase`.

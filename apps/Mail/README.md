# RamsMail (`org.vibeos.mail`)

Standalone VibeOS v5 IMAP4rev1 + SMTP-over-TLS email client built strictly on `RamsDesignSystem` (`com.vibeos.ui.*`, `Theme.VibeOS`, Inter 4.1; zero Material dependencies, zero Google libraries, zero WebView execution, zero telemetry).

## What Changed (VibeOS v5 UI Migration)

- Replaced the legacy RamsOS Paper/Ink UI (`org.vibeos.rams.design.*`, `Theme.RamsOS`) across the entire app and its Robolectric tests with the VibeOS v5 black/cream/orange design system (`VibeTheme`, `ListScreen`, `ScreenHeader`, `ListRow`, `Chip`, `PillButton`, `CircleIconButton`, `FloatingPillButton`, `InitialBadge`, `IconBadge`, `AccentDot`, `SwitchRow`, `VibeTextField`, `VibeIcons`).
- Ported all 3 Mail mockups (`MailInbox`, `MailRead`, `MailCompose`) from the v5 handover into the production composables (`MailInboxContent`, `MailReadContent`, `MailComposeContent`) and verified `>= 99%` pixel match on `macan` (`1272 x 2800 px` @ `480 dpi` / DPR 3) via the offline containerized pixelmatch scorer:
  - `MailInbox`: **99.07%** (PASS)
  - `MailRead`: **99.09%** (PASS)
  - `MailCompose`: **99.80%** (PASS)
- Rebuilt all native non-mockup screens on the same v5 theme and components:
  - `MailSearchContent` — local search across cached senders, subjects, recipients, and body text.
  - `MailFolderContent` — `Archive` and `Deleted` mailbox views with 2-step `Erase deleted mail`.
  - `MailEraseContent` — 2-step permanent server + local erase confirmation.
  - `MailAccountSetupContent` — first-run and editable IMAP/SMTP TLS account setup form (reachable on first run, from the Inbox `Folders` section, and via `org.vibeos.mail.ACTION_ACCOUNT_SETTINGS` from `RamsSettings`).
- Wired real IMAP/SQLite capabilities for the v5 controls:
  - **Starred** (`MailFolderTab.Starred` chip and `MailRead` Star toggle): persisted in SQLite (`is_starred`, schema v2 -> v3) and synced with IMAP `\Flagged` (`UID STORE +/-FLAGS.SILENT (\Flagged)`).
  - **Archive** (`MailRead` Archive button and `Mailbox.Archive`): discovered via RFC 6154 `\Archive`, persisted in `AccountStore`, moved via `UID MOVE` / `UID COPY` + `EXPUNGE`.
  - **Mark as unread** (`MailRead` More options menu): sets `is_new = 1` locally and clears `\Seen` on IMAP.
  - **Local search** (`MailInbox` Search button): queries cached non-deleted mail in SQLite.
  - **Attach file** (`MailCompose` header button): wired to `ActivityResultContracts.OpenMultipleDocuments` and copied into the app cache outbox.

## Core Mail Architecture

- **Clean-room IMAP4rev1 + SMTP over mandatory TLS:**
  - `ImapClient` (`SSLSocket`, implicit TLS on port 993 or `STARTTLS` upgrade on port 143 with RFC 6125 hostname verification; refuses to transmit credentials without active TLS). Uses `BODY.PEEK[]` so syncing never silently marks mail `\Seen`, auto-discovers RFC 6154 `SPECIAL-USE` folders (`\Drafts`, `\Sent`, `\Trash`, `\Archive`), moves messages with RFC 6851 `UID MOVE` (falling back to `UID COPY` + `\Deleted` + `EXPUNGE`), tracks confirmed destination UIDs via RFC 4315 `[COPYUID ...]` (falling back to unique `UID SEARCH HEADER Message-ID`), and issues `\Deleted` + `EXPUNGE` / `UID EXPUNGE` on 2-step permanent Erase only for confirmed Trash UIDs. Caps IMAP lines at 64 KB and literals at 25 MB.
  - `SmtpClient` (`SSLSocket`, implicit TLS on port 465 or `STARTTLS` on port 587; `AUTH PLAIN` with `AUTH LOGIN` fallback; RFC 5321 dot-stuffing).
- **RFC 5322 / MIME & Privacy-Preserving HTML Sanitizer:**
  - `Rfc5322MimeParser` decodes RFC 2047 encoded-words (`B`/`Q`), RFC 2231 attachment filenames, Base64 and Quoted-Printable transfer encodings, and recursive `multipart/*` trees; `Rfc5322MessageBuilder` strips CR/LF from header fields and addresses.
  - Strictly header-driven automated mail detection (`Auto-Submitted`, `List-Unsubscribe`, `List-Id`, `Precedence`, `X-Auto-Response-Suppress`).
  - `HtmlMailSanitizer` renders plain-text-first without WebView or JavaScript. External `http://`/`https://` image URLs are blocked by default behind the `Pictures` `SwitchRow`.
- **Attachments, Notifications & Credentials:**
  - Received attachments save under Mail's app-private `Mail/` directory and open in `RamsFiles` (`org.vibeos.files/.FilesActivity`) via unexported `FileProvider` (`org.vibeos.mail.provider`, `FLAG_GRANT_READ_URI_PERMISSION`, `EXTRA_BACK_LABEL = "Mail"`, `EXTRA_ORIGIN_INFO`).
  - Pre-grants `android.permission.POST_NOTIFICATIONS` via `/product/etc/default-permissions/default-permissions-org.vibeos.mail.xml` and posts `CATEGORY_EMAIL` notifications with sender metadata extras.
  - Account passwords are encrypted with Android Keystore AES-256-GCM; refuses to save if Keystore encryption fails and scrubs any legacy `password_fb` key.

## Deviations from Mockups

- **Responsive 424 dp layout:** Mockups are authored on a 412 x 915 frame; screens use responsive `fillMaxWidth()` / `ListScreen` layout for `macan` (`424 x 933 dp`).
- **Inbox `Folders` section:** In the live app, a `Folders` section below the Inbox message list provides access to `Archive`, `Deleted`, and `Mail account` (not present in the `MailInbox` mockup).
- **MailRead dynamic controls:** On real messages containing remote HTML images, a `Pictures` privacy `SwitchRow` appears above the body; on 1-on-1 messages with no other recipients, `Reply all` is hidden; on deleted messages, actions switch to `Put back` and `Erase`.
- **MailCompose Attach icon:** `MailCompose.dc.html` renders the Archive-box SVG (`VibeIcons.Archive`) for the `Attach file` button; kept verbatim to match the mockup (logged as a `DECISION` item in the track report).
- **MailCompose back auto-save:** Pressing Close/Back on a non-empty compose screen saves the draft to `Drafts` rather than silently discarding user text; existing drafts include a `Delete draft` pill.
- **Unread row semantics:** The unread `AccentDot` exposes TalkBack `contentDescription = "New"` to preserve existing B-19 accessibility coverage.

## How to Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
    ./vos build RamsMail RamsMailRoboTests
```

Never add `RamsMailRoboApp` or `RamsMailRoboTests` to `PRODUCT_PACKAGES`.

## How to Test

- **Pure-JVM protocol, MIME, sanitizer, and formatting unit tests** (also run by `./vos test` via `vendor/vibeos/tools/vblobs/tests/test_rams_mail_host.py`):
  ```bash
  bash vendor/vibeos/apps/Mail/tests/run.sh
  ```
- **Host Robolectric SQLite + Compose accessibility + RNG screenshot tests:**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Mail/robotests/run.sh
  ```
- **Offline v5 pixelmatch scoring against the HTML mockups:**
  ```bash
  vendor/vibeos/tools/pixelmatch/score.sh \
    --robo vendor/vibeos/apps/Mail/robotests/run.sh \
    --test org.vibeos.mail.MailScreenshotTest \
    --out out/host/linux-x86/v5-scores/Mail \
    MailInbox MailRead MailCompose
  ```
- **Full VibeOS host suite:**
  ```bash
  ./vos test
  ```

## On-Phone Verification Checks

After flashing a `macan` build, verify on hardware:
1. **v5 dark theme & typography:** Launch Mail from Launcher; confirm pure `#000000` background, `#F4ECDB` cream text/outlines, `#F26B1F` unread dot, Inter 4.1 ExtraLight/Light rendering, and no light `#F2F2F0` flash during startup (`Theme.VibeOS`).
2. **Permissions & Keystore security:**
   ```bash
   adb shell ls -l /product/etc/default-permissions/default-permissions-org.vibeos.mail.xml
   adb shell dumpsys package org.vibeos.mail | grep -A1 POST_NOTIFICATIONS
   adb shell dumpsys package org.vibeos.mail | grep -A3 "org.vibeos.mail.provider"
   adb shell su 0 cat /data/user/0/org.vibeos.mail/shared_prefs/rams_mail_account.xml
   ```
   Confirm `POST_NOTIFICATIONS: granted=true`, `FileProvider` `exported=false`, and `password_enc`/`password_iv` present with no `password_fb`.
3. **Live IMAP/SMTP flows:** Configure an account, verify TLS login and folder discovery, sync Inbox/Sent/Drafts/Archive/Deleted, toggle Star (`\Flagged`) and verify in the `Starred` chip, Archive a message and move it back to Inbox, Mark as unread (`-\Seen`), search locally, attach a document via the Compose Attach button, and send via SMTP TLS.
4. **Delete / Put back / 2-step Erase:** Delete a message from Inbox -> verify in `Deleted` -> `Put back` -> delete again -> 2-step `Erase` -> confirm only the targeted UID is expunged from server Trash.
5. **Attachment handoff & notifications:** Tap a PDF/image attachment card in `MailRead` -> confirms `RamsFiles` opens it cleanly without `FileUriExposedException` and Back returns to Mail. Receive a new email -> verify incoming notification in the Notifications shade and TalkBack `"New"` announcement on unread rows.
6. **Pinned folder chips & search bar (`MailInbox` & `MailSearch`, owner 2026-12-19):** `MailInbox` folder chips (`Inbox` / `Starred` / `Sent` / `Drafts`) and `MailSearchContent`'s `"Search mail"` pill (`FloatingSearchPill`) sit in shared `PinnedListScreen` at `headerHeight` (`16 dp` below the title row, single opaque block with one halo below). Scroll Inbox and Search results and confirm the chips/search pill sit right under the title at full brightness, stay put while messages scroll, and rows fade cleanly beneath the block (`MailInbox` `89.76%` vs `98.82%` baseline: `-6.89%` from the owner-requested `16 dp` upward shift plus `-2.17%` from commit `b32f0cc`'s outlined `Compose` FAB).

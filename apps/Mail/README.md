# RamsMail (`org.vibeos.mail`)

Standalone RamsOS IMAP4rev1 + SMTP-over-TLS email client for VibeOS, built strictly on `RamsDesignSystem` (zero Material dependencies, zero Google libraries, zero WebView execution, zero telemetry).

## What It Is

- **Clean-room IMAP4rev1 + SMTP over mandatory TLS:**
  - `ImapClient` (`SSLSocket`, implicit TLS on port 993 or `STARTTLS` upgrade on port 143 with RFC 6125 hostname verification; refuses to transmit credentials without active TLS). Uses `BODY.PEEK[]` so syncing never silently marks mail `\Seen`, auto-discovers RFC 6154 `SPECIAL-USE` folders (`\Drafts`, `\Sent`, `\Trash`), moves messages with RFC 6851 `UID MOVE` (falling back to `UID COPY` + `\Deleted` + `EXPUNGE`), tracks confirmed destination UIDs via RFC 4315 `[COPYUID ...]` (falling back to unique `UID SEARCH HEADER Message-ID`), and issues `\Deleted` + `EXPUNGE` / `UID EXPUNGE` on 2-step permanent Erase only for confirmed Trash UIDs. Caps IMAP lines at 64 KB and literals at 25 MB to prevent OOM, ignores `{NNN}` inside untagged status text, and skips untagged responses before `APPEND` `+` continuations.
  - `SmtpClient` (`SSLSocket`, implicit TLS on port 465 or `STARTTLS` on port 587; `AUTH PLAIN` with `AUTH LOGIN` fallback; RFC 5321 dot-stuffing).
- **RFC 5322 / MIME & Privacy-Preserving HTML Sanitizer:**
  - `Rfc5322MimeParser` decodes RFC 2047 encoded-words (`B`/`Q`), RFC 2231 attachment filenames, Base64 and Quoted-Printable transfer encodings, and recursive `multipart/*` trees; `Rfc5322MessageBuilder` strips CR/LF from all header fields and addresses.
  - Strictly header-driven `"Automated"` marking (`Auto-Submitted` != `no`, `List-Unsubscribe`, `List-Id`, `Precedence: bulk|list|junk|auto_reply`, `X-Auto-Response-Suppress`) — never heuristic guessing.
  - `HtmlMailSanitizer` renders plain-text-first and sanitizes HTML-only mail into structured text without WebView or JavaScript. External `http://`/`https://` image URLs (including `<img>`/`<source>` `src`/`srcset`, `<video poster>`, `<style>` blocks, and inline `style="...url(...)..."` on all tags) are blocked by default behind the `Pictures` `SwitchRow` (`"Not loaded, so the sender cannot see you read it"`).
- **Unified RamsOS Mail Interface (all 9 `mockup/apps/Mail.kt` screens + Account Setup):**
  - Four fixed mailboxes (`Choice`: `Inbox`, `Drafts`, `Sent`, `Deleted`) grouped by day (`Today`, `Yesterday`, `This week`, `Earlier`), with TalkBack `"New"` semantics on unread indicator lamps and all SQLite/KeyStore/disk I/O off the main thread.
  - Opened messages save attachments in Mail's app-private `Mail/` directory and hand them off to `RamsFiles` (`org.vibeos.files/.FilesActivity`) via an unexported `FileProvider` (`org.vibeos.mail.provider`, `content://` URI + `FLAG_GRANT_READ_URI_PERMISSION`, `EXTRA_BACK_LABEL = "Mail"`, `EXTRA_ORIGIN_INFO`), where `RamsFiles` imports them into `/storage/emulated/0/Mail` and returns cleanly to `Mail` on Back.
  - `Back` on Compose / Reply / Reply all / Forward saves work to `Drafts` (`"Back keeps what you write in Drafts."`).
  - 1-step reversible `Delete` moves mail to `Deleted` (recording its origin mailbox for `Put back` and clearing the source-mailbox `remote_uid` until the Trash UID is confirmed), and 2-step permanent `Erase` erases both local cache and server Trash. Schema v1 -> v2 clears any unconfirmed Release 19 `Deleted` `remote_uid` values on OTA upgrade.
  - First-run IMAP/SMTP account setup form (also reachable from `Inbox` → `Mail account` and via `org.vibeos.mail.ACTION_ACCOUNT_SETTINGS` from `RamsSettings`), storing passwords encrypted via Android Keystore AES-256-GCM; refuses to save if Keystore encryption fails and scrubs any legacy `password_fb` key.
  - Pre-grants `android.permission.POST_NOTIFICATIONS` (`fixed="false"`) via `/product/etc/default-permissions/default-permissions-org.vibeos.mail.xml` (with runtime fallback on account save) and posts `CATEGORY_EMAIL` notifications with `LedgerContract.EXTRA_AUTOMATED` and `LedgerContract.EXTRA_SENDER_KEY` so `RamsLedgerLib` classifies human mail under `From people` and automated mail under `From machines`.

## How to Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
    ./vos build RamsMail RamsMailRoboTests
```

Product wiring (`PRODUCT_PACKAGES += RamsMail` in `vendor/vibeos/ui/rams.mk`) is performed in Phase 6 gate task `P6.6`. Never add `RamsMailRoboApp` or `RamsMailRoboTests` to `PRODUCT_PACKAGES`.

## How to Test

- **Pure-JVM protocol, MIME, sanitizer, and formatting unit tests** (also executed by `./vos test` via `tools/vblobs/tests/test_rams_mail_host.py`):
  ```bash
  bash vendor/vibeos/apps/Mail/tests/run.sh
  ```
- **Host Robolectric SQLite + Native Graphics (`graphicsMode=NATIVE`, SDK 36) screenshot tests** covering all 9 `mail-*` storybook screens plus Account Setup at `1272 × 2800 px @ 480 dpi`:
  ```bash
  ./vos shell bash vendor/vibeos/apps/Mail/robotests/run.sh
  ```
- **Full VibeOS host suite:**
  ```bash
  ./vos test
  ```

## How to Use

- Open **Mail** from `RamsLauncher` (or send a `mailto:` link, `ACTION_SEND` / `ACTION_SEND_MULTIPLE` share from `Photos` / `Files` / `Browser`, or `org.vibeos.mail.ACTION_ACCOUNT_SETTINGS` from `RamsSettings`).
- Enter your email address, app password, IMAP host/port/TLS mode, and SMTP host/port/TLS mode, then press `Save` to verify TLS login and discover server folders.

## On-Phone Verification Checks

```bash
# 1. Verify default-permissions XML is installed and POST_NOTIFICATIONS is granted:
adb shell ls -l /product/etc/default-permissions/default-permissions-org.vibeos.mail.xml
adb shell dumpsys package org.vibeos.mail | grep -A1 POST_NOTIFICATIONS
# Expected: android.permission.POST_NOTIFICATIONS: granted=true

# 2. Verify unexported FileProvider is registered and no plaintext password_fb exists:
adb shell dumpsys package org.vibeos.mail | grep -A3 "org.vibeos.mail.provider"
# Expected: authority=org.vibeos.mail.provider, exported=false, grantUriPermissions=true
adb shell su 0 cat /data/user/0/org.vibeos.mail/shared_prefs/rams_mail_account.xml
# Expected: contains password_enc and password_iv; NO password_fb key.

# 3. Verify IMAP Trash UID tracking (B-2):
#    - Delete a message from Inbox, switch to Deleted, verify it appears in server Trash.
#    - Tap Put back -> message returns to Inbox on server (wrong Trash message untouched).
#    - Delete again -> 2-step Erase -> only the intended email is expunged from server Trash.

# 4. Verify attachment handoff to RamsFiles (B-6):
#    - Open a mail with a PDF/image attachment and tap the attachment row.
#    - Expected: RamsFiles opens the FileDetail screen (no FileUriExposedException in logcat),
#      file is saved under /storage/emulated/0/Mail/<filename>, Back returns to Mail.
adb shell ls -l /storage/emulated/0/Mail/

# 5. Verify incoming mail reaches RamsLedgerLib (B-7) and TalkBack announces "New" (B-19):
#    - Send a test email to the configured account, open Mail Inbox to sync.
#    - Expected: notification appears in RamsLauncher Ledger under "From people" (or "From machines"
#      for automated mail). With TalkBack enabled, unread rows announce "New".
```

## What Is Not Done Yet

- On-device verification against live IMAP/SMTP TLS servers on OnePlus 15R (`macan`), including Keystore hardware-backed encryption, `FileProvider` -> `RamsFiles` attachment handoff into `/storage/emulated/0/Mail`, and `RamsLedgerLib` live notification classification.
- Multiple simultaneous mail accounts, IMAP IDLE push, S/MIME / PGP signing, and OAuth2 XOAUTH2 tokens (standard IMAP/SMTP password / app-password auth is implemented).

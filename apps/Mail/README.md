# RamsMail (`org.vibeos.mail`)

Standalone RamsOS IMAP4rev1 + SMTP-over-TLS email client for VibeOS, built strictly on `RamsDesignSystem` (zero Material dependencies, zero Google libraries, zero WebView execution, zero telemetry).

## What It Is

- **Clean-room IMAP4rev1 + SMTP over mandatory TLS:**
  - `ImapClient` (`SSLSocket`, implicit TLS on port 993 or `STARTTLS` upgrade on port 143 with RFC 6125 hostname verification; refuses to transmit credentials without active TLS). Uses `BODY.PEEK[]` so syncing never silently marks mail `\Seen`, auto-discovers RFC 6154 `SPECIAL-USE` folders (`\Drafts`, `\Sent`, `\Trash`), moves messages with RFC 6851 `UID MOVE` (falling back to `UID COPY` + `\Deleted` + `EXPUNGE`), and issues real `\Deleted` + `EXPUNGE` / `UID EXPUNGE` on 2-step permanent Erase.
  - `SmtpClient` (`SSLSocket`, implicit TLS on port 465 or `STARTTLS` on port 587; `AUTH PLAIN` with `AUTH LOGIN` fallback; RFC 5321 dot-stuffing).
- **RFC 5322 / MIME & Privacy-Preserving HTML Sanitizer:**
  - `Rfc5322MimeParser` decodes RFC 2047 encoded-words (`B`/`Q`), RFC 2231 attachment filenames, Base64 and Quoted-Printable transfer encodings, and recursive `multipart/*` trees.
  - Strictly header-driven `"Automated"` marking (`Auto-Submitted` != `no`, `List-Unsubscribe`, `List-Id`, `Precedence: bulk|list|junk|auto_reply`, `X-Auto-Response-Suppress`) — never heuristic guessing.
  - `HtmlMailSanitizer` renders plain-text-first and sanitizes HTML-only mail into structured text without WebView or JavaScript. External `http://`/`https://` image URLs are blocked by default behind the `Pictures` `SwitchRow` (`"Not loaded, so the sender cannot see you read it"`).
- **Unified RamsOS Mail Interface (all 9 `mockup/apps/Mail.kt` screens + Account Setup):**
  - Four fixed mailboxes (`Choice`: `Inbox`, `Drafts`, `Sent`, `Deleted`) grouped by day (`Today`, `Yesterday`, `This week`, `Earlier`).
  - Opened messages save attachments to `/storage/emulated/0/Mail` and open them in `RamsFiles` (`org.vibeos.files/.FilesActivity`) with `EXTRA_BACK_LABEL = "Mail"` and `EXTRA_ORIGIN_INFO`.
  - `Back` on Compose / Reply / Reply all / Forward saves work to `Drafts` (`"Back keeps what you write in Drafts."`).
  - 1-step reversible `Delete` moves mail to `Deleted` (recording its origin mailbox for `Put back`), and 2-step permanent `Erase` erases both local cache and server Trash.
  - First-run IMAP/SMTP account setup form (also reachable from `Inbox` → `Mail account` and via `org.vibeos.mail.ACTION_ACCOUNT_SETTINGS` from `RamsSettings`), storing passwords encrypted via Android Keystore AES-256-GCM.
  - New unseen Inbox messages post `CATEGORY_EMAIL` notifications with `LedgerContract.EXTRA_AUTOMATED` and `LedgerContract.EXTRA_SENDER_KEY` so `RamsLedgerLib` classifies human mail under `From people` and automated mail under `From machines`.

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

## What Is Not Done Yet

- Product inclusion in `vendor/vibeos/ui/rams.mk` (owned by task `P6.6`).
- On-device verification against live IMAP/SMTP TLS servers on OnePlus 15R (`macan`), including Keystore hardware-backed encryption, `/storage/emulated/0/Mail` FUSE permissions, `RamsFiles` attachment handoff, and `RamsLedgerLib` live notification classification.
- Multiple simultaneous mail accounts, IMAP IDLE push, S/MIME / PGP signing, and OAuth2 XOAUTH2 tokens (standard IMAP/SMTP password / app-password auth is implemented).

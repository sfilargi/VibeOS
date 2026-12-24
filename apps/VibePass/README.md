<!-- SPDX-License-Identifier: GPL-3.0-only -->
# VibePass — VibeOS's password manager and security-key provider

VibePass (`org.vibeos.vibepass`, **GPL-3.0-only**) keeps passwords and one-time codes in an encrypted vault,
fills them through autofill (chips in the VibeOS keyboard) and Credential Manager, and lets browsers and apps
use a FIDO2 / CTAP1 (U2F) security key over NFC through Credential Manager, without Google Play Services. AOSP has no
FIDO client of its own (`packages/modules/Nfc` only exposes `IsoDep`), so VibePass speaks CTAP itself.

It was **stavfido2** (`org.stavkey.fido2`, github.com/sfilargi/stavfido2 @
`418d68d277f5acce568db55b43f68aa81d1a3100`, 0.1.2), built from that pin plus two VibeOS patches. On
2026-12-23 (owner: "Rename stavfido2 to vibepass and fold it into vibeos", "Rename everything",
"V5 screens") it was imported here with both patches folded in, renamed, and given v5 screens. The
upstream repository is unchanged. DESIGN.md keeps stavfido2's design record (decisions, CTAP / WebAuthn
mapping, review rounds); `ref/` lists the reference sources (`ref/fetch.sh` downloads them, gitignored).

Owner 2026-12-22/23: VibePass becomes VibeOS's password manager and replaces Bitwarden ("Bitwarden is far
too fat"). Order: (1) vault, autofill, Credential Manager passwords and one-time codes (owner "Go go go on
all", 2026-12-23); (2) passkeys in the vault, post-quantum where the site allows (owner "1B", "we should use PQC
keys", 2026-12-23; moved ahead of the import); (3) Bitwarden import, passkeys included; (4) the home sync server
(VPN only, zero-knowledge, recovery by the phones and four YubiKey 5s); (5) remove Bitwarden. All five are done:
Bitwarden is not shipped since 2026-12-24 (owner), and VibePass is the default Autofill service and primary
passkey provider (overlay/framework-res; devices already set up move over once by SettingsProvider
CredentialServiceDefaultUpgrade v4).

## Vault

- **Format** (`vault/Vault.kt`): each login is a set of fields (`name`, `username`, `password`, `uris`,
  `totp`, `notes`, `favorite`, `appcerts`, `deleted`). Every field value is its own record, stamped with a
  hybrid logical clock (`vault/Hlc.kt`: ms, counter, device id) and sealed with AES-256-GCM
  (`vault/FieldCrypto.kt`; the associated data binds item, field and timestamp, so records cannot be moved or
  replayed). Writes store only changed fields; replaced passwords and codes go to an append-only history.
  Deletion is a tombstone field. Merging two copies is per-field last-writer-wins with the losing password
  kept in history (`Vault.merge`): the CRDT the owner chose, ready for the sync server, which will only ever
  see sealed records. Item ids are random UUIDs; field names are visible to the server.
- **Storage** (`vault/VaultDb.kt`): one SQLite file in app-private storage; no backup or device transfer.
- **Key** (`vault/VaultKeys.kt`, `VaultSession.kt`, `VaultUnlock.kt`): a random 256-bit vault key, wrapped by an
  AES-256-GCM key in **StrongBox** that needs the fingerprint or screen-lock PIN for each use (BiometricPrompt
  CryptoObject), only while the phone is unlocked; no fallback to a non-StrongBox key. The unwrapped key stays
  in this process's memory until the vault locks: after 1/5/15/30/60 minutes without use (default 15, as
  Bitwarden) or when the screen turns off (default on). Same scheme as Bitwarden's biometric unlock and
  KeePassDX's advanced unlock. Removing the screen lock makes Android delete the wrapping key; the vault then
  cannot be opened and the app offers to erase it (recovery comes with the sync stage).

## Matching and spoofing

`match/Matching.kt`, `autofill/AutofillParse.kt`:
- Websites match on the registrable domain ("base domain", Bitwarden's default), from the Public Suffix List in
  Guava's `InternetDomainName`; IPs and hosts under no public suffix match exactly. A page address is believed
  only from browsers on `res/raw/privileged_apps.json`, checked by signing certificate. A page inside any other
  app's WebView counts as that app.
- Apps match by `androidapp://<package>` **and** a signing certificate the owner confirmed for that login
  (`appcerts`). A login that names the package without a confirmed certificate (e.g. imported) is offered only
  behind a "Check the app" screen showing the app and its certificate; confirming pins the certificate. If the
  pinned certificates all differ from the caller's, the login is not offered at all.
- Credential Manager passwords use `CallerVerifier` (same browser list; apps by package + certificate) and list
  only confirmed logins.

## Codes

`otp/`: TOTP (RFC 6238), HOTP (RFC 4226) and Steam, following Aegis (algorithms, otpauth:// parsing, Google
Authenticator transfer QRs) and Bitwarden (the field holds `otpauth://…`, `steam://…` or a bare secret; lenient
base32 and parameters, so imported codes give the codes Bitwarden gave). Codes are filled into fields marked
`one-time-code` / `2faAppOTPCode` / `smsOTPCode` (or named otp/2fa/mfa…), computed when the chip is tapped;
never copied to the clipboard by autofill. Counter-based codes move their counter when used. Adding: camera QR
(zxing-android-embedded, as OpenEUICC), a photo or screenshot (photo picker or Share → "Add code to
VibePass"; decoded at full, 1/2 and 1/4 size with both zxing binarizers, as Aegis and Proton Pass, so phone
photos of a screen or paper work), otpauth:// links, or typing the key.

## Autofill and Credential Manager

- `autofill/VibePassAutofillService`: field rules from Bitwarden's parser (`FieldParser.kt`) plus code fields;
  answers with InlineSuggestionUi v1 chips (the VibeOS keyboard's strip) or a dropdown. Locked: one "Unlock
  VibePass" chip. Always a "Search VibePass" entry: pick any login, which is then remembered for that app/site.
  Save: SaveInfo on password fields; same username → password updated (old one in history), else a new login.
  While locked the typed values wait in memory (`SaveLogins.hold`) until the unlock prompt, never in an Intent.
- `ui/AutofillActivity`: the authentication screens (unlock, check the app, fresh code, pick, save).
- Credential Manager (`provider/PasswordProvider.kt`, `ui/PasswordRequestActivity`): password entries next to
  "Security key (NFC)"; "VibePass" unlock action while locked; "Save the password in VibePass" for app saves.
  Passkeys: see "Passkeys".

## Passkeys

Owner 2026-12-23 ("1B"): passkeys live in the vault, not one StrongBox key each, so they sync later and
Bitwarden's passkeys can be imported; the vault key itself stays behind StrongBox and the fingerprint or PIN.
References: KeePassDX (`credentialprovider/passkey`: authenticator data, attestation, PRF), Bitwarden Android
(`CredentialProviderProcessorImpl`; its `Fido2Credential` fields), RFC 9964 (ML-DSA in COSE), WebAuthn L3.

- Storage (`vault/Passkey.kt`): one vault field per passkey (`passkey:<credentialId>`), so passkeys merge one
  by one in a sync; Bitwarden's fields plus the PRF secret. Private keys are PKCS#8 (ML-DSA: the 32-byte seed).
  A passkey joins the login for the same account and site, else a new login (`vault/SavePasskey.kt`); an edit
  never drops one, only Delete on the login screen (`Vault.removePasskey`).
- Authenticator (`webauthn/Authenticator.kt`): algorithm = the first of the site's `pubKeyCredParams` that
  VibePass makes: ML-DSA-44/65/87 (COSE -48/-49/-50, AKP keys, pure ML-DSA, Conscrypt) or ES256 (owner: "we
  should use PQC keys"). Flags UP, UV, BE, BS; counter 0; attestation "none"; AAGUID
  `217611df-7da0-431a-8720-2ae147108273` (VibePass's own); attachment "platform". Extensions: credProps,
  PRF (`HMAC-SHA-256(secret, SHA-256("WebAuthn PRF" ‖ 0 ‖ input))`, eval and evalByCredential),
  excludeCredentials (InvalidStateError).
- Credential Manager (`provider/PasskeyProvider.kt`, `ui/PasskeyRequestActivity`): a "VibePass" create entry
  next to "Security key (NFC)"; one entry per stored passkey for the site while unlocked, "Unlock" while locked.
  After the choice the request goes through the same caller checks as security keys
  (`provider/WebAuthnRequest.kt`: privileged browsers, Digital Asset Links for apps), then the fingerprint or
  PIN prompt every time ("Create a passkey for site" / "Sign in to site").
- Tested on macan 2026-12-23 in the Browser on webauthn.io: ES256 and ML-DSA-65 (`?regPubKeyAlgs=mldsa65`)
  registration and sign-in.
- The system sheet preselects the vault ("VibePass / Vault"): its create entry is "last used now", as Bitwarden's
  `CredentialProviderProcessorImpl` does (CredentialManager `DataConverter.toActiveEntry` picks the default
  provider's most recently used entry). On macan VibePass is the main provider (owner 2026-12-23, "1 yes").

## Bitwarden import

Owner 2026-12-23 ("2 yes", then "Add Argon2", "Test export first"): Settings → Import from Bitwarden → choose the
export → file password if it has one → what it holds → Import → offer to delete the file.
References: Bitwarden sdk-internal (`bitwarden-exporters` json.rs / encrypted_json.rs, `bitwarden-crypto` kdf.rs /
pin_key.rs, `bitwarden-fido` string_to_guid_bytes), Bitwarden clients importers (bitwarden-json, -csv,
-password-protected, password-protected-kdf-config.ts), KeePassXC `BitwardenReader.cpp`.

- Files (`importer/BitwardenImport.kt`): .json (plain), .json password protected, .csv. "Account restricted"
  exports are encrypted with the Bitwarden account key, which only Bitwarden has: VibePass says so and asks for a
  password-protected export instead.
- Password protected (`importer/BitwardenCrypto.kt`): PBKDF2-SHA256 or Argon2id (the account's KDF), HKDF-Expand
  "enc"/"mac", EncString type 2 (AES-256-CBC + HMAC-SHA256, MAC checked first); the password is checked against
  `encKeyValidation_DO_NOT_EDIT` first. KDF parameters outside Bitwarden's own import bounds are refused before
  anything is derived; Argon2's memory must fit the heap. Argon2id is Bouncy Castle's
  (`third_party/bouncycastle-argon2`: five unchanged files of 1.77 on top of AOSP's Bouncy Castle 1.77).
- Mapping: logins only (secure notes, cards, identities, SSH keys and the trash are counted, not imported); name,
  username, password, code (otpauth, steam, bare key), websites, apps (androidapp://, confirmed once on first fill),
  notes, custom fields as "name: value" lines in the notes (Bitwarden's own importers do this), favourite, password
  history, created and changed dates, ES256 passkeys (counter kept, no PRF secret: Bitwarden has none).
- Vault (`Vault.import`): item id = "bitwarden-" + Bitwarden's id (.csv: a hash of name, username and websites),
  every field stamped with the item's Bitwarden revision date and kept only where it is newer than what VibePass
  has, the same rule as sync. Importing again updates logins changed in Bitwarden, keeps changes made in VibePass
  after the export, keeps deleted logins deleted, and adds nothing twice.
- Tested on macan 2026-12-23 with a made-up export (PBKDF2 600 000, Bitwarden's default; opened in about 3 s) and
  KeePassXC's Argon2id sample (64 MiB; about 3 s): wrong password refused, logins, codes (TOTP and Steam), history,
  app links, custom fields, passkey, skipped items, file deleted.

## Sync

Owner 2026-12-22/23: the vault is the same on every phone through our own server at home
(`https://vault.lan.stavros.fi`, `services/vibepass-sync`, reached at home or over the VPN). The server only stores
sealed records and slots (protocol: `services/vibepass-sync/PROTOCOL.md`); phones sign in with a P-256 key in
StrongBox, and the four YubiKeys bring a new or replaced phone in (no printed recovery codes).
References: Bitwarden `RotateableKeySet` and PRF unlock, python-fido2 `HmacSecretExtension`, yubikit-android,
CTAP 2.1 §12.5, WebAuthn L3 §10.1.4.

- Settings → Sync (`ui/SyncScreens.kt`): Set up sync (first phone, the setup code from the server's log), Join with a
  YubiKey (any other phone), the phones and keys (tap one to rename or remove it; owner 2026-12-23 "give me an
  option to rename the YubiKeys"), Add a YubiKey (named first), Sync now, Turn off sync on this phone. Flows that
  touch keys ask for the fingerprint or PIN first; renaming asks only if this phone's session has ended.
- When: while the vault is unlocked (the vault key is only in memory then): on unlock, 3 s after a change, every
  5 minutes. A locked vault does not sync.
- Keys (`sync/SyncKeys.kt`): the sign-in key and U_c (seals this phone's slot private key) in StrongBox, usable for
  60 s after the fingerprint or PIN, only while the phone is unlocked; the vault unlock counts. X-Wing through
  `android.crypto.hpke.Hpke` (`sync/SyncKeys.kt` `AndroidSlotKem`).
- YubiKeys (`sync/SyncKeyTasks.kt`): the NFC tap screen runs VibePass's own key tasks (`KeyTasks`,
  `ACTION_KEY_TASK`, not exported). Adding a key = registration with PRF (`hmac-secret`), then a sign-in that reads
  the slot's PRF output; a key without hmac-secret is refused. `FidoEngine` maps WebAuthn PRF to CTAP
  hmac-secret for websites too. The PRF output never leaves the phone.
- Vault key changes: joining stores the vault under the shared key; removing a phone or key replaces the vault key
  (every record sealed again, slots reissued); a phone whose key was replaced elsewhere takes the new one from its
  own slot. Each asks for the fingerprint or PIN, and `VaultSession.replaceKey` stores the new wrapped key and the
  resealed records in one transaction.
- Local state (`vault/VaultDb.kt` version 2): `outbox` (what to upload), meta `sync_*` (server, credential, epoch,
  seq, last sync, set-up not finished). A set-up stopped after the server registered the phone finishes on the next
  sync (`SyncClient.finishSetUp`).
- Tests: `tests/src/org/vibeos/vibepass/SyncTests.kt` runs the whole life of a synced vault against the real server
  binary (three phones, a YubiKey with a PIN, conflicts, removal and two key replacements).

## Layout

| Path | What |
|---|---|
| `src/org/vibeos/vibepass/` | `vault/` (records, crypto, StrongBox key, session), `otp/`, `match/`, `gen/` (generator), `autofill/`, `cbor/`, `ctap/` (CTAP2, PIN/UV auth, U2F), `nfc/` (ISO 7816 framing over `IsoDep`), `webauthn/`, `core/FidoEngine.kt`, `sync/` (crypto, server API, engine, StrongBox keys, YubiKey tasks, `SyncManager`), `provider/` (`VibePassCredentialService`, `CallerVerifier`, `PasswordProvider`), `ui/` |
| `res/` | strings, `raw/privileged_apps.json` (browser allowlist), `raw/eff_large_wordlist.txt` (EFF, CC BY 3.0 US, via Bitwarden's sdk wordlist.rs), `xml/provider.xml`, `xml/autofill_service.xml`, icons (`VibeIcons.Key`) |
| `overlay/framework-res/` | static RRO `org.vibeos.overlay.vibepass.android` (priority 955): default enabled + primary provider, Work Profile retention |
| `sysconfig-org.vibeos.vibepass.xml` | not stopped at first boot, so the providers answer before the app is first opened |
| `vibepass.mk` | included from `config/common.mk`: every VibeOS product ships VibePass |
| `tests/` | `run.sh`: 96 unit tests on the host JVM (protocol, engine, caller verifier; codes against RFC 4226/6238 and Bitwarden's vectors; vault records, tamper and merge; matching and spoofing; generator; field rules); `upgrade/`: SettingsProvider default-provider and rename tests |
| `robotests/` | v5 screen screenshots and taps (`VibePassRoboTests`) |

## Screens (v5)

- **App** (`ui/MainActivity`, `ui/VaultScreens.kt`; launcher icon, also the provider and autofill
  `settingsActivity`): set up / locked, then Logins (search, add), Codes (live, tap to copy), Generator; a
  login's screen (copy, reveal, code, websites and apps, notes, password history, delete with a second tap);
  add / edit (generator, QR scan); Settings (autofill service, Passwords & passkeys, lock timeout, lock on
  screen off, NFC). `FLAG_SECURE`; copies are flagged sensitive (`ClipDescription.EXTRA_IS_SENSITIVE`).
- **Security key request** (`ui/NfcRequestActivity`, `SecurityKeyRequestScreen`): started only by the
  provider's PendingIntents. Verifies the caller, waits for a tap in reader mode, runs `FidoEngine`, and
  returns the WebAuthn JSON. The PIN entry and the account choice are part of the screen (stavfido2 used
  Material dialogs); everything is one `FLAG_SECURE` window. Close / back while a question is open answers
  it with "cancelled", which the engine turns into `FidoError.Cancelled`.

## Caller verification (anti-spoofing)

`provider/CallerVerifier.kt`: a browser's origin is trusted only for packages in `res/raw/privileged_apps.json`
(Google's GPM allowlist plus `org.vibeos.browser` with its release certificate SHA-256, which `./vos test`
keeps equal to `prebuilts/browser.txt`), matched by signing certificate. Native apps must be linked to the
relying party by Digital Asset Links (`android:apk-key-hash`, fetched directly from
`https://<rpId>/.well-known/assetlinks.json`), as the AOSP `AutofillService` "Web security" notes ask.

## Build, signing, permissions

- `VibePass` → `/product/app/VibePass/VibePass.apk`; not privileged, not platform-signed (testkey, then VibeOS
  `releasekey` at `vos release sign`), `sdk_version: "current"`, min SDK 35. Links `VibeDesignSystem` (Apache-2.0)
  and AOSP prebuilts (androidx.credentials, activity-compose, core-ktx, kotlinx.coroutines). No Material or AppCompat.
- Also links `androidx.autofill`, Guava (Public Suffix List), zxing-core and zxing-android-embedded.
- Permissions: `NFC`, `INTERNET` (Digital Asset Links only), `USE_BIOMETRIC`, `CAMERA` (QR), `QUERY_ALL_PACKAGES`
  (the signing certificate of the app being filled); no SELinux changes (`untrusted_app`).
- GPL corresponding source: listed in `tools/release/gpl-sources.txt` and carries Soong `license` metadata.

## Default provider and the rename on upgrade

- First boot / new users: SettingsProvider v216 / v219 read `config_enabledCredentialProviderService` and
  `config_primaryCredentialProviderService`. On VibeOS phones Bitwarden's RRO (priority 956) wins: Passwords is
  primary, VibePass enabled next to it.
- OTA from older releases: the gated (`ro.vibeos.credman.default_upgrade=true`) one-time steps v1..v3 in
  `CredentialServiceDefaultUpgrade` (frameworks/base patches 0048, 0051, 0093), which still recognise the old
  stavfido2 component as the previous default.
- **Rename** (frameworks/base patch 0197, `renameLegacyProvider` / `maybeRenameLegacyCredentialProviderLocked`):
  after v1..v3, on every boot, `org.stavkey.fido2/org.stavkey.fido2.provider.StavCredentialService` in
  `credential_service` and `credential_service_primary` becomes
  `org.vibeos.vibepass/org.vibeos.vibepass.provider.VibePassCredentialService` in place; other entries are kept,
  VibePass is never listed twice, and a value without the old name is not written. Idempotent, so no marker. The
  old package no longer exists on the phone, so it cannot come back. A user who had turned stavfido2 off stays off.
- stavfido2 kept no data of its own (credentials live on the key), so nothing else needs moving.

## Tests

```sh
./vendor/vibeos/vos test                                    # includes tools/vblobs/tests/test_vibepass.py
./vendor/vibeos/vos shell sh -c vendor/vibeos/apps/VibePass/tests/run.sh           # unit, passkey/import, sync (+ server)
./vendor/vibeos/vos shell sh -c vendor/vibeos/apps/VibePass/tests/upgrade/run.sh   # upgrade + rename tests
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug ./vos build VibePassRoboTests
./vendor/vibeos/vos shell sh -c vendor/vibeos/apps/VibePass/robotests/run.sh       # screens
```

## On-phone checks (after the release)

```sh
adb shell dumpsys package org.vibeos.vibepass | grep -E "codePath=|versionName=|stopped=|NFC: granted"
#   codePath=/product/app/VibePass  versionName=0.6.1  stopped=false
adb shell pm list packages org.stavkey.fido2              # nothing: the old package is gone
adb shell cmd overlay list android | grep vibepass        # [x] org.vibeos.overlay.vibepass.android
adb shell settings get secure credential_service          # ...Bitwarden...:org.vibeos.vibepass/...VibePassCredentialService
adb shell settings get secure credential_service_primary  # unchanged (Bitwarden)
adb logcat -d | grep "renaming stavfido2 to VibePass"     # once per user, first boot after the OTA
```

Then Settings > Passwords & passkeys shows VibePass under Additional services (its settings screen opens from
there), and a passkey sign-in on webauthn.io offers "Security key (NFC)": hold the key, PIN if asked, done.

Vault (stage 1), with the owner: open VibePass from the launcher → Set up (fingerprint) → add a login with a code;
Codes tab counts down. Settings → Autofill → choose VibePass; in the Browser, a site's sign-in shows the login as
a keyboard chip; a site's 2-step page offers "Code"; typing a new login offers to save it. An app login first
shows "Check the app". Switch autofill back to Bitwarden afterwards if the owner wants it until the import.

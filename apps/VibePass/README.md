<!-- SPDX-License-Identifier: GPL-3.0-only -->
# VibePass — Credential Manager provider for security keys over NFC

VibePass (`org.vibeos.vibepass`, **GPL-3.0-only**) lets browsers and apps use a FIDO2 / CTAP1 (U2F)
security key over NFC through Android's Credential Manager, without Google Play Services. AOSP has no
FIDO client of its own (`packages/modules/Nfc` only exposes `IsoDep`), so VibePass speaks CTAP itself.

It was **stavfido2** (`org.stavkey.fido2`, github.com/sfilargi/stavfido2 @
`418d68d277f5acce568db55b43f68aa81d1a3100`, 0.1.2), built from that pin plus two VibeOS patches. On
2026-12-23 (owner: "Rename stavfido2 to vibepass and fold it into vibeos", "Rename everything",
"V5 screens") it was imported here with both patches folded in, renamed, and given v5 screens. The
upstream repository is unchanged. DESIGN.md keeps stavfido2's design record (decisions, CTAP / WebAuthn
mapping, review rounds); `ref/` lists the reference sources (`ref/fetch.sh` downloads them, gitignored).

Next, per the owner: VibePass becomes VibeOS's password manager (vault, autofill, phone passkeys in
StrongBox, own sync server) and replaces Bitwarden. Not started.

## Layout

| Path | What |
|---|---|
| `src/org/vibeos/vibepass/` | `cbor/`, `ctap/` (CTAP2, PIN/UV auth, U2F), `nfc/` (ISO 7816 framing over `IsoDep`), `webauthn/`, `core/FidoEngine.kt`, `provider/` (`VibePassCredentialService`, `CallerVerifier`), `ui/` |
| `res/` | strings, `raw/privileged_apps.json` (browser allowlist), `xml/provider.xml`, icons (`VibeIcons.Key`) |
| `overlay/framework-res/` | static RRO `org.vibeos.overlay.vibepass.android` (priority 955): default enabled + primary provider, Work Profile retention |
| `sysconfig-org.vibeos.vibepass.xml` | not stopped at first boot (no launcher icon to open first) |
| `vibepass.mk` | included from `config/common.mk`: every VibeOS product ships VibePass |
| `tests/` | `run.sh`: the 67 protocol / engine / caller-verifier unit tests on the host JVM; `upgrade/`: SettingsProvider default-provider and rename tests |
| `robotests/` | v5 screen screenshots and taps (`VibePassRoboTests`) |

## Screens (v5)

- **Settings** (`ui/MainActivity`, `VibePassSettingsScreen`): no launcher icon; opened from Settings >
  Passwords & passkeys through `android:settingsActivity` in `res/xml/provider.xml`. Shows what VibePass
  does, the NFC state (row opens NFC settings) and a row to the system provider settings
  (`CredentialManager.createSettingsPendingIntent`).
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
- Permissions: `NFC` and `INTERNET` (Digital Asset Links only); no SELinux changes (`untrusted_app`).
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
./vendor/vibeos/vos shell sh -c vendor/vibeos/apps/VibePass/tests/run.sh           # 67 unit tests
./vendor/vibeos/vos shell sh -c vendor/vibeos/apps/VibePass/tests/upgrade/run.sh   # upgrade + rename tests
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug ./vos build VibePassRoboTests
./vendor/vibeos/vos shell sh -c vendor/vibeos/apps/VibePass/robotests/run.sh       # screens
```

## On-phone checks (after the release)

```sh
adb shell dumpsys package org.vibeos.vibepass | grep -E "codePath=|versionName=|stopped=|NFC: granted"
#   codePath=/product/app/VibePass  versionName=0.2.0  stopped=false
adb shell pm list packages org.stavkey.fido2              # nothing: the old package is gone
adb shell cmd overlay list android | grep vibepass        # [x] org.vibeos.overlay.vibepass.android
adb shell settings get secure credential_service          # ...Bitwarden...:org.vibeos.vibepass/...VibePassCredentialService
adb shell settings get secure credential_service_primary  # unchanged (Bitwarden)
adb logcat -d | grep "renaming stavfido2 to VibePass"     # once per user, first boot after the OTA
```

Then Settings > Passwords & passkeys shows VibePass under Additional services (its settings screen opens from
there), and a passkey sign-in on webauthn.io offers "Security key (NFC)": hold the key, PIN if asked, done.

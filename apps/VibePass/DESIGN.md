<!-- SPDX-License-Identifier: GPL-3.0-only -->
# VibePass design notes (from stavfido2)

The design record of stavfido2 (github.com/sfilargi/stavfido2 @ 418d68d, README sections
"Decisions" to "Cannot be closed without hardware", 2026-12-05), kept unchanged when the app was
folded into VibeOS as VibePass on 2026-12-23. It is history: names in it are the old ones
(`stavfido2`, `org.stavkey.fido2`, `StavCredentialService`) and paths are the old Gradle layout.

| Then | Now |
|---|---|
| `org.stavkey.fido2`, label stavfido2 | `org.vibeos.vibepass`, label VibePass |
| `provider/StavCredentialService.kt` | `provider/VibePassCredentialService.kt` |
| `app/src/main/java/org/stavkey/fido2/` | `src/org/vibeos/vibepass/` |
| `app/src/test/java/org/stavkey/fido2/` | `tests/src/org/vibeos/vibepass/` |
| `app/src/main/res/` | `res/` |
| Gradle / Docker build, StavStore release key | Soong in the VibeOS tree, VibeOS releasekey, updated with the OS |
| PIN and account dialogs (Material) | inline v5 screens (README.md, "Screens") |

## Decisions
| Date | Topic | Decision | Basis |
|---|---|---|---|
| 2026-12-05 | Brave | **Out of scope.** Stock Brave refuses every WebAuthn request without GMS before any provider is asked. | Chromium `components/webauthn/android/.../AuthenticatorImpl.java` L374–380 (`hasCredentialBackend()` → `GmsCoreUtils.isWebauthnSupported()`), commit `8600bbbe`; Brave issue https://github.com/brave/brave-browser/issues/45415 (open, 2026-12-05); brave-core PR #40042 closed unmerged 2026-10-23. User choice 2026-12-05. |
| 2026-12-05 | Target browsers | Vanadium (GrapheneOS) on Android 15+, Firefox, native apps. | Vanadium patches `0222`, `0245` (Android ≥ 15 only, `isGmsIndependentCredManVersion()`), `0252` (`ref/src/vanadium/patches/`). Firefox: behaviour not in `ref/` — checked in phase 4. |
| 2026-12-05 | License | GPL-3.0-only (SPDX `GPL-3.0-only` in every source file; the user said "GPL-3.0", read as "only" — *own reading, user to confirm*, review round 1 L1). Code may be copied from MIT / BSD / Apache-2.0 / GPL-3.0 / EUPL-1.2 sources; Vanadium (GPL-2.0-only) and Keyguard (not open source) are read-only. | User 2026-12-05; `ref/SOURCES.md`. |
| 2026-12-05 | Transport | NFC only (no USB, no BLE, no hybrid). | User request. |
| 2026-12-05 | Platform | `minSdk 34` (provider API, `androidx.credentials.provider.CredentialProviderService` is `@RequiresApi(34)`), `compileSdk`/`targetSdk 37`. On Android 14 Vanadium does not reach providers (patch 0245); Firefox / native apps may. | https://developer.android.com/reference/androidx/credentials/provider/CredentialProviderService (2026-12-05) |
| 2026-12-05 | Origin trust | Browser origin accepted only through `CallingAppInfo.getOrigin(allowlist)` with the bundled Google privileged-apps list. A caller that sets an origin but is not on the list is refused. Authnkey trusts any caller holding `CREDENTIAL_MANAGER_SET_ORIGIN` (a normal-protection permission) — not adopted. | androidx `CallingAppInfo.kt` L252–277; `ref/src/authnkey/README.md` L34–40. |
| 2026-12-05 | Native apps | Origin `android:apk-key-hash:<b64url SHA-256(signing cert)>`; Digital Asset Links verified (`https://<rpId>/.well-known/assetlinks.json`, relation `delegate_permission/common.get_login_creds` or `handle_all_urls`, package + SHA-256 fingerprint) before talking to the key. Needs `INTERNET`. | microG `RequestHandling.kt` L106–133, 185–192, 212–231 (`ref/src/microg-gmscore`); https://developer.android.com/identity/sign-in/credential-provider |
| 2026-12-05 | Code base | Own implementation; Authnkey (MIT) used as primary reference, python-fido2 / yubikit for NFC framing and PIN protocol 2. Copied / adapted code listed in `ref/SOURCES.md` → "Copied code". | User: "build my own"; licence table. |
| 2026-12-05 | Application ID | `org.stavkey.fido2`; published under it on StavStore 2026-12-05 (user asked for the upload). | Own choice. A later change = a new app in StavStore and on the phone (uninstall old, re-enable the provider). |
| 2026-12-05 | Release signing | Own key, not stavmail's: `stavfido2-release.keystore`, PKCS12, RSA 4096, alias `stavfido2`, validity 10000 days, DN `CN=stavfido2, O=stavkey`; certificate SHA-256 `cdcd125e0223acff86f8d93c40c88e84ab21917ad1b946bbeee0639e5193f723`. APK Signature Scheme v2 (minSdk 34, so no v1). | Same scheme as stavmail `docker/android/release` (own keystore per app, PKCS12 RSA 4096, password file, OpenBao backup — stavmail `docs/secrets-openbao.md`). Separate key: a leak of one app's key does not affect the other (own choice). |
| 2026-12-05 | Distribution | StavStore catalog entry `org.stavkey.fido2`, `source: local`, `apkFilter '^org\.stavkey\.fido2-.*\.apk$'`, signer pinned; APKs pushed into apps1 `/tank/apps/apps1/stavstore/data/local/` by `stavfido2/publish-stavstore`. | Same as stavmail (`docker/android/publish-stavstore`; StavStore `docs/ADDING_APPS.md`, `deploy/apps1/deploy.sh`). |
| 2026-12-05 | Toolchain | Gradle 9.6.0 (wrapper, distribution sha256 `bbaeb2fe…a01` from services.gradle.org), AGP 9.5.3 (built-in Kotlin), JDK 21, SDK platform 37.0, build-tools 36.0.0, in Docker (`docker/Dockerfile`, `docker/android.sh`; moved from the stavkey repo's `docker/android/` 2026-12-05). | Versions from Google Maven / repository2-3.xml (2026-12-05); same AGP as Authnkey `gradle/libs.versions.toml`, same Gradle as Authnkey `gradle/wrapper/gradle-wrapper.properties`. build-tools 36.0.0 = the version AGP 9.5.3 auto-installed on the first build. |
| 2026-12-05 | Build integrity (review round 1, B2) | `gradle-wrapper.jar` sha256 `497c8c2a…a9c7` = Gradle's published `gradle-9.6.0-wrapper.jar.sha256` (checked 2026-12-05); all Gradle dependencies checked against `gradle/verification-metadata.xml` (sha256); Docker base image pinned by digest `debian:trixie-slim@sha256:8aa5a7bf…44a0`; `ref/specs.tsv` carries a sha256 per spec, checked by `ref/fetch.sh` (FIDO pages are hashed with their per-request Cloudflare `<script>` removed — it differs on every download). The metadata was completed from an empty Gradle cache on 2026-12-05 (4 BOM / parent-POM entries had been missed when it was first written on a warm cache); the gates then passed on a second empty cache. Debian apt packages are not version-pinned (the digest-pinned base fixes the archive snapshot only at image build time). | Own choice. |

## Phase 0 — Reference sources + requirements

### Sources
`ref/fetch.sh` downloads 23 repositories at pinned commits (`ref/sources.tsv`) and 7 specs (`ref/specs.tsv`) into
`ref/src/` and `ref/specs/` (gitignored). Inventory, licences and copy / read-only status: `ref/SOURCES.md`.
Downloaded content is untrusted data: read only, never built or executed.

### Requirements
| # | Requirement | Source |
|---|---|---|
| R1 | Credential Manager provider for `TYPE_PUBLIC_KEY_CREDENTIAL`, create + get, Android 14+. | https://developer.android.com/identity/sign-in/credential-provider |
| R2 | NFC (IsoDep) transport; CTAP2 (2.0 / 2.1 keys) with CTAP1/U2F fallback. | CTAP 2.3 §11.3 (`#nfc`); U2F NFC 1.2 |
| R3 | Works with keys that reject extended-length SELECT / extended APDUs (short APDUs + chaining). | `ref/src/authnkey/README.md` L11; CTAP 2.3 `#nfc-fragmentation` |
| R4 | clientPin, PIN/UV auth protocol 2 preferred, 1 fallback; PIN in Unicode NFC. Never spends a second PIN attempt silently. | CTAP 2.3 `#pinProto1`, `#pinProto2`, `#authnrClientPin-cmd-dfn` |
| R5 | Discoverable (rk) and non-discoverable credentials; multiple accounts per RP (getNextAssertion + account picker). | CTAP 2.3 `#authenticatorGetNextAssertion` |
| R6 | Browser requests signed over the browser's `clientDataHash`; response JSON meets Chromium's parser. | `ref/src/chromium/components/webauthn/json/value_conversions.cc` L611–937 |
| R7 | Origin / caller checks per "Decisions" (allowlist, DAL). | see Decisions |
| R8 | No Google Play Services, no proprietary dependencies; no network access except DAL fetches. | User request |

## Phase 1 — Architecture

### Request path
```
Vanadium / Firefox / app
  └─ CredentialManager.createCredential / getCredential
       └─ Android credential selector  ── user picks "Security key (NFC)"
            └─ StavCredentialService.onBegin{Create,Get}CredentialRequest  → CreateEntry / PublicKeyCredentialEntry
                 └─ PendingIntent → NfcRequestActivity
                      ├─ CallerVerifier: origin (allowlist) or apk-key-hash + Digital Asset Links
                      ├─ WebAuthnRequest: parse requestJson, clientDataHash (browser) or own clientDataJSON
                      ├─ reader mode → tag → NfcTransport (IsoDep) → CtapClient (CTAP2 / U2F)
                      │     └─ PinUvAuth (protocol 2/1) when UV needed / PIN required
                      └─ ResponseJson → PendingIntentHandler.set{Create,Get}CredentialResponse → finish()
```

### Modules (`app/src/main/java/org/stavkey/fido2/`)
| Package | Content | Reference |
|---|---|---|
| `cbor` | Canonical CBOR encoder / decoder (CTAP2 canonical form: shortest ints, definite lengths, sorted map keys). | CTAP 2.3 `#ctap2-canonical-cbor-encoding-form` |
| `nfc` | `NfcTransport`: SELECT, NFCCTAP_MSG, short / extended / chained APDUs, `61xx` GET RESPONSE, `9100` NFCCTAP_GETRESPONSE polling. | see "NFC framing" |
| `ctap` | `CtapClient` (getInfo, makeCredential, getAssertion, getNextAssertion), `PinUvAuth` (protocols 1/2), `U2fClient` (CTAP1 register / authenticate + WebAuthn mapping), `CtapError`. | CTAP 2.3 §6, §10; python-fido2 `ctap2/pin.py`, `ctap1.py` |
| `webauthn` | Request JSON parsing, option mapping, response JSON (W3C `RegistrationResponseJSON` / `AuthenticationResponseJSON`), COSE → SPKI. | WebAuthn L3; Chromium `value_conversions.cc` |
| `provider` | `StavCredentialService`, `CallerVerifier`, `AssetLinks`, allowlist (`res/raw/privileged_apps.json`). | androidx `credentials/provider`; microG `RequestHandling.kt` |
| `ui` | `NfcRequestActivity` (tap prompt, PIN entry, account picker, errors), `MainActivity` (status, open provider settings). | Authnkey `CredentialProviderActivity.kt` |

### NFC framing (CTAP 2.3 §11.3, `ref/specs/ctap-2.3-ps-20260226.html`)
- SELECT `00 A4 04 00 08 A0 00 00 06 47 2F 00 01 00` (short, Le = 00, as Authnkey `NfcTransport.kt` L206–211 —
  keys without extended-length SELECT, R3). Reply data `U2F_V2` → try getInfo, CTAP1 if it fails; `FIDO_2_0` →
  CTAP2 only (`#nfc-applet-selection`; microG `CtapNfcConnection.kt` L90–109).
- NFCCTAP_MSG `80 10 80 00`: P1 = 0x80 announces NFCCTAP_GETRESPONSE support (`#nfc-ctap-msg`). If the key answers
  `6A86` / `6B00` to P1 = 0x80, the command is resent once with P1 = 0x00 *(own robustness choice; the spec
  requires keys to accept it)*.
- Command length: ≤ 255 bytes → short APDU, Le = 00. Longer → extended APDU (`00 HH LL`, Le = `00 00`) only if
  `IsoDep.isExtendedLengthApduSupported()` and `getMaxTransceiveLength()` fits; otherwise ISO 7816 command chaining:
  255-byte chunks, CLA `0x90` on all but the last frame; Le only on the last frame (`#nfc-fragmentation` example
  `90 10 00 00 F0 <data>`; python-fido2 `pcsc.py` L154–157; yubikit `CommandChainingProcessor`; review round 1, m2).
- Response: SW `61xx` → GET RESPONSE `00 C0 00 00 xx` (`61 00` → Le 00, fixes microG `> 0x6100` bug); SW `9100` →
  status byte (1 = processing, 2 = UP needed → UI shows "Touch the security key"), poll `80 11 00 00` every 50 ms
  (*own choice*, spec: "within 100ms", §11.3.7.2; yubikit `Ctap2Session.java` L1808–1826; python-fido2 `pcsc.py`
  L205–216), at most 1200 polls = 60 s (*own choice*). Cancel button → next poll is `80 11 11 00` (cancel, §11.3.7.2).
  Total response capped at 64 KiB (*own choice*).
- `IsoDep.timeout = 5000 ms` (Authnkey L232, microG L85). Reader-mode presence check 1000 ms (*own choice*). `TagLostException` → "tap again" and the whole operation
  restarts (the key loses its PIN token on power loss).

### CTAP / WebAuthn mapping
- **Create:** `residentKey` required → rk = true (key without `rk` → NotSupported); preferred → rk = key's
  `options.rk`; discouraged → false; absent → `requireResidentKey` true → required, else discouraged (WebAuthn L3
  §5.4.4; Authnkey `CredentialProviderActivity.kt` L59–73 treats absent as preferred — not adopted).
  `excludeCredentials` → checked by pre-flight (below), the makeCredential itself carries no excludeList; a hit →
  `CreatePublicKeyCredentialDomException(InvalidStateError)` (Chromium `CredManHelper.java` L75–77, 167–171). `credentialProtectionPolicy` / `enforceCredentialProtectionPolicy` (Chromium
  names, `value_conversions.cc` L418–420) → CTAP `credProtect` when the key lists it; enforced but unsupported →
  NotAllowed. `credProps` → `clientExtensionResults.credProps.rk`. Attestation `none` / absent → attestation
  statement replaced by `fmt: "none"`, `attStmt: {}` (AAGUID kept, as Chromium `EraseAttestationStatement(kInclude)`,
  `device/fido/attestation_object.cc` L93–97); `direct` / `indirect` / `enterprise` → passed through (no enterprise
  attestation request).
- **Pre-flight** (exclude list on create; allow list with more than one entry on get): getAssertion with `up = false`
  over a zero clientDataHash, in chunks of `maxCredentialCountInList` (1 when the key does not report it) that also
  fit `maxMsgSize` (1024 when not reported, §8 "MUST NOT send messages larger than 1024 bytes"); `REQUEST_TOO_LARGE`
  → smaller chunk. In PIN mode it runs after the token is obtained (permissions `mc|ga` for create with an exclude
  list, `ga` for get) and carries `pinUvAuthParam`, so credProtect level-3 credentials are found (§6.1.1, §6.2.1,
  §6.2.2; python-fido2 `client/__init__.py` L575–612, L784–812; review round 1, M1 / M2). The real getAssertion then
  sends only the found descriptor.
- **Get:** `numberOfCredentials > 1` → getNextAssertion loop + account picker. `NO_CREDENTIALS` →
  `GetPublicKeyCredentialDomException(NotAllowedError)`, not `NoCredentialException`: Chromium treats
  `TYPE_NO_CREDENTIAL` as "fall back to Play Services" (`CredManHelper.java` L551–575; review round 1, D3 / F7).
  `appid` extension: honoured only for a browser that passes `clientDataHash` (Chromium validates the AppID first,
  `Fido2CredentialRequest.java` L656–661); dropped for native apps and hash-less browsers (review round 1, F2). Used
  on the U2F path and as a U2F fallback after a CTAP2 `NO_CREDENTIALS`; output `appid: true` / `false` (WebAuthn L3
  `#sctn-appid-extension`).
- **UV / PIN:** `userVerification` required → PIN token (or built-in UV option `uv` when the key has no clientPin but
  `options.uv` = true) or NotAllowed; preferred → PIN token if `clientPin` is set; discouraged → no PIN unless the key
  answers `PUAT_REQUIRED` (0x36). Token via subcommand 0x09 with permissions `mc` (0x01) / `ga` (0x02) + rpId when
  getInfo `options.pinUvAuthToken` = true, else 0x05 (python-fido2 `ctap2/pin.py` L307–314). Errors: `PIN_INVALID`
  → ask again showing retries; `PIN_AUTH_BLOCKED` → "remove and re-tap the key"; `PIN_BLOCKED` → stop. getInfo
  `forcePINChange` (0x0C) or `PIN_POLICY_VIOLATION` from 0x09 → NotAllowed "PIN change required" without prompting
  (§6.4, §6.5.5.7.2; review round 1, m1). A PIN not yet accepted by the key is never resent after a lost tag: the
  next tap re-reads the retry counter and asks again if an attempt was spent (review round 1, T1).
- **U2F fallback** (key without CTAP2): create only with ES256 in `pubKeyCredParams`, rk not required, UV not required;
  attestationObject `fido-u2f` built per CTAP 2.3 §10.2; get only with non-empty allowCredentials, authData per
  §10.3 (python-fido2 `webauthn.py` L320–341, `ctap2/base.py` L199–218). Exclude list: check-only (P1 = 07) per
  handle; `6985` → excluded, after a dummy registration (zero challenge, appid SHA-256("dummy"), §10.2; review
  round 1, m3). `6985` on register / authenticate → up to 20 retries × 100 ms (*own choice*).
- **Response JSON** (Chromium `value_conversions.cc` L611–937): base64url without padding; registration
  `{id, rawId, type, authenticatorAttachment: "cross-platform", response: {clientDataJSON?, attestationObject,
  authenticatorData, publicKey, publicKeyAlgorithm, transports}, clientExtensionResults: {}}`; `transports` =
  `"nfc"` plus the key's getInfo transports (0x09), e.g. `["nfc","usb"]`; `publicKey`
  (SPKI DER) mandatory for ES256 / EdDSA, computed from the COSE key (RS256 via `KeyFactory`; other algorithms
  omitted); `authenticatorData` = authData bytes from the key. Assertion `{id, rawId, type,
  authenticatorAttachment, response: {clientDataJSON?, authenticatorData, signature, userHandle?},
  clientExtensionResults}`; `userHandle` omitted when absent (JSON `null` is rejected, L75–90). For browsers
  `clientDataJSON` is omitted (Chromium substitutes its own, `CredManHelper.java` L227–229, 707–709); for native apps
  our own clientDataJSON is returned.

### Native-app clientDataJSON
`{"type":"webauthn.create"|"webauthn.get","challenge":<b64url>,"origin":"android:apk-key-hash:<b64url>","crossOrigin":false,"androidPackageName":<pkg>}`
(microG `RequestHandling.kt` L212–220; Android docs "credential-provider" → "Handle passkey creation").
Digital Asset Links fetch: HTTPS only, no redirects, 10 s connect / read timeout, 512 KiB cap (*own choices*).

### Browser without clientDataHash
A privileged browser that passes no `clientDataHash` (possibly Firefox — not in `ref/`, phase 4) gets our own
clientDataJSON `{"type","challenge","origin":<browser-supplied origin>,"crossOrigin":false}`, returned in the
response. In that case stavfido2 is the WebAuthn client and checks the rpId: equal to the origin's host or a parent
domain of it with at least one dot, else SecurityError (WebAuthn L3 §5.1.3 step 8 / §5.1.4.1 step 7; review round 1,
F1). *Own simplification:* no public-suffix list. With a hash (Chromium / Vanadium) the browser has done that check
and no rpId check is made here (a strict one would break related-origin requests).

## Phase 2 — Implementation

### Result (2026-12-05)
- Kotlin app per the phase-1 design, ~2 000 lines main + ~1 000 lines tests (`app/src/`). No code copied
  verbatim from the references; constants (FIDO AID, APDU headers) come from the specs; python-fido2 test vectors are
  copied into the tests (`ref/SOURCES.md` → "Copied code").
- PIN-protected keys (user request 2026-12-05: "make sure we support nfc with keys that have pins"): PIN asked when
  the key has a PIN and the site wants UV (required / preferred), or when the key demands it (`PUAT_REQUIRED`, e.g.
  discoverable credential on a key with a PIN). PIN dialog shows remaining attempts, "wrong PIN", and "too short"
  (checked against getInfo `minPINLength` before a retry is spent). The PIN stays in memory for that one request
  across taps (tag lost → tap again without re-typing, only once the key has accepted it) and is dropped when wrong. Three wrong PINs in a row → "take
  the key away and tap again" (power cycle). Protocol 2 preferred, protocol 1 fallback; subcommand 0x09 with
  `mc` / `ga` permissions + rpId when the key supports it, else 0x05.
- Gates (2026-12-05, after review round 1, `docker/android.sh ./gradlew --no-daemon test lint assembleDebug
  assembleRelease`; dependency verification on):
  - unit tests: **67 / 67 pass** (`app/build/test-results/testDebugUnitTest/`; 48 before review round 1, 63 after
    it, 67 with the bring-up B1 tests, 2026-12-05);
  - lint: **0 errors**, 2 warnings accepted: `AndroidGradlePluginVersion` (Gradle 9.9.3 exists; 9.6.0 kept = the
    AGP 9.5.3 / Gradle 9.6.0 pair Authnkey builds with), `UnnecessaryRequiredFeature` (NFC required on purpose);
  - APKs: `app/build/outputs/apk/debug/app-debug.apk`, `app/build/outputs/apk/release/app-release-unsigned.apk`
    (R8-minified, unsigned — signing key not created yet, see "Open items").

### Code map
| File | Content |
|---|---|
| `cbor/Cbor.kt` | canonical CBOR codec |
| `nfc/NfcFramer.kt` | APDU framing (short / extended / chaining, 61xx, 9100 keep-alive + cancel, P1 fallback) — pure, unit-tested; cancel set by the Cancel button, keep-alive status shown in the UI |
| `nfc/NfcTransport.kt` | IsoDep wrapper (connect, 5 s timeout, SELECT) |
| `ctap/Ctap.kt` | CTAP2 commands, getInfo model, status codes |
| `ctap/PinUvAuth.kt` | PIN/UV auth protocols 1 / 2, clientPin (retries, token), PIN NFC normalisation and length check |
| `ctap/U2f.kt` | CTAP1 register / authenticate, U2F → WebAuthn structures |
| `core/FidoEngine.kt` | create / get logic: rk / UV decisions, PIN loop, exclude / allow pre-flight, account choice, U2F + appid fallback, attestation "none"; malformed key data → KeyError |
| `webauthn/WebAuthn.kt` | request JSON parsing, client data, response JSON |
| `webauthn/Cose.kt` | COSE key → SPKI, authenticator-data parser |
| `provider/StavCredentialService.kt` | Credential Manager provider (entries) |
| `provider/CallerVerifier.kt` | allowlist origin, apk-key-hash origin, Digital Asset Links |
| `ui/NfcRequestActivity.kt` | request screen: reader mode, PIN / account dialogs, results |
| `ui/MainActivity.kt` | provider settings screen (no launcher icon; opened from Settings > Passwords & passkeys via `android:settingsActivity`): NFC state, provider settings shortcut |
| `res/raw/privileged_apps.json` | copy of `ref/specs/gpm-privileged-apps.json` (2026-12-05) |

### Tests (`app/src/test/`)
- `FakeKey.kt`: simulated NFC key written from the CTAP 2.3 spec (own PIN crypto, own APDU parsing; it uses the
  app's CBOR codec, which is checked separately against spec / python-fido2 bytes): short / extended / chained APDUs,
  61xx, 9100 keep-alive, P1 rejection, PIN protocols 1/2, token permissions, PIN retries, PIN_AUTH_BLOCKED and power
  cycle, `makeCredUvNotRqd` (on / off), `minPINLength`, `forcePINChange`, credProtect levels 1–3, rk, exclude,
  multiple accounts, U2F-only mode, tag loss right after a PIN check, malformed getInfo.
- `EngineTest.kt` (36; 2 added for bring-up B1: key lifted during PIN entry, create / get; 11 added in review round 1: wrong PIN + tag lost → re-ask, right PIN + tag lost → no prompt,
  PIN_AUTH_BLOCKED → power cycle → OK, PIN blocked, `makeCredUvNotRqd` false, `minPINLength` 6, `forcePINChange`,
  credProtect-3 exclude found only with token, key without count limit, malformed getInfo → KeyError, U2F exclude;
  PIN protocol and credProtect now asserted on the key side): full create → get round trips against `FakeKey`, signatures verified with the returned
  `publicKey`, Chromium-required response fields checked; PIN protocol 1 / 2, wrong PIN, too-short PIN, 3 wrong PINs,
  cancel, PIN demanded by the key, UV required on a key without PIN, two accounts, exclude (incl. pre-flight when the
  list exceeds `maxCredentialCountInList`), allow-list batching, short-APDU-only key, keep-alive, P1 fallback,
  attestation none / direct, U2F-only key, appid, credProps / credProtect, native-app clientDataJSON.
- `UnitTests.kt` (31; 2 added for B1: `guardTag`, `deselect` with a removed tag): CBOR (python-fido2 getInfo vector, CTAP 2.3 §11.3.6 makeCredential sample byte-exact, canonical
  order, malformed input), authData / SPKI (python-fido2 vector, extensions flag, RSA vs JCA), PIN protocol 1 (python-fido2 shared-secret / pinHashEnc / token vectors), HKDF (RFC 5869 A.1),
  protocol 2 round trip, PIN normalisation, APDU framing (incl. Le only on the last chained block), option defaults,
  response JSON, Digital Asset Links matching, rpId-vs-origin check.

## Phase 4 — Bring-up

### Findings
| # | Date | Observed (user) | Root cause | Change |
|---|---|---|---|---|
| B1 | 2026-12-05 | 0.1.0, key with a PIN: "present the key" → tapped → PIN asked → entered → stopped; expected "present the key again". | The user lifts the key while typing the PIN. Android's presence check (1000 ms) notices the removal and invalidates the tag: `onTagDisconnected()` sets `mCookieUpToDate = -1` (AOSP `packages/modules/Nfc` main, `NfcNci/src/com/android/nfc/NfcService.java` ~L5030–5037, fetched 2026-12-05); `Tag.getTagService()` then throws `SecurityException("Permission Denial: Tag ( ID: … ) is out of date")` (`framework/java/android/nfc/Tag.java` L369–387), and `IsoDep.transceive()` goes through it (`framework/java/android/nfc/tech/BasicTagTechnology.java` L145–160). So the first APDU after the PIN dialog threw a `SecurityException`, not an `IOException`: the engine reported it as a key error (request stopped), and `deselect()` in the cleanup (which caught only `IOException`) threw again out of the coroutine. | `nfc/NfcFramer.kt`: `guardTag()` maps `SecurityException` / `IllegalStateException` from the tag to `TagGoneException` (an `IOException`), used for every APDU and for `connect()` (`nfc/NfcTransport.kt`); `deselect()` / `close()` swallow everything; `onTag` cleanup can no longer throw and always releases `busy`. A lifted key now gives "PIN entered. Hold the security key against the phone again to finish."; the entered PIN is kept (not yet sent, retry counter unchanged) and used on the next tap without asking again. Tests: key lifted during PIN entry, create and get (second tap succeeds with one PIN prompt, 8 retries left); `guardTag` mapping; `deselect` with a removed tag. |

Verified on the phone (user, 2026-12-05, 0.1.1 from StavStore): PIN key flow "works now" (B1 closed). Which
browser / key model / operation (register or sign-in) was not stated; the full test matrix is still open.

## Review rounds

### Round 1 (2026-12-05)
Three independent subagents, given the code, `ref/` sources and specs (not conclusions): (1) tests, build,
licences, docs; (2) CTAP / NFC protocol against CTAP 2.3; (3) Android security (origins, PendingIntents, exported
components, allowlist, DAL, lifecycle). Result: **0 blockers**. Each finding was re-checked against the cited text
before changing anything.

Finding → change:
| # | Sev. | Finding | Change |
|---|---|---|---|
| T1 | major | PIN stored before the key accepted it; after a lost tag the same (possibly wrong) PIN is resent silently — breaks R4. | `FidoEngine.obtainToken`: PIN marked verified only after a token; on a new tap with an unverified PIN the retry counter is re-read and the user re-asked if it dropped. Tests: wrong PIN + tag lost, right PIN + tag lost. |
| T2 | major | Fake key made non-rk credentials without PIN while not listing `makeCredUvNotRqd` (CTAP 2.3 §6.1.2). | Fake lists `makeCredUvNotRqd` (default true), variant false → `PUAT_REQUIRED`; test that the engine then asks for the PIN. |
| M1 | major | Pre-flight without `pinUvAuthParam` misses credProtect-3 credentials (§6.2.2, §6.1.1 / §6.2.1). | Pre-flight moved inside the UV run, with the token (`mc|ga` / `ga`). Fake implements credProtect filtering; test. |
| M2 | major | `maxMsgSize` ignored; whole list sent when the key reports no count limit; `REQUEST_TOO_LARGE` not recovered (§8). | Chunks of `maxCredentialCountInList` or 1, cut to `maxMsgSize`, shrink on `REQUEST_TOO_LARGE`; real call sends only the found descriptor. Test: key without count limit. |
| M3 / F3 | major | Malformed key response (bad CBOR, authData, empty response, crypto errors) escapes as a non-IO exception and kills the process. | `CtapClient.call`: empty → `INVALID_LENGTH`, bad CBOR → `CtapException(INVALID_CBOR)` (U2F fallback when SELECT said `U2F_V2`); engine `guarded {}` maps other exceptions to `KeyError`; `onTag` catch-all → error shown. Test: malformed getInfo. |
| F1 | major | Hash-less privileged browser: rpId not checked against the origin, so evil.com could ask for a bank.com signature. | `CallerVerifier.rpIdAllowedForOrigin` (host or parent domain); reject → SecurityError. Test. |
| F2 | major | `appid` used unvalidated for native apps / hash-less browsers. | `appid` dropped for those callers. |
| F4 | major | `FLAG_SECURE` only on the activity window; PIN / account dialogs are separate windows. | Dialogs built with `create()`, `FLAG_SECURE` set on their window, then shown. |
| T3 | minor | Fake uses the app's CBOR, so EngineTest cannot catch CBOR bugs; comment said otherwise. | Byte-exact round trip of the CTAP 2.3 §11.3.6 sample; comment and README corrected. |
| T4 | minor | credProtect never asserted on the key side. | Fake records extensions; test asserts `credProtect == 2`. |
| T5 | minor | Protocol-2 test would pass on protocol 1. | Fake exposes `tokenProtocol`; protocol 1 / 2 tests assert it. |
| T6 | minor | Fake getInfo lacks `minPINLength` (§6.4 "MUST be present"). | Added (default 4); test with 6. |
| T8 | minor | Untested paths. | Added: PIN blocked, PIN_AUTH_BLOCKED recovery (fake power cycle), U2F exclude, malformed getInfo, authData extensions, chained-APDU Le. Rest → "Open items". |
| m1 | minor | `forcePINChange` not handled → endless re-prompt. | getInfo 0x0C read; `PIN_POLICY_VIOLATION` from 0x09 → NotAllowed "PIN change required". Test. |
| m2 | minor | Intermediate chained APDUs carried Le (§11.3.6 example has none). | `shortApdu(withLe)`; Le only on the last block. Test. |
| m3 | minor | U2F exclude match skipped the dummy registration (§10.2 MUST). | Dummy registration sent, then Excluded. Test. |
| F5 | minor | No `configChanges`: rotation recreates the activity mid-operation. | `android:configChanges` on `NfcRequestActivity`. |
| F6 | minor | `finally { withContext(IO) {…} }` does nothing after cancellation; IsoDep left open. | `withContext(NonCancellable + Dispatchers.IO)`. |
| B1 | minor | README build-tools 36.1.0 vs Dockerfile 36.0.0. | README corrected. |
| B2 | minor | No checksums (dependencies, wrapper jar, base image, specs). | Decision "Build integrity". |
| B3 | nit | `.kotlin/` not ignored. | Added to `.gitignore`. |
| L1 | minor | SPDX `GPL-3.0-or-later` vs decision "GPL-3.0". | SPDX changed to `GPL-3.0-only`; decision updated (user to confirm). |
| L2 | minor | python-fido2 BSD-2 notice not kept with the copied vectors. | Notice + licence text above `PyFido2Vectors` (copyright line from `test_ctap2.py` L1). |
| L3 | minor | Allowlist licence not in Open items; RFC 5869 vector not in the register; no SPDX in `fetch.sh` / Docker files. | All three done (`ref/SOURCES.md`, Open items, headers). |
| D1, D2, D4, D5, D6, D10 | minor / nit | README vs code: P1 fallback SWs, 50 ms poll, exclude "trimmed", transports, hash-less browser clientDataJSON / `crossOrigin`, Gradle source file. | README corrected ("Phase 1"). |
| D3 / F7 | minor | README said `NoCredentialException`; code returns NotAllowedError. | Code kept (Chromium `CredManHelper.java` L551–575: `TYPE_NO_CREDENTIAL` → Play Services fallback); README corrected. |
| D7 | minor | `cancelRequested` / `onKeepAlive` never set by the app. | Cancel button sets `cancelRequested`; keep-alive status 2 shows "Touch the security key". |
| D8 | minor | Own-choice numbers not documented. | Labelled *own choice* in "Phase 1" (50 ms / 60 s keep-alive, 64 KiB, 1000 ms presence check, 20 × 100 ms U2F, DAL 10 s / 512 KiB). |
| D9 | minor | "Where things stand" vs empty "Review rounds"; manifest comment pointed to the wrong section. | This record; manifest comment → "Phase 2" gates. |
| T7, n4 | nit | Tautological assertion; unused `UNSUPPORTED_EXTENSION` (not in §8.2). | Removed. |

Accepted without change:
| # | Finding | Reason |
|---|---|---|
| n1 | With attestation "none", self attestation (zero AAGUID, `packed`, no x5c) is replaced too, where WebAuthn L3 §5.1.3 says "no further action is needed". | Replacing it with `none` is still a valid "none" result and matches Chromium `EraseAttestationStatement` (`attestation_object.cc` L93–97). |
| n2 | Built-in UV uses the deprecated `uv` option instead of `getPinUvAuthTokenUsingUvWithPermissions` (0x06). | §6.1.2 step 5 still accepts `uv`; NFC keys with built-in UV are rare; recorded in Open items. |
| n3 | U2F assertion flags copy only bit 0 (§10.3 says bits 0 and 1). | U2F raw §5.4: bits 1–7 SHALL be 0; python-fido2 `ctap2/base.py` L213 masks the same way. |
| F1 (hash path) | — | With `clientDataHash` (Chromium / Vanadium) no rpId check here: Chromium validates first, and a strict check would break related-origin requests. |

## Open items
- Bundled `privileged_apps.json` licence (below) now also matters for the public GitHub repo, not only the APK.
- Each new upload needs a higher `versionCode` (`app/build.gradle.kts`); StavStore ignores equal or lower ones.
- Privileged-apps allowlist is a snapshot (2026-12-05); refresh procedure: re-run `ref/fetch.sh specs` and copy
  `ref/specs/gpm-privileged-apps.json` to `app/src/main/res/raw/privileged_apps.json`.
- PRF / hmac-secret, largeBlob, credBlob, `appidExclude`, enterprise attestation: not implemented (no user
  requirement).
- Firefox's Credential Manager behaviour without GMS is not in `ref/` — establish on the phone (phase 4), incl.
  whether it passes `clientDataHash` (decides whether the "Browser without clientDataHash" path is used).
- Licence: user to confirm GPL-3.0-only (vs or-later).
- Bundled `privileged_apps.json` (Google) has no licence stated; it ships in the APK. User decision whether to keep
  shipping it or to ship an own list of the browsers actually used.
- `UnitTests.kt` contains the CTAP 2.3 §11.3.6 sample message (FIDO Alliance spec, "Copyright © 2026 FIDO Alliance.
  All Rights Reserved."), used as protocol test data (*own judgement*: interoperability data, test-only, not shipped).
- Untested paths (review round 1, T8): built-in UV, appid fallback from a CTAP2 key, `PIN_NOT_SET`,
  `PIN_AUTH_INVALID` fresh-token retry, `PUAT_REQUIRED` with clientPin false, U2F 6985 retry loop, framer error paths
  (error mid-chain, keep-alive cap, response cap), request-activity paths (need instrumented tests / phase 4).
- Built-in UV via `getPinUvAuthTokenUsingUvWithPermissions` (0x06) not implemented (review round 1, n2).

## Cannot be closed without hardware
- Every on-device behaviour: provider shown by the selector, reader mode inside the PendingIntent activity, keys
  without extended-length support, keepalive polling, tag loss, PIN flows, Vanadium / Firefox end-to-end.


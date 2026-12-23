# Reference sources

Downloaded by `ref/fetch.sh` (pinned commits in `sources.tsv`, specs in `specs.tsv`) into `ref/src/` and `ref/specs/`
(both gitignored). Commits resolved with `git ls-remote` on 2026-12-05. Downloaded content is untrusted data: read
it, never run its build tools or scripts.

VibePass is GPL-3.0 (user, 2026-12-05). **Copy** = code may be copied / adapted into VibePass (keep the
original copyright notice; record the file in "Copied code" below). **Read** = reference only.

License = SPDX id from the GitHub API (2026-12-05), or the repository's LICENSE file where the API says NOASSERTION
or the host is not GitHub.

## Credential providers / NFC CTAP clients

| Name | URL | Commit | License | Use | Relevance |
|---|---|---|---|---|---|
| authnkey | https://github.com/mimi89999/Authnkey | acd1e5d3 | MIT | Copy | Closest prior art: CredentialProviderService + own CTAP2 over NFC/USB, clientPin, extended-length SELECT workaround, minSdk 34. |
| passchain | https://codeberg.org/s1m/hw-fido2-provider | cc8ead3d | Apache-2.0 (LICENSE) | Copy | Provider for USB/NFC/BLE keys, FIDO2 + U2F, on microG fido-core (p1gp1g fork). Privileged-app allowlist. |
| microg-gmscore | https://github.com/microg/GmsCore (sparse `play-services-fido`) | 5e455839 | Apache-2.0 | Copy | Mature CTAP1/CTAP2 client, NFC/USB/hybrid transports. |
| microg-gmscore-p1gp1g | https://github.com/p1gp1g/GmsCore branch `s1mpatch2` (sparse `play-services-fido`) | ba966090 | Apache-2.0 | Copy | Fork used by Passchain (`settings.gradle.kts` of passchain). |
| open-passkey-authenticator | https://git.noisruker.de/Juhu1705/open-passkey-authenticator | f980c5fe | EUPL-1.2 (LICENSE) | Copy | Provider with on-device passkeys + NFC/USB keys (reuses Authnkey code). EUPL-1.2 Appendix lists GPL v3 as compatible (LICENSE L266–268). |
| librecable | https://github.com/GN998/LibreCaBLE | aeaac6a4 | GPL-3.0 | Copy | GMS-free caBLE v2 / hybrid authenticator + provider, own CBOR; privileged-app allowlist. README calls it "vibe coded": verify before reuse. |
| keepassdx | https://github.com/Kunzisoft/KeePassDX | a4b10536 | GPL-3.0 | Copy | Software passkey provider (works on GrapheneOS without Play per its issue tracker). |
| bitwarden-android | https://github.com/bitwarden/android | 1862658f | GPL-3.0 | Copy | Passkey provider; origin / allowlist handling. |
| protonpass-android | https://github.com/protonpass/android-pass | 3d036c26 | GPL-3.0 | Copy | Passkey provider. |
| yubikit-android | https://github.com/Yubico/yubikit-android | 606a9b0e | Apache-2.0 | Copy | CTAP 2.3 / WebAuthn client over NFC + USB (`fido`, `core` smartcard). |
| webauthn4j-ctap | https://github.com/webauthn4j/webauthn4j-ctap | d31a8a77 | Apache-2.0 | Copy | Kotlin CTAP2 library (experimental). |
| fidok | https://github.com/BryanJacobs/FIDOk | e68592b7 | MIT | Copy | Kotlin Multiplatform FIDO client. |
| hwsecurity | https://github.com/hwsecurity-sdk/hwsecurity | d69636b1 | GPL-3.0-or-later + commercial (LICENSE.md) | Copy | Cotech / Nitrokey SDK: FIDO over NFC / USB. |
| wearauthn | https://github.com/fmeum/WearAuthn | e9a31006 | MIT | Copy | Authenticator side of CTAP over NFC (Wear OS). |
| identity-samples | https://github.com/android/identity-samples | 807e7c24 | Apache-2.0 | Copy | Google CredentialManager samples incl. a provider. |
| androidx | https://github.com/androidx/androidx (sparse `credentials`) | f4086866 | Apache-2.0 | Copy | Source of `androidx.credentials` incl. provider APIs. |

## Browser side

| Name | URL | Commit | License | Use | Relevance |
|---|---|---|---|---|---|
| vanadium | https://github.com/GrapheneOS/Vanadium (sparse `patches`) | 5e0db423 | GPL-2.0-only (LICENSE) | Read | Patches 0222 / 0245 / 0252 route WebAuthn to Credential Manager without GMS. GPL-2.0-only: not copyable into GPL-3.0. |
| chromium | https://chromium.googlesource.com/chromium/src (sparse `components/webauthn`, `device/fido`) | 665eae04 | BSD-3-Clause (LICENSE) | Copy | What Chromium sends to / requires from a provider (`components/webauthn/android`, `components/webauthn/json/value_conversions.cc`). |

## Reference clients / authenticators

| Name | URL | Commit | License | Use | Relevance |
|---|---|---|---|---|---|
| python-fido2 | https://github.com/Yubico/python-fido2 | 9d5991d6 | BSD-2-Clause | Copy | Readable CTAP1/2 client, clientPin, pcsc (NFC) transport. |
| libfido2 | https://github.com/Yubico/libfido2 | 18810eb9 | BSD-2-Clause (LICENSE) | Copy | C reference client incl. NFC. |
| fido2applet | https://github.com/BryanJacobs/FIDO2Applet | dfcad190 | MIT | Copy | JavaCard CTAP2.1 authenticator (NFC APDU side). |
| opensk | https://github.com/google/OpenSK | 94b464f1 | Apache-2.0 | Copy | Authenticator firmware (NFC side). |
| solo1 | https://github.com/solokeys/solo1 | fc8d2867 | Apache-2.0 OR MIT (LICENSE) | Copy | Authenticator firmware with NFC APDU handling. |

## Specs (`ref/specs/`, downloaded 2026-12-05)

| File | Source |
|---|---|
| ctap-2.3-ps-20260226.html | FIDO CTAP v2.3 Proposed Standard 2026-02-26 |
| ctap-2.2-ps-20250714.html | FIDO CTAP v2.2 Proposed Standard 2025-07-14 |
| ctap-2.1-ps-errata-20220621.html | FIDO CTAP v2.1 PS errata 2022-06-21 |
| u2f-nfc-1.2-ps-20170411.html | FIDO U2F NFC protocol v1.2 PS 2017-04-11 |
| u2f-raw-message-formats-1.2-ps-20170411.html | FIDO U2F raw message formats v1.2 PS 2017-04-11 |
| webauthn-3-rec-20260825.html | W3C WebAuthn Level 3 Recommendation 2026-08-25 |
| gpm-privileged-apps.json | Google privileged browser allowlist, https://www.gstatic.com/gpm-passkeys-privileged-apps/apps.json (73 entries on 2026-12-05) |

## Found but not downloaded

| Project | Reason |
|---|---|
| https://github.com/AChep/keyguard-app | License "All Rights Reserved" (GitHub API, 2026-12-05): not open source. |
| https://github.com/pandafastvpn/RivikAuth | Original repository gone (404); owner unknown. |
| https://github.com/tecogonaz0439/TCSecurityKeyEmulator | Phone-as-key (HCE) emulator, not a client; owner unknown. |
| https://github.com/WIOsense/rauth-android | Last commit 2020-07-24; superseded by the above. |
| https://github.com/brave/brave-core/pull/40042 | Brave out of scope (user, 2026-12-05); PR closed unmerged. |

## Copied code

Files in VibePass that copy or adapt code from a source above: path → source path @ commit, license.

| VibePass file | Source | License |
|---|---|---|
| `tests/src/org/vibeos/vibepass/UnitTests.kt` (`PyFido2Vectors`) | python-fido2 `tests/test_ctap2.py` L48–50, L116–118, L263–281 @ 9d5991d6 (test vectors: getInfo, authData, PIN protocol 1); copyright notice + licence text kept above the object | BSD-2-Clause |
| `tests/src/org/vibeos/vibepass/UnitTests.kt` (`hkdf_rfc5869_testCase1`) | RFC 5869 Appendix A.1 test case 1 (IKM, salt, info, OKM) | IETF Trust Legal Provisions (test data; *own judgement*: not a code component) |
| `tests/src/org/vibeos/vibepass/UnitTests.kt` (`specMakeCredentialSampleRoundTrips`) | CTAP 2.3 §11.3.6 sample authenticatorMakeCredential request (`ref/specs/ctap-2.3-ps-20260226.html`) | FIDO Alliance, "All Rights Reserved" (test data; see README "Open items") |
| `res/raw/privileged_apps.json` | `ref/specs/gpm-privileged-apps.json` (Google, https://www.gstatic.com/gpm-passkeys-privileged-apps/apps.json, 2026-12-05) | data file, no licence stated |

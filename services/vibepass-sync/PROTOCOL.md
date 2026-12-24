# VibePass sync protocol, v1

VibePass keeps the vault on each phone and syncs it through a server at home that only ever holds sealed data
(owner decisions of 2026-12-22: own server, VPN only, zero knowledge, passkey sign-in, recovery by the phones and
four YubiKey 5s, CRDT merge). This document is the contract between the server (this directory) and the VibePass
client (`apps/VibePass`).

References: Kleppmann et al., "Local-first software" (2019) and Kulkarni et al., "Logical Physical Clocks" (2014) for
the merge; Bitwarden's security whitepaper and `bitwarden-crypto` `RotateableKeySet` for key slots; Etebase (EteSync)
and Standard Notes for the zero-knowledge item server with a sync token; WebAuthn Level 3 and CTAP 2.1 for sign-in
and `hmac-secret`; RFC 9180 (HPKE), draft-connolly-cfrg-xwing-kem (X-Wing), RFC 5869 (HKDF).

## 1. What the server sees

| Kept on the server | Readable by the server |
| --- | --- |
| Records and history entries: tag, HLC, sealed envelope | the HLC (time, counter, device id), sizes, how many |
| Key slots, one per credential | nothing (sealed to keys the server does not have) |
| WebAuthn credentials: id, public key, counter, kind, name | the names the owner gave ("macan", "YubiKey 1") |

It does not see item ids, field names, values, websites, usernames or how many items there are (tags are keyed
hashes of item and field). It could delete or withhold data, but it cannot read it, forge it, or move a value to
another field or item without the clients noticing.

## 2. Vault data

The vault is the client's: per item, a map of last-writer-wins fields stamped with a hybrid logical clock, plus an
append-only password history (`vault/Vault.kt`). A field value is sealed on the phone as
`FieldCrypto.seal(K, item, field, hlc, value)`: AES-256-GCM with the vault key K, associated data
`"vibepass/v1" 0 item 0 field 0 hlc`. Sync carries these sealed values unchanged.

HLC text: `%013x-%06x-<device>` (milliseconds, counter, 16 hex digits of device id). Fixed width, so comparing the
strings orders them as the clock does. The newer HLC wins; an equal HLC is the same write.

### Keys derived from K

    tagKey = HKDF-Expand(K, "vibepass/sync/v1 tag", 32)
    envKey = HKDF-Expand(K, "vibepass/sync/v1 envelope", 32)

(K is a uniformly random 256-bit key, so HKDF-Extract is skipped, RFC 5869 §3.3; one block of HMAC-SHA256.)

### Tags and envelopes

    tag      = HMAC-SHA256(tagKey, item 0 field)                       32 bytes
    envelope = nonce(12) ‖ AES-256-GCM(envKey, nonce, payload, aad)
    payload  = u16(len item) ‖ item ‖ u16(len field) ‖ field ‖ sealed   (lengths big-endian, UTF-8)
    aad      = "vibepass/sync/v1 " kind 0 tag 0 hlc                     kind = "record" | "history"

A client opening an envelope checks that the tag is HMAC(item, field) of what it found inside, then merges
`Record(item, field, hlc, sealed)`; `sealed` must open with K under its own associated data.

## 3. Key slots

Each credential (a phone's sign-in key or a YubiKey) has a slot holding K. The slot follows Bitwarden's
`RotateableKeySet`, so any phone holding K can replace K for every slot without the other phones or the YubiKeys:

* Each credential c has an X-Wing key pair (pk_c, sk_c) (ML-KEM-768 + X25519; Conscrypt `KeyPairGenerator.XWING`).
  Both are stored in Conscrypt's encodings (`Key.getEncoded()`): pk_c as X.509 SubjectPublicKeyInfo, sk_c as
  PKCS#8 (which holds the 32-byte X-Wing seed), read back with `KeyFactory.getInstance("XWING")`.
* `encapsulated_key` = HPKE base mode (RFC 9180), suite X-Wing / HKDF-SHA256 / AES-256-GCM
  (`android.crypto.hpke.Hpke.getInstance("XWING/HKDF_SHA256/AES_256_GCM")`), to pk_c,
  info `"vibepass/sync/v1 slot"`, aad `credential id ‖ u64(epoch)`, plaintext K. Stored as enc ‖ ciphertext
  (X-Wing's enc is 1120 bytes).
* `encrypted_public_key` = nonce ‖ AES-256-GCM(HKDF-Expand(K, "vibepass/sync/v1 slot public key", 32), pk_c,
  aad `credential id`). The server cannot swap in a public key of its own: a rotating phone opens this with the
  current K before sealing the new K to it.
* `encrypted_private_key` = nonce ‖ AES-256-GCM(U_c, sk_c (PKCS#8, see above), aad `credential id`), with
  U_c the credential's own key:
  * phone: an AES-256-GCM key in StrongBox that needs the owner's fingerprint or PIN;
  * YubiKey: `HKDF-Expand(hmac-secret output, "vibepass/sync/v1 key slot", 32)`, hmac-secret with
    `salt1 = SHA-256("WebAuthn PRF" 0x00 "vibepass/sync/v1 slot")`. That is the salt WebAuthn's PRF extension
    gives the authenticator for the input "vibepass/sync/v1 slot" (WebAuthn L3 §10.1.4), so the same slot opens
    through the platform's PRF too. The salt is fixed, as Bitwarden's PRF unlock uses a fixed input.
    The PRF output never goes to the server: clients remove `clientExtensionResults.prf` from the assertion and
    the attestation they send (the server also refuses extension outputs it did not ask for).

sk_c never changes; a rotation replaces `encapsulated_key` and `encrypted_public_key` of every slot.

## 4. Epochs and rotation

The epoch counts vault keys. Records, history and slots all belong to the current epoch. Removing a credential marks
the vault for rotation (`rotate: true` on pulls), because whoever holds that credential may have K. Any phone then:

1. pulls everything and merges it;
2. makes K', reseals every record and history entry with K' (same HLCs), new tags and envelopes;
3. for every slot: opens `encrypted_public_key` with K, seals K' to it, seals pk with K';
4. sends `POST /v1/rotate` with `from_epoch`, the `seq` it last merged, everything from 2 and 3.

The server replaces the whole vault in one transaction only if `from_epoch` and `seq` are still current (otherwise
`epoch` or `stale`: pull and try again). A phone that meets a newer epoch (409 `epoch`, or a pull with a different
epoch) fetches its slot, opens K' with its own key, reseals its local copy under K', and pulls from 0.

## 5. Sign-in

WebAuthn, relying party id = the server's host name (`vault.lan.stavros.fi`), origins: VibePass on each phone,
`android:apk-key-hash:<base64url SHA-256 of its signing certificate>`. User verification is required for every
registration and sign-in. Attestation: none. One WebAuthn user (the vault).

* Phone: a P-256 key in StrongBox, usable only within a short time after the owner's fingerprint or PIN. VibePass
  signs `authenticatorData ‖ SHA-256(clientDataJSON)` itself (no signature counter: always 0).
* YubiKey: a non-discoverable credential with `hmac-secret`, over NFC (VibePass's CTAP2 client), with the YubiKey PIN.

A sign-in gives a bearer token for one hour (`Authorization: Bearer …`). The first credential is registered with the
setup code the server prints while nothing is registered; later ones by a signed-in phone or key.

## 6. Phones joining and leaving

* First phone: setup code → register itself → sign in → its slot → push the vault.
* YubiKey: a signed-in phone registers it (makeCredential with `hmac-secret`), then reads its hmac-secret in a
  sign-in with it, and stores its slot.
* New or replacement phone: sign in with a YubiKey (`kind: key`, hmac-secret in the same tap) → open the YubiKey's
  slot → K → register itself → its slot → pull from 0.
* Removing: a signed-in phone deletes the credential, then rotates (§4). The last credential cannot be removed.

## 7. HTTP API

JSON; binary as unpadded base64url; errors `{"error": code, "message": text}`.

| Request | Auth | Answer |
| --- | --- | --- |
| `GET /v1/status` | none | `service, version, rp_id, setup, epoch` |
| `POST /v1/register/begin {kind, name, setup_code?}` | session or setup code | `{ceremony, publicKey}` (creation options) |
| `POST /v1/register/finish {ceremony, credential}` | — | 201 `{credential}` |
| `POST /v1/signin/begin {credential? , kind?}` | none | `{ceremony, publicKey}` (request options) |
| `POST /v1/signin/finish {ceremony, credential}` | — | `{token, expires, credential, kind}` |
| `POST /v1/signout` | session | 204 |
| `GET /v1/credentials` | session | `{credentials: [{id, kind, name, created, last_used, has_slot}], epoch, rotate}` |
| `PUT /v1/credentials/{id}/name {name}` | session | 204 (renames a phone or key; the same name rules as registration) |
| `DELETE /v1/credentials/{id}` | session | 204; 409 `last_credential` |
| `GET /v1/slots` | session | `{epoch, slots}` |
| `PUT /v1/slots/{id} {credential, epoch, encapsulated_key, encrypted_public_key, encrypted_private_key}` | session | 204; 409 `epoch` |
| `GET /v1/sync?since=N&limit=M` | session | `{epoch, seq, more, rotate, records, history}`; 409 `since_ahead` |
| `POST /v1/sync {epoch, records, history}` | session | `{epoch, seq, stored}`; 409 `epoch` |
| `POST /v1/rotate {from_epoch, seq, records, history, slots}` | session | `{epoch, seq}`; 409 `epoch`, `stale` |

Entries: `{"t": tag, "h": hlc, "b": envelope}`. Tags are 32 bytes, envelopes 1 byte to 64 KiB, slot parts up to
16 KiB, a push or rotation up to 64 MiB and 100 000 entries. A push is all or nothing.

The server keeps, per tag, the record with the highest HLC, and every distinct (tag, HLC) history entry. Every stored
change takes the next sequence number; `GET /v1/sync?since=N` returns changes after N, oldest first, in pages
(`more`). A client pushes what it wrote or learned locally since its last push (VibePass: an outbox), including
history entries a merge created, and keeps the last `seq` it merged.

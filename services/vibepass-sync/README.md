# vibepass-sync

The VibePass sync server: a small Go program that stores the vault of the owner's phones as sealed data, keeps the
newest copy of each field, and lets phones and YubiKeys sign in with WebAuthn. What it stores and why it cannot read
it: [PROTOCOL.md](PROTOCOL.md). Owner decisions: 2026-12-22 (own server at home, VPN only, zero knowledge, passkey
sign-in, phones + four YubiKey 5s for recovery), 2026-12-23 ("Start sync server": Go with go-webauthn, a container
image the owner runs on apps1 as `vault.lan.stavros.fi`).

* Go (the tree's `prebuilts/go`, 1.25), [go-webauthn](https://github.com/go-webauthn/webauthn) 0.18.0 (the WebAuthn
  library of Gitea and Authelia), [bbolt](https://github.com/etcd-io/bbolt) 1.5.0 (etcd's single-file store).
  Versions pinned in `go.mod`, checked by `go.sum`.
* One vault per server. No passwords anywhere: the first phone registers with a one-time setup code from the log.

## Running it

    docker load -i vibepass-sync-0.1.0.tar.gz
    docker compose -f compose.yaml up -d
    docker compose -f compose.yaml logs vault      # shows the setup code until the first phone registers

It listens on plain HTTP (8080) and expects the HTTPS front for `vault.lan.stavros.fi` before it; the phones talk
HTTPS to that name. The image is the static binary only (`FROM scratch`), runs as uid 65532, read-only, no
capabilities; the data is one file, `/data/vault.db`, in the `vault-data` volume. Back that file up like any other
(it is sealed). The vault itself is also on every phone; losing the file means registering the phones and YubiKeys again.

| Variable | Meaning |
| --- | --- |
| `VAULT_RP_ID` | host name the phones use; the WebAuthn relying party id (`vault.lan.stavros.fi`) |
| `VAULT_APP_ORIGINS` | comma-separated `android:apk-key-hash:…` of VibePass on each phone (in `compose.yaml`) |
| `VAULT_RP_ORIGIN` | web origin, default `https://$VAULT_RP_ID` (no web client yet) |
| `VAULT_LISTEN` | default `:8080` |
| `VAULT_DB` | default `/data/vault.db` |
| `VAULT_SESSION_TTL` | sign-in lifetime, default `1h` |

The app origins are the SHA-256 of each phone's release certificate (VibePass is signed with the phone's
`releasekey`): macan `005d6e3c…7ea6`, grizzly `10e6109f…`. A phone with a new release key needs its origin added.

Logs: one line per request (route, status, time); never bodies, tokens or query strings.

## Building

    ./vendor/vibeos/vos sync-server test     # gofmt, go vet, go test (inside the build container)
    ./vendor/vibeos/vos sync-server image    # tests, static binary, image vibepass-sync:<VERSION>,
                                             # out/vibepass-sync/vibepass-sync-<VERSION>.tar.gz + compose.yaml

The tests run the real HTTP handler against a software WebAuthn authenticator (`softkey_test.go`: P-256, "none"
attestation, the Android app origin VibePass sends): setup code, sign-in, user verification, wrong app or relying
party, counters, newest-wins records, history, paging, epochs, slots, removal, rotation (including a stale one) and a
restart.

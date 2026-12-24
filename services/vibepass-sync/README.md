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

    docker load -i vibepass-sync-0.1.1.tar.gz
    docker compose -f compose.yaml up -d
    docker compose -f compose.yaml logs vault      # shows the setup code until the first phone registers

It listens on plain HTTP (8080) and expects the HTTPS front for `vault.lan.stavros.fi` before it; the phones talk
HTTPS to that name. The image is the static binary only (`FROM scratch`), runs as uid 65532, read-only, no
capabilities; the data is one file, `/data/vault.db`, in the `vault-data` volume. It takes its own snapshots (below);
the live file cannot be copied safely while the server runs.

| Variable | Meaning |
| --- | --- |
| `VAULT_RP_ID` | host name the phones use; the WebAuthn relying party id (`vault.lan.stavros.fi`) |
| `VAULT_APP_ORIGINS` | comma-separated `android:apk-key-hash:…` of VibePass on each phone (in `compose.yaml`) |
| `VAULT_RP_ORIGIN` | web origin, default `https://$VAULT_RP_ID` (no web client yet) |
| `VAULT_LISTEN` | default `:8080` |
| `VAULT_DB` | default `/data/vault.db` |
| `VAULT_SESSION_TTL` | sign-in lifetime, default `1h` |
| `VAULT_BACKUP_DIR` | where snapshots go, default `/data/backups` (absolute path, writable by uid 65532) |
| `VAULT_BACKUP_INTERVAL` | time between snapshots, default `24h` (at least `1m`) |
| `VAULT_BACKUP_KEEP` | how many snapshots to keep, default `7` |

The app origins are the SHA-256 of each phone's release certificate (VibePass is signed with the phone's
`releasekey`): macan `005d6e3c…7ea6`, grizzly `10e6109f…`. A phone with a new release key needs its origin added.

## Backups

bbolt keeps the database file locked while the server runs, so the server copies it itself: every
`VAULT_BACKUP_INTERVAL` it writes `vault-<UTC time>.db` into `VAULT_BACKUP_DIR` (owner 2026-12-23: scheduled
snapshots, configurable path). Each copy is one consistent moment (a bbolt read transaction, `Tx.WriteTo`; requests
go on meanwhile), written to a temporary file, synced, checked page by page (`Tx.Check`) and only then renamed into
place. Then the oldest beyond `VAULT_BACKUP_KEEP` are removed; nothing else in the directory is ever touched. The
schedule follows the newest snapshot on disk, so restarts do not add extra ones. Each snapshot is logged
(`backup written`, path, size) and a failure too (`backup failed`, retried within the hour). Snapshots are as sealed
as the live file.

Restore: stop the container, copy a snapshot over `/data/vault.db` in the volume, start it. Phones then push back
anything newer they have. Phones or YubiKeys registered after that snapshot must be registered again. A snapshot from
before the last vault-key replacement (a removed phone) holds the old key slots: then set sync up again from a
phone instead (the vault is on the phones).

Logs: one line per request (route, status, time); never bodies, tokens or query strings.

## Building

    ./vendor/vibeos/vos sync-server test     # gofmt, go vet, go test (inside the build container)
    ./vendor/vibeos/vos sync-server image    # tests, static binary, image vibepass-sync:<VERSION>,
                                             # out/vibepass-sync/vibepass-sync-<VERSION>.tar.gz + compose.yaml

The tests run the real HTTP handler against a software WebAuthn authenticator (`softkey_test.go`: P-256, "none"
attestation, the Android app origin VibePass sends): setup code, sign-in, user verification, wrong app or relying
party, counters, newest-wins records, history, paging, epochs, slots, removal, rotation (including a stale one) and a
restart.

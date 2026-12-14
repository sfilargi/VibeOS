# VibeOS

An operating system built on the Android Open Source Project (AOSP). The first target is
[Cuttlefish](https://source.android.com/docs/devices/cuttlefish) (a virtual device); real
devices come later.

## How this repository works

AOSP is ~1,100 git projects stitched together by a [`repo`](https://gerrit.googlesource.com/git-repo)
manifest. This one repository plays two roles:

1. **The manifest.** `default.xml` is AOSP's manifest (from `android-latest-release`, currently
   `android17-qpr2-release`) with exactly two scripted edits: the `aosp` remote's relative
   `fetch=".."` is made absolute, and `vibeos.xml` is included. Regenerate it with
   `vos update-manifest [ref]`, never by hand.
2. **The `vendor/vibeos` project** in that manifest, holding everything VibeOS adds:

| Path | Purpose |
|---|---|
| `vos` | Developer entry point (linked to the tree root as `./vos`) |
| `docker/` | Build and Cuttlefish container images |
| `config/common.mk` | Configuration shared by every VibeOS product |
| `products/` | Lunch targets (`AndroidProducts.mk` + one makefile per product) |
| `patches/<aosp project path>/` | Changes to AOSP projects, applied with `vos patch` |
| `snapshots/` | `repo manifest -r` output per release build, so builds are reproducible |
| `docs/` | Notes and handovers, e.g. `browser-handover.md` (Browser, the Chromium-based web browser built on dev1) |

## Rules

- **Nothing is installed on the host.** `repo`, the toolchain and Cuttlefish all run in Docker as
  your UID:GID. The host needs only `bash`, `docker` and `curl`.
- **Secrets live in OpenBao** under `secret/vibeos/…`. Build and run containers never see a
  secret. `vos push` reads the GitHub deploy key (`secret/vibeos/github-deploy-key`) on the host
  and passes it to that one container on stdin.
- **`vos` uses a scoped OpenBao token**, never a root token: policy `vibeos` (read/list
  `secret/vibeos/*` only), periodic 720 h, renewed on every use, stored at
  `~/.config/vibeos/bao-token` (0600). To issue one on a new machine (admin token required):
  `bao token create -orphan -policy=vibeos -period=720h -display-name=vibeos-<host>`.
- **Every file the containers write is owned by you.** Caches live in `~/.cache/vibeos`
  (`home/`, `ccache/`, `cvd/`). Keep the tree and caches on a disk with ~400 GB free.

## Getting started

```sh
git clone https://github.com/sfilargi/VibeOS /tmp/vibeos-bootstrap   # or download the repo archive
/tmp/vibeos-bootstrap/vos bootstrap ~/Projects/VibeOS                 # builds images, repo init + sync
cd ~/Projects/VibeOS
./vos build                                  # lunch vibeos_cf_x86_64_phone-cp4a-userdebug && m
./vos cvd start                              # then open https://localhost:8443
./vos cvd adb shell getprop ro.vibeos.version
./vos cvd stop
```

Run `./vos` with no arguments to list every command. Environment overrides: `VIBEOS_LUNCH`,
`VIBEOS_JOBS`, `VIBEOS_CACHE`, `VIBEOS_CVD_CPUS`, `VIBEOS_CVD_MEM`, `VIBEOS_BAO_TOKEN_FILE`.

## Changing AOSP code

Make the change in the AOSP project, commit it there, and export it with
`git format-patch` into `vendor/vibeos/patches/<project path>/`. After a fresh `vos sync`,
`vos patch` re-applies every patch with `git am`.

## License

Apache-2.0, the same as AOSP. See `LICENSE`.

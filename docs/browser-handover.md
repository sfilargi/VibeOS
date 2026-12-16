# Handover: Browser (VibeOS's web browser)

Written 2026-12-14. Browser is a Chromium fork that will be VibeOS's web browser. It is built outside this tree; this document describes what exists and what VibeOS has to do to ship it. The VibeOS side is prepared (see **VibeOS side: done**); it ships in VibeOS release 12 (macan), once a release APK is pinned.

## What it is
- Upstream **Chromium 160.0.8195.35** (Android stable on 2026-12-12; `src` at `a0dd112bd0c97c7a7e6a330c33856bd93c33c089`). Changes are a small patch series plus new files.
- Package **`org.vibeos.browser`**, launcher label **Browser**. "Idium" was its first name and is still its code name in its own repo, paths, branches and patch names.
- Features so far:
  - **Corporate Containers.** A port of the owner's Firefox extension of that name. Sites are isolated by corporate owner, with one persistent storage partition per corporate group. Today only a spike is reachable on Android: long-press a link → **Open in container…**. The data service, the navigation throttle and the UI are not wired yet.
  - **Branding.** The name, a placeholder icon, and "Browser" in place of Chrome/Chromium in UI strings and their translations.
  - **Address bar** at the bottom by default.
  - **Clean new tab page:** no Google logo or doodle, no Discover feed, no cards, no AI buttons. This follows GrapheneOS's Vanadium.
- The user agent and client hints still say Chrome, on purpose, for site compatibility.

## Where everything is (all on dev1)
| What | Where |
|---|---|
| Source repo | `dev1:/home/localadmin/scratch/idium`, branch `main`. No remote. The rename to Browser, the dev1 build move and the release config are in worktree `/home/localadmin/scratch/idium-wt/dev1-build` (branch `dev1-build`), **not committed yet**. |
| Docs (source of truth) | In that repo: `README.md`, `docs/status.md`, `docs/build.md` (procedures and run log), `docs/decisions.md`, `docs/architecture.md`, `docs/upstream-changes.md`, `docs/infra.md`, and `docs/vibeos.md` (the same integration spec as below). |
| Build root | `dev1:/scratch/idium` (`chromium/` checkout 41 GB, `cache/`, `apks/`). |
| APK archive | `dev1:/scratch/idium/apks/NN-<name>/`, holding `ChromePublic.apk`, `.sha256` and the R8 mapping. |
| Phone downloads | `dev1:~/devsite/files/`, served at <http://dev1.lan:8080/>. |

Builds run only in Docker (images `idium-base`, `idium-build`), from a worktree on dev1. The commands are in the Browser repo's `README.md` and `docs/build.md`. A clean build of `chrome_public_apk` takes about 2 h 7 min on dev1. gpu1 has an SSH route to dev1, so `scp dev1:/scratch/idium/apks/...` works from here.

## Latest build: APK #4 (test build)
- `dev1:/scratch/idium/apks/04-browser/ChromePublic.apk`.
- sha256 `1d950630d09a0cd55302b0251d023aeab76cd499ffb631222ffc93c77750af44`, 515,902,869 bytes, arm64-v8a only, versionCode 819503504.
- Config `android-dev`, with **DCHECKs on**. It is signed with **Chromium's public debug key**, so it is not shippable.
- The owner's device check is pending.

## Owner decisions for VibeOS (2026-12-14)
- Browser is VibeOS's browser. ~~Fennec stays.~~ Changed the same day: Browser is the only browser. Fennec is removed from the image in the release that adds Browser (planned: 12).
- It ships as a **system app** in the image, **updated by VibeOS OTAs**, the way GrapheneOS ships Vanadium. The Fennec-style preinstall was rejected because `apps/Preinstall` installs once and leaves updates to F-Droid, and Browser is not in F-Droid.
- It is signed with **its own key**, kept in OpenBao. Not releasekey.
- The Chromium checkout and build stay on dev1. VibeOS takes the finished APK. (gpu1 `/home` had 67 GB free.)

## What VibeOS needs to do
1. **Key.**
   - Generate a dedicated APK signing key in a container and write it once to OpenBao at `secret/vibeos/browser-key` (KV `secret/data/vibeos/browser-key`), in the same never-overwrite way as `vos keygen`. Store the private key, the certificate and the certificate's sha256.
   - Writing needs a token allowed to create that path.
   - The key never goes to dev1.
2. **Release APK.**
   - Built on dev1 with `args/android-release.gn`: the same as `android-dev` but `dcheck_always_on = false`. Built 2026-12-14 01:16 (dev1 time) as `apks/05-browser-release`: 160.0.8195.35, versionCode 819503504, arm64, targetSdk 37, 404 MB. Pinned in `prebuilts/browser.txt` and fetched.
   - Pin the input APK's sha256 in VibeOS.
3. **Sign** on gpu1 in a VibeOS container.
   - Use `apksigner` from this tree, with the key fed on stdin the way `tools/release/sign.sh` gets the release keys.
   - Check the signer against the pinned certificate sha256.
   - The signed APK must not be committed: keep binaries out of git, as with `vendor/vibeos-apks/`.
4. **Module.**
   - `android_app_import { name: "VibeOSBrowser", presigned: true, product_specific: true, ... }`. The name avoids AOSP module names such as `Browser2`, the WebView test shell that `config/removed-apps.txt` already removes.
   - Add it to the **arm64** products (`vibeos_macan`, `vibeos_gsi_arm64`).
   - apkcerts then lists it as `PRESIGNED`, so `sign_target_files_apks` keeps its signature.
   - Make sure `check_apk_certs.py` accepts it: it is not on an AOSP dev key, so it should.
   - The APK stores its native libraries uncompressed, which a system app needs.
5. **Default browser** (optional). Decide whether Browser or Fennec gets the browser role on first boot. Not decided.
6. **Updates.** Each VibeOS OTA carries the current Browser. A newer Browser signed with the same key can also be installed over the system copy.

## VibeOS side: done (2026-12-14)
- `vos browser key-init`: generates the key in the container (`tools/release/browser-keygen.sh`: RSA-4096, PKCS#8 + certificate + the certificate's sha256) and writes it create-only to `secret/vibeos/browser-key`. The `vibeos` OpenBao policy allows that (`create`, `read` on that path; added 2026-12-14).
- **The key exists** (created 2026-12-14, KV version 1). Certificate sha256 `a12debcb46d249f7aaa669c9417ebf6d260044c23953d53f86e852490ca50ddd`: the signer column of `prebuilts/browser.txt`.
- `prebuilts/browser.txt` pins one build: versionName, versionCode, its path on dev1, the input APK's sha256 and the signer certificate's sha256. Pins `10-browser-review18` (2026-12-15; browser main `3de534d` in `/home/localadmin/scratch/idium`, versionCode 819503510: fixes from the VibeOS release 18 review (patch 0010) and bundled third-party credits, a close button on the download message (patch 0009), on top of `08-browser-privacy`: no Gemini / AI Mode (patch 0007), privacy defaults shared by Vanadium and Brave (patch 0008) and `06-browser-credman` GMS-independent Credential Manager WebAuthn).
- `vos browser fetch` copies the pinned APK from dev1 (`scp`) into `~/.cache/vibeos/home/browser/<sha256>.apk` and checks its sha256.
- `vos browser stage` (run by `vos release build`, after `fetch`): checks the key is the pinned signer, re-signs with `apksigner --alignment-preserved`, refuses the result unless it has exactly the pinned signer, passes Soong's preprocessed-APK checks (zip alignment, stored native libraries) and is `org.vibeos.browser` with the pinned versionCode, then stages `VibeOSBrowser.apk` and an `Android.bp` (`android_app_import`, `preprocessed: true`, `product_specific: true`, `dex_preopt` off) in `vendor/vibeos-browser/`, outside git. Signing is deterministic, so incrementals carry Browser only when it changes.
- `VibeOSBrowser` is in `vibeos_macan` and `vibeos_gsi_arm64`. Fennec is gone from `prebuilts/apks.txt` and `vibeos_macan`.
- Default browser: with one browser installed, PermissionController's `BrowserRoleBehavior` gives it the role. A phone that already has Fennec keeps it (preinstalled apps are user apps; an OTA does not remove them), so there the user picks.

## Open issues
- **Size.**
  - The APK is 516 MB, of which `libchrome.so` is 377 MB, stored uncompressed.
  - The cause has not been investigated. It may be the non-official build config (no `is_official_build`, LTO or size optimisations).
  - It must fit the product partition. Look at this before wiring the module.
- **Cuttlefish x86_64** needs a separate `target_cpu = "x64"` build. Until then Browser is arm64-only.
- **Tracker Radar licence.** Corporate Containers will download DuckDuckGo Tracker Radar, which is CC BY-NC-SA 4.0. The terms were flagged for Play distribution and also apply to shipping in an OS.
- **Known string gaps.**
  - Inflected Chrome forms stay in inflecting languages, e.g. Finnish "Tietoja Chromesta".
  - 184 policy, Gemini and send-tab-to-self strings still say Chrome.
- **Corporate Containers phases** still to do: profile wiring of the data service, the navigation throttle and Google results-tab flows, UI, and edge paths (Browser repo `docs/status.md`).
- **gpu1 leftovers** from Browser's first build host: the images `idium-base:a06b2661` and `idium-build:2645c820`, and an exited container `idium-apk3`. Browser's old tree `~/Projects/idium` is gone. The leftovers can be removed when space is needed.

## Rules carried over
- Nothing is installed on a host; everything runs in Docker.
- Secrets live only in OpenBao. Never print key material.
- Browser repo rule: work in a git worktree, never in the main checkout, and document every change in the same change.

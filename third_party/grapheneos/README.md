# Sandboxed Google Play (GrapheneOS GmsCompat) on VibeOS

VibeOS integrates GrapheneOS's **Sandboxed Google Play** compatibility layer (`GmsCompat`, `GmsCompatLib`, and `GmsCompatConfig`) so Google Play services (`com.google.android.gms`) and Google Play Store (`com.android.vending`) run as ordinary, unprivileged, uninstallable user apps in the standard `untrusted_app` SELinux sandbox — with zero extra OS privileges, no signature spoofing, and no microG.

## Upstream pinning

- **GmsCompat app, GmsCompatLib, and GmsCompatConfig (v179):** built from source under `GmsCompat/`, pinned to `GrapheneOS/platform_packages_apps_GmsCompat` branch `17-qpr2`, commit `1e9a644` (tag `2026121600`). Licence: MIT (`GmsCompat/LICENSE`).
- **AOSP framework/module/runtime patches:** ported from GrapheneOS `17-qpr2` into `vendor/vibeos/patches/<project>/` across 23 AOSP repositories (`frameworks/base`, `art`, `bionic`, `build/release`, `frameworks/native`, `frameworks/opt/telephony`, `libcore`, `packages/apps/Settings`, `packages/modules/{AppSearch,Bluetooth,ConfigInfrastructure,Connectivity,HealthFitness,Nfc,Permission,StatsD,Wifi}`, `packages/providers/{DownloadProvider,TelephonyProvider}`, `packages/services/Telecomm`, `system/sepolicy`, `system/tools/aidl`, `tools/metalava`).
- **Google APKs:** pinned in `vendor/vibeos/prebuilts/apks.txt`, verified against GrapheneOS's Signify Ed25519-signed repository metadata (`https://apps.grapheneos.org/metadata.1.0.sjson`, public key `RWQtZwEu1br1lMh911L3yPOs97cQb9LOks/ALBbqGl21ul695ocWR/ir`) via `vos apks index`, and verified by SHA-256 and Google's APK signing certificate via `vos apks fetch`:
  - `com.google.android.gms` `264032035` (`26.40.32 (260400-995630914)`, arm64, minSdk 35, 12 splits; Google v3 rotated signing cert `5f239127...`, lineage from `7ce83c1b...`).
  - `com.android.vending` `85354840` (`53.5.48-34 [0] [PR] 995634172`, arm64, minSdk 34, 7 splits; Google signing cert `7ce83c1b...`).
  - Google Services Framework (`com.google.android.gsf`) is intentionally omitted: on Android 15+ (SDK >= 35), GmsCompat declares the legacy GSF permissions itself (`READ_GSERVICES`, `c2dm.RECEIVE`, `c2dm.SEND`), and GrapheneOS metadata explicitly restricts `com.google.android.gsf` to `android < 35`.

## Install mechanism

- `vos apks fetch` stages the verified Google Play split APKs under `vendor/vibeos-apks/` (outside git) as `prebuilt_etc` modules installed to `/product/etc/preinstall/GmsCore/*.preinstall` and `/product/etc/preinstall/PlayStore/*.preinstall` (not `*.apk`, so `sign_target_files_apks` never tries to re-sign Google's APKs).
- `VibeOSPreinstall` (`vendor/vibeos/apps/Preinstall`) installs each split bundle once as a normal user app via `PackageInstaller.Session` on first boot (or first boot after OTA).
- Once installed, Play Store updates itself and Play services normally, and if the user uninstalls either app, `VibeOSPreinstall` records it as done and never reinstalls it.

## Deviations from GrapheneOS

1. **No separate `gmscompat_lib` signing key:** `GmsCompatLib` and source-built `GmsCompatConfig` are signed with VibeOS's default `releasekey` and updated via OS OTAs rather than GrapheneOS's out-of-band App Store updates. `ART`'s `IsGmsCompatLibDexLocation()` still matches `/system/app/GmsCompatLib/GmsCompatLib.apk` and grants `Domain::kPlatform` hidden-API access.
2. **No GrapheneOS exploit-protection `AppCompatConf` / `OTHER_SENSORS` / `StorageScopes` / `ContactScopes`:** VibeOS ports only the GmsCompat infrastructure and hooks, omitting unrelated GrapheneOS hardening subsystems (`AppCompatConf` in `PackageExt` and `AppSwitch`, `Manifest.permission.OTHER_SENSORS` in `PermissionController`). `PackageUtils.getFirstPartyAppSourcePackageName()` returns `org.vibeos.appstore` instead of `app.grapheneos.apps`.
3. **Split selection (`arm64` / `xxhdpi` / `en`):** `prebuilts/apks.txt` pins the `arm64-v8a`, `xxhdpi` (matching `macan`'s 480 dpi density), and `en` splits alongside the base and Dynamite/Phonesky splits. If a user selects another system language, Play Store fetches the matching locale split on update.
4. **Settings UI integration:** AOSP Settings (`packages/apps/Settings`) includes GrapheneOS's dynamic "Sandboxed Google Play" entries in Apps and Private Space, and `GmsCompat`'s own notifications open `app.grapheneos.gmscompat/.MainActivity` directly. Adding a native VibeOS v5 Settings row in `vendor/vibeos/apps/Settings` (requiring `app.grapheneos.gmscompat.SHOW_UI` permission or privapp grant) and restyling `GmsCompat` UI to v5 are deferred follow-up tracks.
5. **Play Integrity:** The bootloader remains unlocked; Play Integrity `MEETS_DEVICE_INTEGRITY` and `MEETS_STRONG_INTEGRITY` verdicts are expected to fail (Google Wallet tap-to-pay and strict banking apps).

## On-phone verification checks (macan)

Run these checks on the OnePlus 15R (`macan`) after flashing / OTA:

1. **Clean boot & system health:**
   - Device boots to the lock screen and home screen with no `system_server` crashes or tombstones (`logcat -b crash -d`).
   - `pm list packages -s | grep gmscompat` lists `app.grapheneos.gmscompat`, `app.grapheneos.gmscompat.lib`, and `app.grapheneos.gmscompat.config`.
2. **Automatic user-app preinstall & strict sandbox:**
   - After `BOOT_COMPLETED`, `logcat -s VibeOSPreinstall` shows `com.google.android.gms: installed` and `com.android.vending: installed`.
   - `dumpsys package com.google.android.gms` confirms:
     - `codePath=/data/app/...` (normal user app, NOT `/system` or `/product` or `/system_ext`).
     - `flags` does NOT contain `SYSTEM` or `PRIVILEGED`.
     - Zero privileged permissions granted.
   - `ps -eZ | grep com.google.android.gms` confirms SELinux context is `u:r:untrusted_app:...` (NEVER `gmscore_app` or `priv_app`).
3. **Sandboxed Google Play UI & notifications:**
   - Opening `am start -a app.grapheneos.gmscompat.SETTINGS_LINK -p app.grapheneos.gmscompat` (or via AOSP Settings > Apps > Sandboxed Google Play) displays the GmsCompat settings screen (location rerouting toggle, Play services / Play Store links, potential issues).
   - Missing-permission prompts from GmsCompat appear as notifications and navigate to the appropriate permission screen.
4. **Play Store sign-in & app installation:**
   - Open Play Store, sign in with a Google account, search for and install a third-party app; verify the install confirmation dialog completes cleanly and the installed app launches.
5. **FCM push notifications:**
   - Grant Play services unrestricted battery optimization (if prompted in GmsCompat) and verify an FCM-backed messaging/notification app receives push notifications while the screen is off.
6. **Location via OS provider:**
   - With "Reroute location requests to the OS" enabled in Sandboxed Google Play settings and location permission revoked from Play services, verify an app using FusedLocationProviderClient receives location fixes from the OS location provider.
7. **Clean uninstall:**
   - Uninstall Google Play Store and Google Play services from App info; reboot the phone and verify the OS continues working normally and `VibeOSPreinstall` does NOT reinstall them.

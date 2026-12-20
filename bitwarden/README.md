# Passwords (Bitwarden Android) in VibeOS

VibeOS builds the Bitwarden Android password manager (`com.x8bit.bitwarden`, GPL-3.0-only) from pinned upstream source in a container, strips Google services and telemetry, brands it as **Passwords** with a VibeOS v5 adaptive icon (`VibeIcons.Key`), and wires it as the default password manager, passkey manager, and Autofill service (keeping `stavfido2` enabled for NFC security keys).

## Upstream pin & recipe

- **Password manager app**: `https://github.com/bitwarden/android`
  - Tag: `v2026.12.0-bwpm` (`versionName` `2026.12.0`, `versionCode` `22118`)
  - Commit: `ea356b94ff090bde8329fd0a73589deeff7b8d0e`
- **Rust UniFFI SDK**: `https://github.com/bitwarden/sdk-internal`
  - Commit: `569e77563934bc7ad4a2d685c5bce2ed0e95c398` (matches `bitwardenSdk = "4.0.0-10849-569e7756"` in `gradle/libs.versions.toml`)
- **Build recipe**: follows upstream's `fdroid` flavor (`app/build.gradle.kts`, `.github/workflows/build.yml` `publish_fdroid`) and F-Droid's `fdroiddata` MR `!19550` (`metadata/com.x8bit.bitwarden.yml` and `srclibs/bitwarden-sdk.yml`):
  - Deletes `bitwarden_license/` and `crates/bitwarden-wasm-internal/` and strips commercial workspace members (`sdk-patches/0001-*.patch`) so the compiled `libbitwarden_uniffi.so` is strictly GPL-3.0-only.
  - Compiles `bitwarden-uniffi` for `arm64-v8a` (API 28, 16 KB ELF page alignment `-Wl,-z,max-page-size=16384`) using `cargo-ndk@4.1.2`, generates UniFFI Kotlin bindings via `build-schemas.sh`, and publishes `com.bitwarden:sdk-android:LOCAL` to `mavenLocal`.
  - Builds `:app:assembleFdroidRelease` with `localSdk=true` (no Google Play Services, Firebase, Crashlytics, ML Kit, or Play Billing; no GitHub Packages token required).
- **Container**: `vendor/vibeos/docker/bitwarden.Dockerfile` (pinned Debian Bookworm, Temurin JDK 21, Android SDK 37 + build-tools 37.0.0 + NDK 28.2.13676358, Rust 1.99.0 + `aarch64-linux-android` + `cargo-ndk@4.1.2`, running as invoking `UID:GID`).

## Patch series

- `sdk-patches/0001-Build-GPL-3.0-only-workspace-and-publish-sdk-android.patch`: removes non-GPL `bitwarden_license` crates from workspace/PM Cargo manifests and publishes artifactId `sdk-android` from detached HEAD.
- `patches/0001-Configure-F-Droid-build-without-Google-plugins-and-p.patch`: removes `google-services` and `crashlytics` plugins, removes GitHub Packages repo and `:authenticator`, pins `22118` / `2026.12.0`, filters ABIs to `arm64-v8a`, sets `jniLibs.useLegacyPackaging = false` (stored `.so` for AOSP `preprocessed: true`), and disables Google Play `dependenciesInfo`.
- `patches/0002-Remove-Google-Digital-Asset-Links-API-and-disable-re.patch`: replaces `https://digitalassetlinks.googleapis.com/v1/assetlinks:check` with direct `https://<host>/.well-known/assetlinks.json` verification (no redirects, 512 KiB cap, mirroring `StavFido2` `CallerVerifier.kt`), disables periodic background organization event telemetry (`OrganizationEventManagerImpl`), and defaults website favicon loading (`isIconLoadingDisabled`) to `true` (opt-in in Settings > Appearance).
- `patches/0003-Rebrand-app-name-to-Passwords-apply-v5-Key-adaptive-.patch`: sets `@string/app_name` (single string resource, also used by `CredentialProviderService`) to `Passwords`, replaces launcher icons with the VibeOS v5 adaptive icon (`#FF000000` background, `#FFF4ECDB` `VibeIcons.Key` foreground/monochrome), and adds `Based on Bitwarden (GPL-3.0)` on the About screen alongside Bitwarden's copyright notice.
- `patches/0004-Allowlist-VibeOS-Browser-for-FIDO2-passkeys-and-auto.patch`: adds `org.vibeos.browser` (with its pinned release certificate SHA-256 from `vendor/vibeos/prebuilts/browser.txt`) to `fido2_privileged_community.json`, `autofill_service_configuration.xml`, and `BrowserUtil.kt`.

## Default password, passkey, and Autofill wiring

- **Framework RRO (`VibeOSBitwardenFrameworkRes`, priority `956` > `VibeOSStavFido2FrameworkRes` `955`)**:
  - `config_defaultAutofillService`: `com.x8bit.bitwarden/com.x8bit.bitwarden.Autofill.AutofillService`
  - `config_primaryCredentialProviderService`: `com.x8bit.bitwarden/com.x8bit.bitwarden.Autofill.CredentialProviderService`
  - `config_enabledCredentialProviderService`: `com.x8bit.bitwarden/com.x8bit.bitwarden.Autofill.CredentialProviderService` and `org.stavkey.fido2/org.stavkey.fido2.provider.StavCredentialService`
  - `vendor_required_apps_managed_profile`: `org.stavkey.fido2`, `com.x8bit.bitwarden`
  - Accessibility service (`com.x8bit.bitwarden.Accessibility.AccessibilityService`) is **not** enabled by default.
- **Sysconfig (`sysconfig-com.x8bit.bitwarden.xml`)**: sets `initial-package-state stopped="false"` so Autofill and CredentialProviderService are active on first boot before the app is opened.
- **OTA upgrade (`frameworks/base` patch 0093, `vibeos_credman_default_upgrade_v3`)**: runs once per user when `ro.vibeos.credman.default_upgrade=true`. Upgrades users still on the previous stavfido2-only default (or untouched `null`/`null`) to Passwords primary + Autofill with stavfido2 kept enabled. Never overrides explicit "None" (`""`), third-party providers, or any later user choice.

## Building, signing, updating upstream, and re-pinning

### One-time signing key initialization (OpenBao)

Grant the `vibeos` OpenBao policy `create` and `read` on `secret/data/vibeos/bitwarden-key` (matching `secret/data/vibeos/browser-key`), then run:

```bash
./vos bitwarden key-init
```

Copy the printed `cert_sha256` into the last column of `vendor/vibeos/prebuilts/bitwarden.txt`. Keys live only in OpenBao and container `/dev/shm` during signing—never on disk or in git.

### Routine fetch, build, and stage

```bash
./vos bitwarden fetch    # fetches and verifies pinned upstream commits
./vos bitwarden build    # compiles GPL-3.0 SDK + F-Droid APK + source archive
./vos bitwarden stage    # signs with OpenBao key and stages vendor/vibeos-bitwarden/
```

The built unsigned APK and deterministic GPL corresponding-source tarball (`source-<versionName>-<sha[:12]>.tar.gz`) are written to `~/.cache/vibeos/home/bitwarden/`. `tools/release/source-bundle.sh` bundles `bitwarden/` into `<device>-source-<build>.tar.gz`.

### Updating to a newer upstream release

1. Find the latest stable `vYYYY.MM.P-bwpm` tag and commit on `https://github.com/bitwarden/android`, its `versionCode` (from the GitHub Release title / `version_info.json`), and its `bitwardenSdk` commit hash in `gradle/libs.versions.toml`.
2. Update `versionName`, `versionCode`, `tag`, `commit`, and `sdkCommit` in `vendor/vibeos/prebuilts/bitwarden.txt` (temporarily set `sha256` to `PENDING_BUILD`), and update `appVersionCode` / `appVersionName` in `patches/0001-*.patch`.
3. Run `./vos bitwarden fetch` and rebase `patches/*.patch` (and `sdk-patches/*.patch` if needed) onto the new commits (`git format-patch` back into `vendor/vibeos/bitwarden/patches/`). Check `sdk-internal/rust-toolchain.toml` and update `RUST_VERSION` in `docker/bitwarden.Dockerfile` if bumped.
4. Run `./vos bitwarden build` twice from clean `work/` to confirm byte-for-byte reproducibility, pin the printed unsigned APK `sha256` in `vendor/vibeos/prebuilts/bitwarden.txt`, and run `./vos bitwarden stage`.
5. Run `./vos test` and verify `VibeOSBitwarden`, `VibeOSBitwardenFrameworkRes`, `sysconfig-com.x8bit.bitwarden.xml`, and `SettingsProvider` build cleanly for macan.

## On-phone checks

1. **Defaults after OTA and fresh boot**:
   - Open VibeOS Settings > Passwords and accounts: **Password manager** shows `Passwords and 1 more` and **Autofill service** shows `Passwords`.
   - Tap through to AOSP Settings > Passwords, passkeys & accounts: **Preferred service** is `Passwords`; under **Additional services**, `StavFido2` is enabled; Accessibility service for Passwords remains OFF.
   - Verify switching Preferred service to `None` (or another app) persists across a reboot without being reverted by the one-time upgrade.
2. **Launcher & About screen**:
   - Launcher shows **Passwords** with the black-and-cream v5 Key adaptive icon.
   - Open Passwords > Settings > About: shows `Based on Bitwarden (GPL-3.0)` and Bitwarden's copyright notice; "Submit crash logs" is absent.
3. **Server login**:
   - Log in with a test account on your chosen server (`bitwarden.com`, `bitwarden.eu`, or self-hosted). Verify vault syncs normally and website favicons are off by default (Settings > Appearance).
4. **Browser Autofill**:
   - Open VibeOS Browser (`org.vibeos.browser`) to a login form matching a saved vault item; verify Passwords offers inline/dropdown autofill and fills username + password.
5. **Passkeys in Browser & NFC fallback**:
   - On a WebAuthn/passkey test site (e.g. `https://webauthn.io`) in VibeOS Browser, create and authenticate with a passkey stored in **Passwords** (confirms `fido2_privileged_community.json` allows `org.vibeos.browser`).
   - Verify the Credential Manager sheet still offers **StavFido2** for tapping an NFC FIDO2 security key alongside Passwords.

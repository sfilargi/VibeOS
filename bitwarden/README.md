# Passwords (Bitwarden Android) in VibeOS

**Not shipped since 2026-12-24 (owner):** VibePass (`apps/VibePass`) replaced it as the password and
passkey manager and the Autofill service. No product inherits `bitwarden.mk` and `vos release build` no
longer stages it; phones that had it move their settings to VibePass once (SettingsProvider
`CredentialServiceDefaultUpgrade` v4). The recipe below is kept for reference.

VibeOS builds the Bitwarden Android password manager (`com.x8bit.bitwarden`, GPL-3.0-only) from pinned upstream source in a container, strips Google services and telemetry, brands it as **Passwords** with a VibeOS v5 adaptive icon (`VibeIcons.Key`), restyles its UI layer in the VibeOS v5 look (pure black canvas, cream ink/outlines, orange accent, Inter typography, `VibeIcons`), and wires it as the default password manager, passkey manager, and Autofill service (keeping `stavfido2` enabled for NFC security keys).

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
- `patches/0002-Remove-Google-Digital-Asset-Links-API-and-disable-re.patch`: replaces `https://digitalassetlinks.googleapis.com/v1/assetlinks:check` with direct `https://<host>/.well-known/assetlinks.json` verification (no redirects, 512 KiB cap, mirroring VibePass `CallerVerifier.kt`), disables periodic background organization event telemetry (`OrganizationEventManagerImpl`), and defaults website favicon loading (`isIconLoadingDisabled`) to `true` (opt-in in Settings > Appearance).
- `patches/0003-Rebrand-app-name-to-Passwords-apply-v5-Key-adaptive-.patch`: sets `@string/app_name` (single string resource, also used by `CredentialProviderService`) to `Passwords`, replaces launcher icons with the VibeOS v5 adaptive icon (`#FF000000` background, `#FFF4ECDB` `VibeIcons.Key` foreground/monochrome), and adds `Based on Bitwarden (GPL-3.0)` on the About screen alongside Bitwarden's copyright notice.
- `patches/0004-Allowlist-VibeOS-Browser-for-FIDO2-passkeys-and-auto.patch`: adds `org.vibeos.browser` (with its pinned release certificate SHA-256 from `vendor/vibeos/prebuilts/browser.txt`) to `fido2_privileged_community.json`, `autofill_service_configuration.xml`, and `BrowserUtil.kt`.
- `patches/0005-Apply-VibeOS-v5-theme-colors-Inter-typography-shapes.patch`: ports VibeOS v5 tokens (`VibePalette`, `VibeAlpha`, `VibeDimens`, `vibeOutline`, `blackHalo`, `floatingSurface`, `VibePressIndication`) from `vendor/vibeos/ui/design` into `:ui`, maps light/dark/dynamic `BitwardenColorScheme` onto `vibeBitwardenColorScheme` (`#000000` / `#F4ECDB` / `#F26B1F`), disables Material ripples, maps `BitwardenTypography` onto the bundled `inter_variable.ttf` (ExtraLight 200 titles, Light 300 body/controls, SemiBold 600 inline emphasis), and enforces dark edge-to-edge system bars and pure black window backgrounds.
- `patches/0006-Restyle-Bitwarden-platform-and-app-UI-components-in-.patch`: restyles Bitwarden's shared `:ui` and app-level platform components so every upstream screen inherits the v5 look — floating `60 dp` pill `SegmentedTabs` bottom bar with orange numeric badge, `48 dp` circular outlined top-bar buttons with `floatingSurface` halo, exact `60 x 36 dp` `VibeSwitch` with `8 dp` orange dot, cream/orange radio buttons and outlined segmented pills, pure black list rows with `1 dp` cream hairlines (`24 dp` page margin) and `40 dp` `IconBadge` circles, pill buttons, `56 dp` cream FAB with black halo, orange-underlined text fields, and cream-outlined dialogs/bottom sheets/callouts/snackbars.
- `patches/0007-Replace-UI-icons-illustrations-splash-and-Autofill-l.patch`: replaces 72 generic Material/Bitwarden icons with exact stroke paths from `vendor/vibeos/ui/design/src/com/vibeos/ui/icons/VibeIcons.kt` (`1.5 dp` stroke, `#FFF4ECDB`), recolors item-type icons and all 25 `ill_*.xml` illustrations to the v5 black/cream/orange palette, updates splash and Autofill vault-item icons to the v5 Key emblem, replaces `bg_card_gradient` with a black cream-outlined card, and restyles `autofill_remote_view.xml` for pure black Autofill dropdowns.
- `patches/0008-Update-UI-unit-tests-for-VibeOS-v5-and-add-Robolectr.patch`: updates upstream UI unit tests (`ColorExtensionsTest`, `BitwardenRemoteViewsTest`, `InlinePresentationSpecExtensionsTest`, `PlanScreenTest`, `VaultItemScreenTest`) for VibeOS v5 colors and 24 dp page margins, and adds `VibeV5ScreenshotsTest` rendering 30 screens at `1272x2800 / 480 dpi` when `VIBEOS_SCREENSHOTS_DIR` is set.
- `patches/0009-Hide-Theme-and-Dynamic-colors-rows-in-Appearance-set.patch`: hides the no-op **Theme** and **Use dynamic colors** rows in `Settings > Appearance` via upstream's conditional-row pattern (`isThemeSupported = false`, `isDynamicColorsSupported = false` in `AppearanceViewModel` / `AppearanceScreen`), keeping **Language** and **Show website icons**, and updates `AppearanceScreenTest`, `AppearanceViewModelTest`, and `VibeV5ScreenshotsTest`.

## VibeOS v5 restyle notes & intentional deviations

- **Shared-layer architecture**: All v5 changes live in Bitwarden's `:ui` theme, `:ui` platform components, app-level shared components (`BitwardenListItem`, `BitwardenGroupItem`, `EnvironmentSelector`, unlock dialogs), drawables, and `autofill_remote_view.xml` so upstream's screen structure, navigation, and business logic stay untouched (except hiding the two no-op Appearance rows in Patch 0009).
- **Always-dark v5 palette**: Light, Dark, and Dynamic color schemes all resolve to `vibeBitwardenColorScheme`. The **Theme** and **Use dynamic colors** rows are hidden on `Settings > Appearance` (no dead controls) while **Language** and **Show website icons** remain active.
- **Uppercase vault section headers**: `BitwardenListHeaderText` retains `.uppercase()` on vault section labels (`TOTP`, `FAVORITES`, `TYPES`, `MY FOLDERS`) to preserve upstream `VaultScreenTest` semantics.
- **Landing wordmark & item-type icons**: The landing screen retains Bitwarden's wordmark recolored in cream `#F4ECDB`; vault item-type icons (card, ID, SSH key, passkey) and user-enabled website favicons are kept distinct while harmonized to cream ink.
- **No Material ripple**: `LocalRippleConfiguration` is `null` and `LocalIndication` is `VibePressIndication` (0.55 alpha flash on press, matching `vendor/vibeos/ui/design`).

### Re-running UI tests & 30-screen Robolectric screenshots

Inside the `vibeos-bitwarden` container against a patched `work/android` tree:

```bash
# Unit tests (:ui 201/201; :app 7659/7663 — the 4 remaining are intentional Patch 0002 defaults)
./gradlew --no-daemon :ui:testDebugUnitTest :app:testFdroidDebugUnitTest

# Capture all 30 screens at 1272x2800 / 480 dpi
VIBEOS_SCREENSHOTS_DIR=/home/builder/bitwarden/screenshots \
  ./gradlew --no-daemon :app:testFdroidDebugUnitTest \
    --tests "com.x8bit.bitwarden.ui.VibeV5ScreenshotsTest" --rerun
```

## Default password, passkey, and Autofill wiring

- **Framework RRO (`VibeOSBitwardenFrameworkRes`, priority `956` > `VibeOSVibePassFrameworkRes` `955`)**:
  - `config_defaultAutofillService`: `com.x8bit.bitwarden/com.x8bit.bitwarden.Autofill.AutofillService`
  - `config_primaryCredentialProviderService`: `com.x8bit.bitwarden/com.x8bit.bitwarden.Autofill.CredentialProviderService`
  - `config_enabledCredentialProviderService`: `com.x8bit.bitwarden/com.x8bit.bitwarden.Autofill.CredentialProviderService` and `org.vibeos.vibepass/org.vibeos.vibepass.provider.VibePassCredentialService`
  - `vendor_required_apps_managed_profile`: `org.vibeos.vibepass`, `com.x8bit.bitwarden`
  - Accessibility service (`com.x8bit.bitwarden.Accessibility.AccessibilityService`) is **not** enabled by default.
- **Sysconfig (`sysconfig-com.x8bit.bitwarden.xml`)**: sets `initial-package-state stopped="false"` so Autofill and CredentialProviderService are active on first boot before the app is opened.
- **OTA upgrade (`frameworks/base` patch 0093, `vibeos_credman_default_upgrade_v3`)**: runs once per user when `ro.vibeos.credman.default_upgrade=true`. Upgrades users still on the previous stavfido2-only default (or untouched `null`/`null`) to Passwords primary + Autofill with stavfido2 kept enabled. Never overrides explicit "None" (`""`), third-party providers, or any later user choice. stavfido2 is now VibePass: patch 0197 renames the stored component in `credential_service` / `credential_service_primary` on every boot (idempotent).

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
   - Tap through to AOSP Settings > Passwords, passkeys & accounts: **Preferred service** is `Passwords`; under **Additional services**, `VibePass` is enabled; Accessibility service for Passwords remains OFF.
   - Verify switching Preferred service to `None` (or another app) persists across a reboot without being reverted by the one-time upgrade.
2. **Launcher, splash & onboarding / login**:
   - Launcher shows **Passwords** with the black-and-cream v5 Key adaptive icon; cold-launch splash screen renders the cream Key icon on pure black `#000000` with no white flash.
   - Landing screen shows cream wordmark, orange `bitwarden.com` environment picker, `VibeSwitch` for Remember email, and filled cream **Continue** pill button.
   - Tap the server selector (`Self-hosted`): verify Settings screen shows black canvas, orange-underlined focused URL fields, and cream-outlined **Choose system certificate** button.
   - Proceed to Master Password and Two-Step Login (Authenticator app): verify cream/orange `ill_authenticator` illustration, outlined circular header buttons, and zero Material ripples on tap (subtle alpha flash only).
3. **Unlock (PIN & Biometric)**:
   - Lock the vault and reopen: verify `Verify PIN` aligns with the `24 dp` margin, PIN entry field underlines in orange on focus, and **Use biometrics to unlock** renders as a cream-outlined pill button.
   - Trigger biometric prompt and verify unlock returns smoothly to the vault.
4. **Vault list, search, folders & floating navigation**:
   - Verify **My vault** shows pure black background, `40 dp` circular `IconBadge` rows, `1 dp` subtle cream hairlines, `56 dp` solid cream `+` FAB with black halo, and `60 dp` floating pill bottom bar (`My vault | Send | Generator | Settings`) with filled cream active tab.
   - Open **Search**: verify `48 dp` cream-outlined search pill and matching results list.
   - Open **My folders** and create/edit a folder: verify pure black list, cream-outlined header buttons, and Save action.
5. **Item view & edit (every item type)**:
   - Open and edit one **Login** (with TOTP code + passkey), **Card**, **Identity**, **Secure note**, and **SSH key**: verify monospace secret fields, cream-outlined copy/visibility icons, orange links ("Check password for data breaches", "+ Add website"), and no FAB overlap when scrolling to the bottom of long items.
6. **Password generator**:
   - Switch to **Generator**: verify cream-outlined segmented pill (`Password | Passphrase | Username`), generated password card with regenerate/copy icons, `VibeSwitch` toggles with orange active dots, orange/cream length slider, and spaced `-` / `+` circular stepper buttons.
7. **Send**:
   - Switch to **Send** and create a Text Send: verify `40 dp` `IconBadge` type rows, Send list rows, and pure black Send editor with `VibeSwitch` and dropdowns.
8. **Settings, dialogs & About**:
   - Open **Settings**, **Account security**, **Appearance**, and **About**: verify `40 dp` `IconBadge` settings rows, `VibeSwitch` toggles, cream-outlined **Session timeout** selection dialog with cream/orange radio buttons, **Appearance** shows only **Language** and **Show website icons** (no **Theme** or **Use dynamic colors** rows) with website favicons off by default, `Based on Bitwarden (GPL-3.0)` on About, and no "Submit crash logs" row.
9. **Browser Autofill (dropdown, inline & selection screen)**:
   - Open VibeOS Browser (`org.vibeos.browser`) to a login form matching a saved vault item: verify Autofill dropdown (`autofill_remote_view.xml`) renders pure black with cream title, muted cream subtitle, and cream/key icons; verify inline keyboard suggestion chips show cream icons.
   - Tap "Go to my vault" / "Vault is locked" to open the Autofill selection screen: verify `Items for <domain>` renders in v5 with black canvas and `IconBadge` rows and fills username + password on tap.
10. **Credential Manager passkeys & NFC fallback**:
    - On a WebAuthn/passkey test site (e.g. `https://webauthn.io`) in VibeOS Browser, create and authenticate with a passkey stored in **Passwords**: verify the Bitwarden passkey creation/selection screens render in v5 (`#000000`, cream outlines, `IconBadge` rows) and complete authentication cleanly.
    - Verify the Credential Manager sheet still offers **VibePass** for tapping an NFC FIDO2 security key alongside Passwords.

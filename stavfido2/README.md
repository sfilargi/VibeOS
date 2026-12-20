# stavfido2 — NFC FIDO2 Credential Manager Provider on VibeOS

VibeOS ships **stavfido2** (`org.stavkey.fido2`, **GPL-3.0-only**), an Android
Credential Manager provider for FIDO2/WebAuthn and CTAP1/U2F security keys over
NFC, built from source inside the AOSP 17 tree with no Google Play Services and
no Gradle / network fetches during the platform build.

## Where it lives

- **Upstream source (pinned in `vendor/vibeos/vibeos.xml`)**:
  - Path: `packages/apps/StavFido2`
  - Remote: `github` (`https://github.com/sfilargi`), repo `stavfido2`
  - Pinned commit: `418d68d277f5acce568db55b43f68aa81d1a3100` (`0.1.2`, `versionCode 3`; 0.1.2 drops the launcher icon: `MainActivity` is the provider's `android:settingsActivity`, opened from Settings > Passwords & passkeys)
  - Upstream repo is never modified directly; all VibeOS changes live as patches
    in `vendor/vibeos/patches/packages/apps/StavFido2/` and are applied by `./vos patch`.
- **VibeOS patches (`vendor/vibeos/patches/packages/apps/StavFido2/`)**:
  - `0001-Add-Android.bp-and-Soong-manifest-attributes-for-AOS.patch`: adds
    `Android.bp` (Soong build + `SPDX-license-identifier-GPL-3.0-only` license
    metadata pointing to `LICENSE`) and adds `package="org.stavkey.fido2"`,
    `android:versionCode="3"`, and `android:versionName="0.1.2"` to
    `app/src/main/AndroidManifest.xml` (replacing Gradle `namespace` /
    `defaultConfig`).
  - `0002-Allowlist-VibeOS-Browser-in-privileged_apps.json.patch`: appends
    `org.vibeos.browser` with its pinned OpenBao release certificate SHA-256
    (`A1:2D:EB:CB:46:D2:49:F7:AA:A6:69:C9:41:7E:BF:6D:26:00:44:C2:39:53:D5:3F:86:E8:52:49:0C:A5:0D:DD`,
    matching `vendor/vibeos/prebuilts/browser.txt`) to
    `app/src/main/res/raw/privileged_apps.json`, keeping every upstream entry
    intact.
- **VibeOS integration (`vendor/vibeos/stavfido2/`)**:
  - `stavfido2.mk`: included from `vendor/vibeos/config/common.mk` (so every
    VibeOS product ships it) and sets
    `ro.vibeos.credman.default_upgrade=true`.
  - `Android.bp`: defines `VibeOSStavFido2FrameworkRes` and
    `sysconfig-org.stavkey.fido2.xml`.
  - `framework-res/`: static RRO targeting `android` (`priority="955"`) that
    sets `config_enabledCredentialProviderService` and
    `config_primaryCredentialProviderService` to
    `org.stavkey.fido2/org.stavkey.fido2.provider.StavCredentialService`, and
    adds `org.stavkey.fido2` to `vendor_required_apps_managed_profile` so Work
    Profiles retain `StavFido2` during managed profile provisioning.
  - `sysconfig-org.stavkey.fido2.xml`: installs to
    `/product/etc/sysconfig/sysconfig-org.stavkey.fido2.xml` with
    `<initial-package-state package="org.stavkey.fido2" stopped="false" />`.
  - `vendor/vibeos/patches/frameworks/base/0048-SettingsProvider-optional-one-time-default-credentia.patch`:
    gated one-time per-user `SettingsProvider` upgrade step (controlled by
    `ro.vibeos.credman.default_upgrade=true`, inert on non-VibeOS builds) so
    devices reaching Release 18 by OTA from Release 17 enable stavfido2 once
    per user if and only if both `credential_service` and
    `credential_service_primary` are still null/empty.
  - `tests/run.sh`: host JVM runner executing all 67 upstream Kotlin unit tests
    (`CborTest`, `AuthDataTest`, `PinProtocolTest`, `FramerTest`, `OptionsTest`,
    `AssetLinksTest`, `EngineTest`) against the AOSP tree's `kotlinc` and JDK 21;
    and `tests/run_upgrade_tests.sh` / `tests/CredentialServiceDefaultUpgradeTest.java`
    exercising `CredentialServiceDefaultUpgrade.java` directly on the host JVM;
    both wired into `./vos test` via
    `vendor/vibeos/tools/vblobs/tests/test_stavfido2.py`.
- **GPL corresponding-source bundling**:
  - Listed in `vendor/vibeos/tools/release/gpl-sources.txt` as
    `packages/apps/StavFido2  GPL-3.0-only`, and carries Soong `package` /
    `license` metadata so `product/etc/NOTICE.xml.gz`, `meta_lic`, and
    `tools/release/source_bundle.py` always include its exact source and patches
    in `<device>-source-<build>.tar.gz`.

## Build, signing, permissions, and SELinux

- **Install location**: `/product/app/StavFido2/StavFido2.apk`
  (`product_specific: true`, non-privileged).
- **Dependencies** (all from AOSP 17 prebuilts/external, no network fetches):
  - `androidx.credentials_credentials` (`1.7.0-alpha03` in `prebuilts/sdk/current/androidx/`)
  - `androidx.core_core-ktx` (`1.20.0-alpha01`)
  - `androidx.appcompat_appcompat` (`1.8.0-rc01`)
  - `androidx.activity_activity` (`1.14.0-alpha02`)
  - `com.google.android.material_material` (`1.14.0` in `prebuilts/sdk/current/extras/material-design-x/`)
  - `kotlinx_coroutines` + `kotlinx_coroutines_android` (`external/kotlinx.coroutines`)
- **Signing**: omits `certificate` in `Android.bp` (so unsigned builds use
  AOSP `testkey` and `vos release sign` re-signs it with VibeOS `releasekey`).
  It does **not** use the platform certificate and does **not** use the
  standalone StavStore release key.
- **Permissions**: only normal permissions (`android.permission.NFC`,
  `android.permission.INTERNET`, plus transitive normal permissions from
  `androidx.biometric` / `androidx.core`). No privileged permissions, no
  `privapp-permissions` allowlist, no `platform_apis`, and no custom SELinux
  rules (runs in `untrusted_app` with `targetSdkVersion=37`).

## How it is enabled by default (and upgrade behaviour)

- AOSP 17's `SettingsProvider` (`SettingsProvider.java` upgrades v216 and v219)
  initializes `Settings.Secure.CREDENTIAL_SERVICE` from
  `com.android.internal.R.array.config_enabledCredentialProviderService` and
  `Settings.Secure.CREDENTIAL_SERVICE_PRIMARY` from
  `com.android.internal.R.array.config_primaryCredentialProviderService` whenever
  those settings are `null` (first boot and every newly created user, work
  profile, or private space).
- `VibeOSStavFido2FrameworkRes` overlays both arrays to
  `org.stavkey.fido2/org.stavkey.fido2.provider.StavCredentialService`.
  Setting both is required by AOSP 17's Settings UI
  (`CredentialManagerPreferenceController.isHiddenDueToNoProviderSet()` hides
  the Additional services toggle list whenever there is no top/preferred
  provider).
- Users remain in full control in **Settings > Passwords, passkeys & accounts**:
  - Tap **Change** on Preferred service to select **None** (disables stavfido2)
    or another installed password manager (e.g., Bitwarden / KeePassDX).
  - When another app is chosen as Preferred service, stavfido2 stays available
    as an independent switch under **Additional services** so both can run side
    by side.
- **Upgrade from Release 17 / Release 18 (OTA)**:
  - Existing users' `SettingsProvider` databases are already at AOSP version
    238, so v216/v219 do not re-run on OTA upgrade.
  - Instead, `SettingsProvider`'s `UpgradeController.upgradeIfNeededLocked()`
    runs VibeOS-gated one-time per-user migrations (enabled only when
    `ro.vibeos.credman.default_upgrade=true`; AOSP `SETTINGS_VERSION` remains
    `238` so future upstream AOSP upgrades never collide):
    - **v1 (`vibeos_credman_default_upgrade_v1`)** on OTA from Release 17 (or
      first boot):
      - If the user has a third-party Autofill-only provider in
        `autofill_service` (excluding CredMan placeholders) while
        `credential_service` and `credential_service_primary` are null or blank,
        it populates **only** `credential_service` so stavfido2 is enabled as an
        independently toggleable *Additional service* while keeping the user's
        Autofill app as *Preferred service*.
      - Otherwise, if and only if **both** `credential_service` and
        `credential_service_primary` are strictly `null` (never set; an explicit
        `""` **None** choice on Release 17 is left alone), it populates both
        from `config_enabledCredentialProviderService` and
        `config_primaryCredentialProviderService` via
        `insertSettingOverrideableByRestoreLocked`.
      - If either setting is already set (another provider, explicit **None**,
        or first-boot v216/v219 defaults), both settings are left untouched.
      - Records both `vibeos_credman_default_upgrade_v1=1` and
        `vibeos_credman_default_upgrade_v2=1`.
    - **v2 (`vibeos_credman_default_upgrade_v2`)** on OTA from Release 18:
      - Repairs any Release 18 Autofill-only user whose `credential_service_primary`
        was written to `org.stavkey.fido2/...` by Release 18's v1 step by
        clearing `credential_service_primary` to `""` while keeping
        `credential_service` intact so stavfido2 is cleanly toggleable under
        *Additional services*, and records `vibeos_credman_default_upgrade_v2=1`.
  - **Work Profiles**: `vendor_required_apps_managed_profile` keeps
    `org.stavkey.fido2` installed in newly provisioned Work Profiles (and on
    OTA from Release 17). For a Work Profile already provisioned on Release 18
    before this overlay entry existed, run
    `adb shell pm install-existing --user <work_user_id> org.stavkey.fido2` to
    re-enable it.
  - **If stavfido2 was previously installed from StavStore**: because the
    StavStore APK was signed with its standalone key while VibeOS signs the
    system app with VibeOS `releasekey`, uninstall the StavStore copy
    (`adb uninstall org.stavkey.fido2` or via Settings > Apps) before or after
    upgrading so Android uses the VibeOS system copy.

## How to update the upstream pin

1. In `vendor/vibeos/vibeos.xml`, update `revision="..."` on the
   `packages/apps/StavFido2` `<project>` element to the new 40-hex commit SHA
   from `https://github.com/sfilargi/stavfido2`.
2. Update `EXPECTED_REV` in `vendor/vibeos/tools/vblobs/tests/test_stavfido2.py`.
3. If `versionCode` or `versionName` changed in upstream `app/build.gradle.kts`,
   update `vendor/vibeos/patches/packages/apps/StavFido2/0001-*.patch` to match.
4. Rebase or re-export the patches in
   `vendor/vibeos/patches/packages/apps/StavFido2/` against the new upstream
   commit (`git format-patch --zero-commit`), run `./vos patch`, rebuild
   `StavFido2`, and run `./vos test`.
5. If `vendor/vibeos/prebuilts/browser.txt` ever rotates VibeOS Browser's
   signing key, update `org.vibeos.browser`'s `cert_fingerprint_sha256` in
   `0002-Allowlist-VibeOS-Browser-in-privileged_apps.json.patch` (`./vos test`
   enforces that they stay in sync).

## Deviations from upstream and exclusions

- **Built with Soong against AOSP 17 prebuilts** instead of Gradle: uses
  AOSP's `androidx.credentials` `1.7.0-alpha03` (vs `1.6.0`), `core-ktx`
  `1.20.0-alpha01` (vs `1.19.1`), `appcompat` `1.8.0-rc01` (vs `1.8.0`), and
  `material` `1.14.0` (exact match). No Kotlin source changes were required.
- **`org.vibeos.browser` added to `privileged_apps.json`** (patch 0002):
  preserves stavfido2's allowlist + certificate-pinning security model while
  allowing VibeOS Browser to pass web origins once the browser CredMan track
  lands.
- **No StavStore release signing**: signed with VibeOS `releasekey` and updated
  with VibeOS OTAs.
- **Host tests**: all 67 upstream JVM unit tests (`UnitTests.kt` + `EngineTest.kt`)
  run in `./vos test`. Android UI / NFC hardware paths (`NfcRequestActivity`,
  `NfcTransport`, `StavCredentialService`) still require on-phone verification.

## On-phone checks

1. Verify system installation, signature, non-stopped state, and permissions:
   ```sh
   adb shell dumpsys package org.stavkey.fido2 | grep -E "codePath=|versionCode=|versionName=|pkgFlags=|stopped=|granted=true"
   # Expected:
   #   codePath=/product/app/StavFido2
   #   versionCode=2 minSdk=34 targetSdk=37
   #   versionName=0.1.2
   #   pkgFlags=[ SYSTEM ... ]   (NOT PRIVILEGED)
   #   stopped=false
   #   android.permission.NFC: granted=true
   #   android.permission.INTERNET: granted=true
   ```

2. Verify static overlay, upgrade gate/marker, and default Credential Manager
   provider settings (both on fresh flash / new user and on OTA upgrade from
   Release 17 when no provider was previously chosen):
   ```sh
   adb shell getprop ro.vibeos.credman.default_upgrade
   # Expected: true

   adb shell cmd overlay list android | grep org.vibeos.overlay.stavfido2.android
   # Expected: [x] org.vibeos.overlay.stavfido2.android

   adb shell settings get secure vibeos_credman_default_upgrade_v1
   # Expected: 1

   adb shell settings get secure vibeos_credman_default_upgrade_v2
   # Expected: 1

   adb shell settings get secure credential_service
   # Expected: org.stavkey.fido2/org.stavkey.fido2.provider.StavCredentialService

   adb shell settings get secure credential_service_primary
   # Expected: org.stavkey.fido2/org.stavkey.fido2.provider.StavCredentialService
   ```

   If a Work Profile exists (`adb shell pm list users`), verify `org.stavkey.fido2`
   remains installed there:
   ```sh
   adb shell pm list packages --user <work_user_id> org.stavkey.fido2
   # Expected: package:org.stavkey.fido2
   ```

3. Verify Settings UI switchability and that turning it off survives reboot:
   - Open **Settings > Passwords, passkeys & accounts**.
   - Expected: **stavfido2** ("FIDO2 security keys over NFC") appears as the
     active preferred service.
   - Tap **Change** -> choose **None** -> verify `settings get secure credential_service`
     and `credential_service_primary` become empty (`""` or `null`), then reboot
     and verify both remain empty (`vibeos_credman_default_upgrade_v1` stays `1`
     and the one-time migration does NOT re-enable stavfido2). Then switch back
     to **stavfido2**.
   - If another password manager is installed, pick it as Preferred service and
     verify **stavfido2** can be toggled on/off independently under **Additional
     services**.

4. Verify zero SELinux denials:
   ```sh
   adb shell dmesg | grep -i "avc:.*stavkey\|avc:.*fido2" || echo "no denials"
   # Expected: no denials
   ```

5. End-to-end FIDO2 NFC key tests (with NFC turned on and the owner's security
   keys, both PIN-protected and PIN-less):
   - **Firefox**:
     1. Open `https://webauthn.io` (or `https://demo.yubico.com/webauthn-technical/registration`).
     2. Register a new passkey/security key -> Android Credential Manager
        selector shows **Security key (NFC)** (`stavfido2`).
     3. Select **Security key (NFC)** -> hold the key against the back of the
        phone -> enter PIN if prompted (test lifting the key while entering PIN
        and re-tapping) -> registration succeeds.
     4. Sign in on the same site -> choose **Security key (NFC)** -> tap key ->
        authentication succeeds (and account picker appears if multiple
        discoverable credentials exist).
   - **VibeOS Browser** (once the browser CredMan track lands):
     1. Repeat registration and sign-in on `https://webauthn.io` in
        `org.vibeos.browser`.
     2. Expected: `CallerVerifier` accepts `org.vibeos.browser` via the
        allowlisted certificate fingerprint (no `"is not a recognised browser"`
        error in `adb logcat -s NfcRequestActivity`), and both create and get
        succeed end-to-end.

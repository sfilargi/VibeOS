# VibeOS Browser: GMS-Independent WebAuthn via Android Credential Manager (r18-browser-credman)

## What was implemented
- **Browser patch 0006** (`dev1:/home/localadmin/scratch/idium-wt/credman`, branch `credman`):
  - `src-overlay/chrome/browser/webauthn/android/java/src/org/chromium/chrome/browser/webauthn/BrowserCredManUiRecommender.java`: `@ServiceImpl(CredManUiRecommender.class)` recommending platform Credential Manager UI (`CredManSupport.FULL_UNLESS_INAPPLICABLE` / `Barrier.Mode.ONLY_CRED_MAN`) when Google Play Services is unavailable, while preserving upstream `PARALLEL_WITH_FIDO_2` when Play Services is present.
  - `CredManSupportProvider.java`: adds `supportsCredManWithoutGms()` (`getAndroidVersion() >= Build.VERSION_CODES.VANILLA_ICE_CREAM`, API 35+) and bypasses the GMSCore minimum version check when true.
  - `AuthenticatorImpl.java`: adds `canUsePlatformCredManWithoutGms()` and uses it in `hasCredentialBackend()` and `couldSupportConditionalMediation()`.
  - `Fido2CredentialRequest.java`:
    - Routes non-discoverable `create()` requests (`residentKey == DISCOURAGED` or `authenticatorSelection == null`) to Credential Manager when `!mPlayServicesAvailable` in `ONLY_CRED_MAN` mode (required for FIDO2 security keys such as `stavfido2`).
    - Gates `mCredManHelper.setNoCredentialsFallback(...)` on `mPlayServicesAvailable` so `GetCredentialException.TYPE_NO_CREDENTIAL` returns `NOT_ALLOWED_ERROR` cleanly instead of attempting to call missing Play Services FIDO2.
  - All Chromium native origin, RP ID, related-origin, cross-origin, and visibility checks remain unchanged. Requests pass `origin` (`builder.setOrigin(...)`) and SHA-256 `clientDataHash` as a privileged browser (`CREDENTIAL_MANAGER_SET_ORIGIN`, already declared in Chrome's `AndroidManifest.xml`).
  - `src-overlay/components/webauthn/android/junit/src/org/chromium/components/webauthn/cred_man/GmsIndependentCredManRobolectricTest.java`: 12 Robolectric unit tests wired into `//components/webauthn/android:junit` (`components_junit_tests`).
- **Release APK #6**: `dev1:/scratch/idium/apks/06-browser-credman/ChromePublic.apk` (`org.vibeos.browser`, `160.0.8195.35`, `versionCode 819503504`, `arm64-v8a`, `targetSdk 37`, sha256 `e156385698f03fda7e33103e282193269bef83e2c20b761903e1b2553973357c`).
- **VibeOS pin & source bundle**:
  - Pinned APK #6 in `vendor/vibeos/prebuilts/browser.txt` (re-signed on release by `vos browser stage` with OpenBao `secret/vibeos/browser-key`, cert sha256 `a12debcb46d249f7aaa669c9417ebf6d260044c23953d53f86e852490ca50ddd`).
  - Updated `vendor/vibeos/tools/release/fetch-browser-source.sh` default worktree to `/home/localadmin/scratch/idium-wt/credman` so `vos browser fetch-source` bundles patch 0006 and overlay sources.
  - Expanded host tests in `vendor/vibeos/tools/vblobs/tests/test_browser.py`.

## Deviations and design choices
1. **Clean-room implementation**: Guided conceptually by GrapheneOS Vanadium patches 0223/0245/0252 (GPL-2.0-only, read-only reference), written independently under Chromium's BSD license.
2. **`rkDiscouraged` gated on `!mPlayServicesAvailable`**: Unlike Vanadium patch 0252 (which drops `!rkDiscouraged` unconditionally), our patch uses `(!rkDiscouraged || !mPlayServicesAvailable)`. On VibeOS (no GMS), `!mPlayServicesAvailable` is always true so all `residentKey` values route to CredMan; when Play Services is present (including upstream Chromium's `testMakeCredential_rkDiscouraged_goesToPlayServices`), upstream behaviour is preserved.
3. **Additional `mPlayServicesAvailable` guard on `setNoCredentialsFallback`**: Upstream `Fido2CredentialRequest.java` set a Play Services `maybeDispatchGetAssertionRequest` fallback unconditionally in `WebauthnMode.CHROME`, which would try to bind to nonexistent GMSCore on `TYPE_NO_CREDENTIAL`. Gating it on `&& mPlayServicesAvailable` avoids that failure mode.
4. **No AOSP framework allowlist change needed**: AOSP `CredentialManagerService` only enforces `android.permission.CREDENTIAL_MANAGER_SET_ORIGIN` (`normal` protection level, already declared by `org.vibeos.browser`). Origin verification happens inside each Credential Manager provider via Jetpack `CallingAppInfo.getOrigin(privilegedAllowlist)`.

## Credential Provider Allowlist Requirement
Providers that verify browser origins via `androidx.credentials.provider.CallingAppInfo.getOrigin(privilegedAllowlist)` (including `stavfido2`, `org.stavkey.fido2`, in `app/src/main/res/raw/privileged_apps.json`) must include VibeOS Browser's package and release signing certificate SHA-256 fingerprint:

```json
{
  "type": "android",
  "info": {
    "package_name": "org.vibeos.browser",
    "signatures": [
      {
        "build": "release",
        "cert_fingerprint_sha256": "A1:2D:EB:CB:46:D2:49:F7:AA:A6:69:C9:41:7E:BF:6D:26:00:44:C2:39:53:D5:3F:86:E8:52:49:0C:A5:0D:DD"
      }
    ]
  }
}
```

`"build": "release"` is accepted by `androidx.credentials` on both `user` and `userdebug` OS builds.

Note: In VibeOS, the in-tree `packages/apps/StavFido2` port already includes `vendor/vibeos/patches/packages/apps/StavFido2/0002-Allowlist-VibeOS-Browser-in-privileged_apps.json.patch` matching this exact package and fingerprint (cross-checked by `test_stavfido2.py`). Upstream `stavfido2` and third-party providers (e.g. Bitwarden, Proton Pass, KeePassDX) still need this entry (or user-configured custom privileged browser allowlisting where supported).

## Left out and why
- **Android < 15 (API <= 34)**: Explicitly gated to Android 15+ (`Build.VERSION_CODES.VANILLA_ICE_CREAM`), matching the track requirement and Vanadium's compatibility gate. VibeOS macan runs Android 17 (API 37).
- **Secure Payment Confirmation (`isPaymentCredentialCreation` / `payment != null`)**: Left on upstream's Play Services guard because SPC is not defined in Android Credential Manager.
- **Updating `stavfido2` or third-party provider APKs**: Outside the VibeOS/Browser repositories; requires adding the JSON entry above to `stavfido2`'s `app/src/main/res/raw/privileged_apps.json` and republishing `stavfido2`.

## On-phone verification checks

1. **Verify Browser package, version, signature, and `CREDENTIAL_MANAGER_SET_ORIGIN` grant**:
   ```sh
   adb shell dumpsys package org.vibeos.browser | grep -E "versionCode=|versionName=|CREDENTIAL_MANAGER_SET_ORIGIN|signatures:"
   ```
   Expected:
   - `versionCode=819503504`
   - `versionName=160.0.8195.35`
   - `android.permission.CREDENTIAL_MANAGER_SET_ORIGIN: granted=true`

2. **Verify signing certificate SHA-256 matches the allowlist entry**:
   ```sh
   adb shell pm path org.vibeos.browser
   # Pull or inspect APK cert with apksigner verify --print-certs:
   # Signer #1 certificate SHA-256 digest: a12debcb46d249f7aaa669c9417ebf6d260044c23953d53f86e852490ca50ddd
   ```

3. **Verify Credential Manager service and enabled provider (`stavfido2`)**:
   ```sh
   adb shell dumpsys credential | grep -E "org.stavkey.fido2|Enabled|Provider"
   ```
   Expected: `org.stavkey.fido2` listed as an enabled credential provider (Settings -> Passwords, passkeys & accounts).

4. **End-to-end WebAuthn test in VibeOS Browser (after updating `stavfido2` `privileged_apps.json`)**:
   - Open `https://webauthn.io` in Browser (`org.vibeos.browser`).
   - Run **Register** with default settings (`residentKey=discouraged`, non-discoverable) and with **Discoverable Credential = Required**:
     - Expected: Android Credential Manager sheet opens and offers `stavfido2` ("Security key (NFC)"); tapping NFC FIDO2 key succeeds without GMS.
   - Run **Authenticate** (both with `allowCredentials` and discoverable passkey):
     - Expected: Android Credential Manager sheet opens, `stavfido2` verifies `org.vibeos.browser` origin `https://webauthn.io` and signs over Chromium's `clientDataHash`; authentication succeeds.
   - Inspect logcat during both flows:
     ```sh
     adb logcat -d | grep -E "ChromiumWebauthn|CredMan|StavCredential|CallerVerifier"
     ```
     Expected: `CredManSupportProvider: Support is 1` (`FULL_UNLESS_INAPPLICABLE`), `Barrier mode is 1` (`ONLY_CRED_MAN`), no `CallerRejected` errors from `stavfido2`, and no attempts to call Play Services FIDO2.
   - Negative check (no providers enabled): temporarily disable all credential providers and trigger `navigator.credentials.get({ publicKey: ... })`.
     - Expected: Promise rejects cleanly with `NotAllowedError` (no crash or GMS binder call).

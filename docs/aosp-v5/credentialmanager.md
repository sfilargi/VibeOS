# CredentialManager — VibeOS v5

AOSP `frameworks/base/packages/CredentialManager` (`com.android.credentialmanager`) renders the system bottom sheets for choosing and creating passwords, passkeys, and federated sign-ins, working with VibeOS's default **Passwords** (Bitwarden) and **stavfido2** (NFC FIDO2 security key) credential providers.

## Screens covered
1. **Theme & Window Chrome** (`VibeCredentialTheme.kt`, `res/values/themes.xml`):
   - Replaced dynamic `PlatformTheme` in `CredentialSelectorActivity` with fixed VibeOS v5 `VibeCredentialTheme` (`#000000` pure black, `#F4ECDB` cream ink, `#B3F4ECDB` muted subtitles, `#59F4ECDB` hairlines, `#F26B1F` orange accent), Inter ExtraLight/Light typography, zero Material ripples (`LocalRippleConfiguration provides null`), and flat `VibePressIndication`.
   - Dark status/navigation bar flags (`windowLightStatusBar=false`, `windowLightNavigationBar=false`, `forceDarkAllowed=false`).
2. **Bottom Sheet & Cards** (`BottomSheet.kt`, `Cards.kt`, `Entry.kt`, `ConfirmButton.kt`, `ActionButton.kt`, `SnackBar.kt`):
   - Pure `#000000` modal bottom sheet with `1.5 dp` `#F4ECDB` cream top-rounded (`28 dp`) outline, `0 dp` tonal elevation, `60%` black scrim.
   - `CredentialContainerCard` with `1.5 dp` `#59F4ECDB` quiet cream outline (`16 dp` radius) on pure black.
   - Replaced Material3 `SuggestionChip` entries with pure-black `Entry` / `ActionEntry` rows featuring `40 dp` cream-outlined circular icon badges, Inter Light labels, `#F26B1F` orange lock badge on locked provider vaults (e.g. locked Bitwarden "Passwords"), and `MoreOptionTopAppBar` with a `48 dp` circular cream-outlined back/close button.
   - `ConfirmButton` restyled as a filled `#F4ECDB` cream pill (`#000000` text); `ActionButton` restyled as a cream-outlined `#000000` pill (`#F4ECDB` text); `ToggleVisibilityButton` migrated off Material2 to Material3 with `#F4ECDB` tint.
   - Floating `Snackbar` (remote-only, empty unlocked auth, cancellation) restyled with `#000000` fill, `1.5 dp` `#F4ECDB` outline, and `#F26B1F` orange action label.
3. **Autofill RemoteViews Dropdown** (`res/values/colors.xml`, `styles.xml`, `credman_dropdown_*.xml`, `fill_dialog_dynamic_list_item_*.xml`):
   - Restyled to `#000000` surface, `#59F4ECDB` border, `#F4ECDB` / `#B3F4ECDB` text, `sans-serif-light` (no `google-sans*`).

## How to reach on the phone
- **Sign in with passkey/password**: open Browser (`webauthn.io` or any site with saved credentials) or an app using AndroidX `CredentialManager.getCredential()`.
- **Create passkey / save password**: register a new passkey or save a password (`CredentialManager.createCredential()`), and tap **More options** to switch between **Passwords** (Bitwarden) and **stavfido2** (Security key NFC).

## On-phone checks
1. Trigger a passkey sign-in in Browser with both **Passwords** (Bitwarden) and **stavfido2** enabled: verify pure black sheet with `1.5 dp` cream outline, circular cream-outlined provider icons, locked-vault orange lock icon when Bitwarden is locked, and zero Material ripples.
2. Tap **Sign-in options** (`AllSignInOptionCard`) and confirm the `48 dp` circular back button and grouped sections.
3. Register a new passkey (`CreationSelectionCard`) and tap **More options** (`MoreOptionsSelectionCard`) to verify both **Passwords** and **stavfido2** appear cleanly and are selectable.
4. Test with a password entry and toggle password visibility to confirm crisp `#F4ECDB` eye icon.

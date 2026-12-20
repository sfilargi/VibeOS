# PrivateSpace — VibeOS v5

AOSP `packages/apps/PrivateSpace` (`com.android.privatespace`) provides the Private Space file-transfer flow (`PrivateSpaceActivity`, move/copy dialog, progress indicator, and error dialogs). Note: the Private Space creation/authentication wizard activities (`PrivateSpaceSetupActivity`, `PrivateSpaceAuthenticationActivity`, `PrivateSpaceDeleteActivity`) live inside `packages/apps/Settings` (outside `v36-aosp-misc`, inheriting `VibeOSRamsSettingsRes` and tracked separately).

## Screens covered
1. **Move / Copy Files to Private Space Dialog** (`PrivateSpaceActivityScreen`, `ThreeButtonAlertDialog.kt`, `PrivateSpaceAppTheme.kt`):
   - Replaced Material You `dynamicDarkColorScheme` / `dynamicLightColorScheme` with VibeOS v5 `VibeDarkColorScheme` (`#000000` pure black, `#F4ECDB` cream, `#B3F4ECDB` muted, `#F26B1F` orange, `#59F4ECDB` hairline) and `LocalRippleConfiguration provides null`.
   - Styled `ThreeButtonAlertDialog` with `#000000` fill, `1.5 dp` `#F4ECDB` cream border (`24 dp` radius, `0 dp` tonal elevation), ExtraLight title, Light body, filled cream **Move** pill, outlined cream **Copy** pill, and muted **Cancel** action.
2. **File Transfer Progress & Error Dialogs** (`PrivateSpaceActivityScreen.kt`):
   - Styled checking indicator (`CircularProgressIndicator`) in `#F26B1F` orange on `#59F4ECDB` track.
   - Rebuilt all 4 error dialogs (insufficient storage, file size limit, too many files, transfer in progress) with `#000000` fill, `1.5 dp` `#F4ECDB` border (`24 dp` radius), and filled cream pill button.
3. **Translucent Activity Host** (`res/values/styles.xml`):
   - Switched `Theme.TransparentActivity` from `DayNight` to always-dark `Theme.AppCompat.NoActionBar` (`forceDarkAllowed=false`, dark bars).

## How to reach on the phone
- Unlock Private Space -> tap **Add files** (`com.android.privatespace.PrivateSpaceActivity`) -> select one or more files in DocumentsUI -> choose **Move** or **Copy**.

## On-phone checks
1. Open Private Space and tap **Add files**: verify the checking progress spinner is `#F26B1F` orange and the Move/Copy dialog renders pure `#000000` with a `1.5 dp` `#F4ECDB` border, filled cream **Move** pill, and outlined cream **Copy** pill.
2. Trigger an error condition (e.g. start a second transfer while one is running): verify the error dialog matches VibeOS v5.

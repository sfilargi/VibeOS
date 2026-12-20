# PhotoPicker & MediaProvider — VibeOS v5

APEX `com.android.mediaprovider` ships modern Jetpack Compose `Photopicker` (`packages/providers/MediaProvider/photopicker`, active on Android 17 via `enable_modern_picker=true`) serving `ACTION_PICK_IMAGES`, `ACTION_GET_CONTENT` (`image/*`, `video/*`), `ACTION_USER_SELECT_IMAGES_FOR_APP`, and `EmbeddedService`, alongside legacy `MediaProvider` dialogs (`PermissionActivity`, `CacheClearingActivity`, `PhotoPickerSettingsActivity`, fallback `PhotoPickerActivity`).

## Screens covered
1. **Modern Compose `Photopicker`** (`PhotopickerTheme`, `TypefaceTokens`, `NavigationBar`, `SelectionBar`, `Banner`, `EmptyState`, `themes.xml`):
   - Replaced dynamic light/dark Material You color schemes with fixed VibeOS v5 `#000000` / `#F4ECDB` / `#F26B1F` / `#B3F4ECDB` / `#59F4ECDB` / `#22211F` tokens while preserving the platform CTS contract for caller-specified `EXTRA_PICK_IMAGES_ACCENT_COLOR`.
   - Replaced Material ripples with VibeOS v5 non-ripple press indication (`LocalRippleConfiguration provides null`, `VibePressIndication`).
   - Restyled Photos/Albums `NavigationBarButton` tabs to VibeOS v5 pills (filled cream active pill with black text; pure black `1.5 dp` cream-outlined inactive pill).
   - Restyled floating `SelectionBar`, `Banner` cards, and `EmptyState` circular icon badges with `1.5 dp` cream outlines on pure `#000000` black.
   - Set dark translucent window chrome (`windowLightStatusBar=false`, `windowLightNavigationBar=false`, `forceDarkAllowed=false`).
2. **Legacy `MediaProvider` dialogs & fallback picker** (`media_provider_styles.xml`, `photopicker_styles.xml`, `colors.xml`, `values-v31/`, `values-night/`, `values-night-v31/`):
   - Switched `PickerDialogTheme` (`PermissionActivity`), `AlertDialogTheme`, and `CacheClearingAlertDialogTheme` (`CacheClearingActivity`) from `Theme.DeviceDefault.Light.Dialog.Alert` to dark `Theme.DeviceDefault.Dialog.Alert`.
   - Updated legacy `PickerDefaultTheme`, `PickerSettingsDefaultTheme`, and `PickerMaterialTheme` across all SDK/night resource buckets to VibeOS v5 black/cream/orange.

## How to reach on the phone
- **Messages → Attach photo** or **AvatarPicker → Choose photo**: opens `ACTION_PICK_IMAGES` / `ACTION_GET_CONTENT` (`image/*`).
- **Any app requesting partial photo access ("Select photos and videos")**: opens `ACTION_USER_SELECT_IMAGES_FOR_APP`.
- **Apps modifying/deleting another app's media**: triggers `MediaProvider`'s `PermissionActivity`.

## On-phone checks
1. Verify boot stability with the rebuilt `com.android.mediaprovider.capex` APEX (`adb shell cmd package list packages | grep photopicker`).
2. Open **Messages → Attach** and pick multiple photos: confirm pure black sheet, filled cream **Photos** / outlined **Albums** pills, cream-outlined floating selection bar, and dark status/navigation bars.
3. Open **Albums**, **Search**, and full-screen photo **Preview**, confirming Inter Light typography and zero light-Material flashes.
4. Trigger a media write/trash confirmation dialog from a third-party app to confirm `PermissionActivity` renders dark VibeOS v5.

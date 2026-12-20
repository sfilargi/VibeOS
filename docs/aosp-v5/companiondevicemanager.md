# CompanionDeviceManager — VibeOS v5

AOSP `frameworks/base/packages/CompanionDeviceManager` (`com.android.companiondevicemanager`) serves companion device discovery/association (`CompanionAssociationActivity`), vendor helper info (`CompanionVendorHelperDialogFragment`), permission sync data transfer (`CompanionDeviceDataTransferActivity`), and trust-pairing PIN confirmation (`TrustPairingInitiatorActivity`, `TrustPairingResponderActivity`).

## Screens covered
1. **Dialog Theme & Chrome** (`res/values/themes.xml`, `values-night/themes.xml`, `colors.xml`, `styles.xml`, `dialog_background.xml`):
   - Unified `ChooserActivity` across day and night to pure `#000000` dialog cards with `1.5 dp` `#F4ECDB` cream outline (`24 dp` corners, `0 dp` elevation, `0.6` scrim, dark bars, `forceDarkAllowed=false`, preserving `filterTouchesWhenObscured="true"`).
   - Passed `R.style.ChooserActivity` to `CompanionVendorHelperDialogFragment.setStyle()`.
2. **Buttons, Rows, Progress & Icons** (`btn_*.xml`, `helper_back_button.xml`, `selector.xml`, `vibe_row_bg.xml`, `CompanionAssociationActivity.java`, `Utils.java`, 50 vector drawables):
   - Replaced all Material You `system_accent1_*` / `system_neutral1_*` pastel fills, `FocusRingDrawable` asymmetric corners, and `Color.LTGRAY` / `BlendMode.DARKEN` disabled hacks with VibeOS v5 pills: filled `#F4ECDB` primary pill (`#000000` text / `#000000` downward arrow), cream-outlined `#000000` secondary pill (`#F4ECDB` text, `#59F4ECDB` disabled outline/text), and zero Material ripples.
   - Replaced `darker_gray` and `selectableItemBackground` on device/permission/trust-type rows with `#24F4ECDB` non-ripple press tint.
   - Recolored all 50 profile, permission, and status vector drawables across `drawable/` and `drawable-night/` to `#F4ECDB` cream (`#F26B1F` orange for warnings, `#B3F4ECDB` muted for info/expand chevrons, `#000000` for downward arrow on filled cream pill) and updated `Utils.getImageColor()` to `R.color.vibe_cream`.
   - Progress bar uses `#F26B1F` orange indicator on `#59F4ECDB` track; Trust Pairing PIN codes render in `40 sp` Inter ExtraLight tabular numerals (`tnum`).
   - Preserved all CTS-referenced view IDs (`association_confirmation`, `data_transfer_confirmation`, `list_item_device`, `btn_positive`, `btn_negative`, `btn_negative_multiple_devices`, `SecureButton`).

## How to reach on the phone
- Pair a smartwatch, fitness tracker, or BLE companion accessory through a companion app (e.g. Gadgetbridge or any app calling `CompanionDeviceManager.associate()`).

## On-phone checks
1. Trigger a companion association dialog (single-device and multi-device scanning): verify pure black cream-outlined card, orange scanning indicator, cream profile/permission icons, filled cream Allow pill, and outlined Don't allow pill.
2. Scroll a long permission list to verify the Allow downward-arrow state and disabled-to-enabled Don't allow transition use crisp `#59F4ECDB` -> `#F4ECDB` cream with zero grey tint filter.
3. Verify the vendor helper sheet and Trust Pairing PIN screen render in pure VibeOS v5.

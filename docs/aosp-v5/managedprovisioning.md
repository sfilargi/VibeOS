# ManagedProvisioning — VibeOS v5

AOSP `packages/apps/ManagedProvisioning` (`com.android.managedprovisioning`) implements work profile (`PROVISION_MANAGED_PROFILE`), device owner (`PROVISION_MANAGED_DEVICE`), financed device, terms & disclaimers, encryption, reset/return, and profile deletion setup flows.

## Screens covered
1. **All Setup Glif Activities** (`PreProvisioningActivity`, `ProvisioningActivity`, `AdminIntegratedFlowPrepareActivity`, `TermsActivity`, `EncryptDeviceActivity`, `WebActivity`, `LandingActivity`, `FinancedDeviceLandingActivity`, `ResetDeviceActivity`, `ResetAndReturnDeviceActivity`, `DownloadRoleHolderActivity`, `RetryLaunchActivity`, `EstablishNetworkConnectionActivity`, `FinalizationInsideSuwActivity`):
   - Added `Theme.ManagedProvisioning.Vibe` (`parent="SudThemeGlifV4"`) and `VibeProvisioningOverlay` (`#000000` OLED black background, `#F4ECDB` cream headings/body, `#B3F4ECDB` secondary copy, `#F26B1F` orange progress/links/accent, filled cream primary / outlined cream secondary buttons, dark system bars, `forceDarkAllowed=false`).
   - Applied `getTheme().applyStyle(R.style.VibeProvisioningOverlay, true)` in `SetupLayoutActivity.onCreate()` after theme resolution so dynamic SUW/Glif/Monet overrides never revert screens to light or pastel colors, while keeping `ThemeHelper`'s contract and unit tests intact.
   - Updated `colors.xml` (`text_black`, `blue_background`, `gray`, `teal2`, `setup_notification_bg_color`) and `styles.xml` (`Provisioning2Theme`, `DialogFragmentTextContainer`, `Provisioning2Theme.Button.*`) to VibeOS v5 tokens.
2. **Delete Work Profile & Confirmation Dialogs** (`delete_managed_profile_dialog.xml`, `Theme.ManagedProvisioning.VibeDialog`):
   - Styled with `#000000` fill, `1.5 dp` `#F4ECDB` border, `24 dp` corners, orange enterprise badge, and filled/outlined pill buttons.

## How to reach on the phone
- Trigger work profile setup from a DPC / enterprise app (e.g. Shelter / TestDPC invoking `android.app.action.PROVISION_MANAGED_PROFILE`), or QR/NFC provisioning during setup.

## On-phone checks
1. Launch `PROVISION_MANAGED_PROFILE` (e.g. via TestDPC or Shelter): verify pure `#000000` black setup pages, `#F4ECDB` cream typography, `#F26B1F` orange progress bar/enterprise icon, filled cream Next/Accept button, and dark system bars throughout the flow.
2. Inspect Terms & Disclaimers and Delete Work Profile dialogs: verify zero light Material surfaces remain.

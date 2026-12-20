# CertInstaller — VibeOS v5

AOSP `packages/apps/CertInstaller` (`com.android.certinstaller`) handles importing X.509, PEM, PKCS#12 user/VPN/Wi-Fi certificates and Passpoint (Hotspot 2.0) Wi-Fi profiles.

## Screens covered
1. **Window & Dialog Theme** (`res/values/styles.xml`, `vibe_dialog_bg.xml`, `vibe_btn_filled.xml`, `vibe_btn_outlined.xml`):
   - Reparented `Transparent` to `@android:style/Theme.DeviceDefault.NoActionBar` with `VibeAlertDialogTheme` (`#000000` dialog with `1.5 dp` `#F4ECDB` outline, `24 dp` corners, `0 dp` elevation, `0.6` scrim, dark bars, `forceDarkAllowed=false`, filled cream primary / outlined cream secondary pill buttons, zero ripples).
2. **PKCS#12 Password, Name Certificate, Select Usage, Extracting Progress, Wi-Fi Passpoint & Result Dialogs** (`password_dialog.xml`, `name_certificate_dialog.xml`, `select_certificate_usage_dialog.xml`, `progress_dialog.xml`, `wifi_main_dialog.xml`, `credentials_installed_dialog.xml`, `CertInstaller.java`, `WiFiInstaller.java`):
   - Replaced `#F00` bold error text with `#F26B1F` orange Inter Light (`res/values/colors.xml`).
   - Replaced Material underlined `EditText`s with `1.5 dp` outlined `#000000` input fields (`vibe_edit_bg.xml`) and `inputType="textPassword"`.
   - Replaced stock `RadioButton`s with cream-outlined / orange-dot `vibe_radio.xml` and `#59F4ECDB` hairlines.
   - Replaced deprecated `ProgressDialog` (`PROGRESS_BAR_DIALOG`) with a VibeOS-styled `AlertDialog` (`progress_dialog.xml`, `#F26B1F` spinner).
   - Replaced the solid-black `signal_wifi_4_bar_lock_black_24dp.png` icon (invisible on black) with cream vector `ic_wifi_lock_vibe.xml`.

## How to reach on the phone
- **Settings → Security → Encryption & credentials → Install a certificate** (or open a `.p12`, `.pfx`, `.crt`, or `.cer` file in **Files**).

## On-phone checks
1. Open a `.p12` certificate file from **Files**: verify the PKCS#12 password prompt, extracting progress spinner, name certificate input, and VPN/apps vs Wi-Fi usage radio dialog all render in VibeOS v5 dark style.
2. Enter a wrong PKCS#12 password to confirm error feedback renders in `#F26B1F` orange (not `#FF0000`).
3. Confirm tapping a `.p12` file shows the system keyboard (`org.vibeos.keyboard`) cleanly for password and name entry.

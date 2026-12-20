# CaptivePortalLogin (`com.android.captiveportallogin`) — VibeOS v5

AOSP `packages/modules/CaptivePortalLogin` (`system/app/CaptivePortalLogin/CaptivePortalLogin.apk`) serves `android.net.conn.CAPTIVE_PORTAL` for Wi-Fi network sign-in pages (hotel, café, airport portals).

## Screens covered
1. **Wi-Fi Sign-in WebView Chrome (`CaptivePortalLoginActivity`, `AppTheme`, `activity_captive_portal_login.xml`)**:
   - Pure `#000000` black action bar and canvas, `#F4ECDB` cream title and `#B3F4ECDB` subtitle, dark status/navigation bars, `forceDarkAllowed=false`.
   - Replaced `Widget.Material.Light.ProgressBar.Horizontal` with a `3 dp` `#F26B1F` VibeOS orange progress bar and dark cream-outlined download spinner overlay.
2. **Custom Tab Bottom Toolbar (`custom_tab_bottom_toolbar.xml`)**:
   - Pure `#000000` black bar with a `#59F4ECDB` top hairline and `#F4ECDB` cream label.
3. **SSL Certificate Warning Dialog (`ssl_warning.xml`, `CaptivePortalAlertDialogTheme`)**:
   - Pure `#000000` `24 dp` rounded dialog with `1.5 dp` `#F4ECDB` cream border (`vibe_dialog_bg.xml`), `#F26B1F` orange error code, `#F4ECDB` page info, and `#B3F4ECDB` certificate details.

## How to reach on the phone
- Connect to any Wi-Fi network with a captive portal and tap the **Sign in to network** notification (fires `android.net.conn.CAPTIVE_PORTAL`).

## On-phone checks
1. Connect to a Wi-Fi captive portal and open the sign-in screen. Confirm pure black action bar, cream title/URL subtitle, orange progress bar, and dark menu overflow.
2. Test a portal with an untrusted HTTPS certificate (if available) to verify the dark cream-outlined SSL warning dialog and orange error label.
3. Confirm sign-in completes and Wi-Fi connectivity validates normally.

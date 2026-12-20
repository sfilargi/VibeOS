# VpnDialogs — VibeOS v5

AOSP `frameworks/base/packages/VpnDialogs` (`com.android.vpndialogs`) renders VPN connection consent (`ConfirmDialog`, `PlatformVpnConfirmDialog`), active VPN connection status (`ManageDialog`), and Always-On VPN disconnected alerts (`AlwaysOnDisconnectedDialog`).

## Screens covered
1. **VPN Consent Dialogs** (`ConfirmDialog`, `PlatformVpnConfirmDialog`, `res/layout/confirm.xml`):
   - Switched all 4 activities in `AndroidManifest.xml` to `Theme.VpnDialogs.Vibe` (`#000000` dialog, `1.5 dp` `#F4ECDB` outline, `24 dp` corners, `0 dp` elevation, `0.6` scrim, dark bars, `forceDarkAllowed=false`, filled cream OK pill / outlined cream Cancel pill, zero ripples).
   - Inter Light `15 sp` `#B3F4ECDB` warning copy; inline `ic_vpn_dialog.xml` tints cleanly to `#F4ECDB` via `?android:attr/textColorPrimary`.
   - Preserves `setFilterTouchesWhenObscured(true)` on the consent positive button.
2. **Active VPN Status Dialog** (`ManageDialog`, `res/layout/manage.xml`, `res/values/styles.xml`):
   - Replaced legacy `2mm` physical padding and bold `18 sp` values with `16 dp` spacing, `#B3F4ECDB` `14 sp` Inter Light labels, and `#F4ECDB` `16 sp` tabular-numeral (`tnum`) live session/duration/traffic values.
3. **Always-On VPN Disconnected Dialog** (`AlwaysOnDisconnectedDialog`, `res/layout/always_on_disconnected.xml`):
   - Pure black cream-outlined dialog, `#B3F4ECDB` Inter Light message, `#F26B1F` orange "Change VPN settings" clickable link.

## How to reach on the phone
- **Consent**: connect a third-party VPN app (e.g. WireGuard / Mullvad / OpenVPN) for the first time (`VpnService.prepare()`).
- **Status**: tap the active VPN status notification or system VPN indicator.
- **Always-On Disconnected**: enable Always-On VPN with block-without-VPN and disconnect the VPN app.

## On-phone checks
1. Trigger VPN consent from a VPN app: verify pure black cream-outlined dialog, cream key glyph, and outlined Cancel / filled OK pills.
2. Open the active VPN status dialog: confirm live duration timer and TX/RX counters align cleanly with tabular numerals and no bold weight.
3. Disconnect an Always-On VPN to confirm the alert dialog and orange VPN Settings link render cleanly.

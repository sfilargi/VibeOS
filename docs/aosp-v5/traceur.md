# Traceur (System Tracing) — VibeOS v5

AOSP `packages/apps/Traceur` (`com.android.traceur`) provides System Tracing settings (`MainActivity`), trace sharing consent dialog (`UserConsentActivityDialog`), and Quick Settings tiles.

## Screens covered
1. **System Tracing Settings** (`MainActivity`, `res/values/styles.xml`, `res/values/colors.xml`):
   - Added `Theme.Traceur.Vibe` (`#000000` OLED black, `#F4ECDB` cream primary text, `#B3F4ECDB` muted summaries, `#F26B1F` orange accent/toggles, dark status/nav bars, `forceDarkAllowed=false`) and cream `icon_launcher_settings_color`.
   - Wired `alertDialogTheme` so category/buffer/clear-traces preference dialogs use `Theme.Traceur.VibeDialog`.
2. **Share Trace Consent Dialog** (`UserConsentActivityDialog`, `consent_dialog_checkbox.xml`):
   - Replaced hard-coded `Theme.DeviceDefault.Light.Dialog.Alert` with `Theme.Traceur.VibeDialog` (`#000000` fill, `1.5 dp` `#F4ECDB` border, `24 dp` radius, filled cream **Share** / outlined cream **Cancel** pills, `#F26B1F` checkbox tint, Inter Light label).

## How to reach on the phone
- Developer options -> **System Tracing** (`com.android.traceur.MainActivity`), or long-press the **Record trace** Quick Settings tile.
- Record a trace and tap its notification to share (`UserConsentActivityDialog`).

## On-phone checks
1. Open **System Tracing** from Developer options: verify `#000000` background, cream preferences, orange toggles, and VibeOS v5 category/buffer selection dialogs.
2. Record a short trace and tap the share notification: verify the consent dialog renders in pure black with `1.5 dp` cream border, orange checkbox, and filled/outlined pills.

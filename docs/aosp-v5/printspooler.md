# PrintSpooler — VibeOS v5

AOSP `frameworks/base/packages/PrintSpooler` (`com.android.printspooler`) serves the Android print dialog (`android.print.PRINT_DIALOG`), printer picker, add-printer sheet, print preview (legacy View and Compose flag-gated), and print job notifications.

## Screens covered
1. **Print Dialog** (`PrintActivity`, `res/layout/print_activity.xml`, `print_activity_controls.xml`, `res/values/themes.xml`, `res/values-night/themes.xml`):
   - Unified day/night themes (`Theme.PrintActivity`, `Theme.SelectPrinterActivity`, `Theme.AddPrinterActivity`, `Theme.PrintPreviewActivity`) to VibeOS v5 pure `#000000` black canvas, `#F4ECDB` cream primary text, `#B3F4ECDB` muted labels, `#F26B1F` orange accent, `#59F4ECDB` `1 dp` hairlines, zero elevation, dark status/nav bars, `forceDarkAllowed=false`.
   - Restyled Cancel (outlined cream pill `cancel_button.xml`) and Print (filled cream pill `print_button.xml` with `#59F4ECDB` disabled state), removing Material ripples and focus rings.
2. **Compose Print Preview** (`PrintPreviewActivity.kt`, behind `new_print_preview` flag):
   - Replaced default MaterialTheme with VibeOS v5 `darkColorScheme`, `1.5 dp` `#F4ECDB` cream sheet border, and filled/outlined pill actions.
3. **Select Printer & Add Printer** (`SelectPrinterActivity`, `AddPrinterActivity`, `select_printer_activity.xml`):
   - Dark `#000000` ActionBar (`0 dp` elevation, Inter ExtraLight title), `1.5 dp` cream-outlined `Theme.AddPrinterActivity` dialog, `#59F4ECDB` dividers, orange progress bar, outlined pill action button.
4. **Progress, Error, and Notifications** (`PrintProgressFragment`, `PrintErrorFragment`, `NotificationController`):
   - Orange indeterminate progress bar and error icon, cream/muted typography, and print job status notification colors mapped to VibeOS v5 (`#B3F4ECDB` queued, `#F26B1F` printing/blocked/failed, `#F4ECDB` completed).

## How to reach on the phone
- Open VibeOS Browser, Notes, Photos, or Mail and invoke **Print** (or share a PDF/image to Print).
- Tap the destination dropdown -> **All printers** (`SelectPrinterActivity`) -> **Add printer** (`AddPrinterActivity`).

## On-phone checks
1. Trigger Print from Browser: verify pure `#000000` controls, cream summary text, outlined Cancel pill, filled cream Print pill, and dark status/navigation bars.
2. Open **All printers** and **Add printer**: verify `0 dp` elevation black header, hairline dividers, orange progress indicator, and `1.5 dp` cream-outlined dialog.
3. Submit a Save-as-PDF or IPP print job and verify the status notification uses VibeOS v5 colors.

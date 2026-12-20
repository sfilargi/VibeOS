# BuiltInPrintService — VibeOS v5

AOSP `packages/services/BuiltInPrintService` (`com.android.bips`) provides default IPP/Mopria/Wi-Fi Direct printer discovery, printer info & supply levels, manual IP printer addition, and direct Image/PDF share-to-print trampolines.

## Screens covered
1. **Add Printers & Find Wi-Fi Direct Printers** (`AddPrintersActivity`, `AddPrintersFragment`, `FindP2pPrintersFragment`, `progress_preference.xml`, `printer_item.xml`):
   - Added `Theme.Bips.Vibe` (`#000000` background, `#F4ECDB` cream text/icons replacing legacy `#008577` teal, `#B3F4ECDB` secondary, `#F26B1F` orange progress/accent, `0 dp` elevation dark ActionBar, `1 dp` `#59F4ECDB` dividers, non-ripple `vibe_row_bg`, `forceDarkAllowed=false`).
2. **Add Printer by IP & P2P Connection Dialogs** (`AddManualPrinterDialog`, `AddP2pPrinterDialog`, `manual_printer_add.xml`):
   - Styled with `Theme.Bips.VibeDialog` (`#000000` fill, `1.5 dp` `#F4ECDB` border, `24 dp` radius, filled cream primary / outlined cream secondary pill buttons), `1.5 dp` outlined `vibe_edit_bg` hostname input (typing with `org.vibeos.keyboard`), and `#F26B1F` orange indeterminate progress bar.
3. **Printer Information & More Options** (`MoreOptionsActivity`, `PrinterInformationFragment`, `combined_info_recs.xml`, `printer_information.xml`, `supply_marker_shape.xml`, `ic_supply_marker_warning.xml`):
   - Pure `#000000` background, Inter Light section labels and values, orange progress bar and supply warning icon, outlined recommendation pill button.
4. **Share-to-Print Trampolines** (`ImagePrintActivity`, `PdfPrintActivity`):
   - Switched to `Theme.Bips.Transparent` (`forceDarkAllowed=false`, dark system bars).

## How to reach on the phone
- Print dialog -> **All printers** -> **Add printer** -> **Default Print Service** (`AddPrintersActivity`) -> **Add printer by IP address** (`AddManualPrinterDialog`).
- Print dialog with an IPP printer selected -> **More options** (`MoreOptionsActivity`).

## On-phone checks
1. Open **Default Print Service -> Add printer**: verify `#000000` background, cream printer icons (no legacy teal), orange scanning indicator, and clean `1.5 dp` cream-outlined **Add printer by IP** dialog typing with `org.vibeos.keyboard`.
2. Open **More options** for a discovered printer: verify printer status, media ready, and supply bars render in `#000000` / `#F4ECDB` / `#F26B1F`.

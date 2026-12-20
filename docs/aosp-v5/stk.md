# Stk — SIM Toolkit (`com.android.stk`) — VibeOS v5

AOSP `packages/apps/Stk` (`system/app/Stk/Stk.apk`) renders carrier SIM Application Toolkit (STK/USAT) menus, user text/PIN prompts, display-text dialogs, open-channel confirmations, and play-tone dialogs.

## Screens covered
1. **SIM Toolkit Menu & Launcher (`StkLauncherActivity`, `StkMenuActivity`, `StkTheme`, `stk_menu_item.xml`)**:
   - Pure `#000000` black canvas and zero-elevation action bar, `68 dp` rows with `24 dp` horizontal padding, `#F4ECDB` `18 sp` light labels, `#59F4ECDB` inset hairlines, `#22211F` press state (`vibe_row_bg.xml`), and dark status/navigation bars.
2. **SIM Toolkit Input Screen (`StkInputActivity`, `StkInputTheme`, `stk_input.xml`)**:
   - Pure `#000000` toolbar and background, `#F4ECDB` prompt text, cream-outlined text input box (`vibe_input_bg.xml`, `#F26B1F` orange focus stroke), cream-outlined **Cancel / No** pill (`vibe_btn_outlined.xml`), and filled cream **OK / Yes** pill (`vibe_btn_filled.xml`).
3. **Display Text, Tone, and System Alert Dialogs (`StkDialogActivity`, `ToneDialog`, `StkAppService`, `StkAlertDialogTheme`)**:
   - Rounded `24 dp` pure `#000000` black dialogs with `1.5 dp` `#F4ECDB` cream border (`vibe_dialog_bg.xml`), `#F4ECDB` text, and `#F26B1F` accent.

## How to reach on the phone
- With a SIM that publishes an STK menu, open **SIM Toolkit** from the app drawer, or receive a SIM-initiated proactive `DISPLAY TEXT` / `GET INPUT` command.

## On-phone checks
1. Insert a SIM with STK services and launch **SIM Toolkit** from the app drawer.
2. Verify the menu list renders on pure `#000000` black with cream titles and hairline dividers.
3. Select an interactive item that opens a `GET INPUT` or `DISPLAY TEXT` screen and verify the cream-outlined input field, real VibeOS system keyboard (`org.vibeos.keyboard`), and pill OK/Cancel buttons.

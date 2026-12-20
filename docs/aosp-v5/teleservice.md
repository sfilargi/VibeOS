# TeleService (`com.android.phone`) — VibeOS v5

AOSP `packages/services/Telephony` (`TeleService.apk`, `system/priv-app/TeleService`) serves the system **Emergency Dialer** (`com.android.phone.EmergencyDialer.DIAL`, invoked from VibeOS Phone, SystemUI lock-screen bouncer, and the power menu), carrier **call settings**, **USSD/MMI dialogs**, **SIM PIN / FDN screens**, **Emergency Callback Mode dialogs**, and telephony notifications.

VibeOS Phone (`RamsPhone`, `org.vibeos.phone`) owns normal dialing and in-call UI (`RamsInCallService` via `VibeOSRamsTelecomRes`), while `TeleService` continues to own `EmergencyDialer` and carrier/SIM telephony flows.

## Screens covered
1. **Emergency Dialer (`EmergencyDialer`, `EmergencyDialerTheme`, `emergency_dialer.xml`, `emergency_information.xml`, `emergency_shortcut_button.xml`)**:
   - Pure `#000000` black canvas (`windowShowWallpaper=false`, dark status and navigation bars even on light wallpapers) with `#F4ECDB` cream digits/letters, `#59F4ECDB` hairlines, and zero Material ripples.
   - Emergency information card and emergency shortcut rows rendered as `24 dp` rounded `#000000` cards with `1.5 dp` `#F4ECDB` cream outlines; tap-again confirmation flips to filled `#F26B1F` VibeOS orange with `#000000` black text.
   - Circular `#F26B1F` orange Call FAB (`floating_action_button.xml`) and cream-outlined black Dialpad FAB (`floating_action_button_red.xml`).
   - All emergency-number matching, `placeCall()`, Direct Boot (`directBootAware`), and RTT behavior are preserved verbatim from AOSP.
2. **USSD / MMI dialogs (`PhoneUtils`, `MMIDialogActivity`, `dialog_ussd_response.xml`, `VibeDialogStyler`)**:
   - Pure `#000000` `24 dp` rounded dialog with `1.5 dp` `#F4ECDB` cream border (`vibe_dialog_bg.xml`), cream-outlined USSD reply input box (`vibe_input_bg.xml`, orange focus stroke), and VibeOS v5 pill buttons (filled cream **Send/OK**, cream-outlined **Cancel**).
3. **Call settings, Call forwarding, Call barring, Additional settings, Voicemail, Phone accounts, Accessibility, Network selection (`SettingsLight`, `DialerSettingsLight`, `CallSettingsWithoutDividerTheme`, `TelephonySwitch`)**:
   - Pure `#000000` canvas and zero-elevation action bar, `#F4ECDB` cream titles/icons, `#B3F4ECDB` secondary text, `#59F4ECDB` inset hairlines, `#F26B1F` orange toggle switches, and `forceDarkAllowed=false`.
4. **SIM PIN / FDN / Network unlock (`EnableIccPinScreen`, `ChangeIccPinScreen`, `FdnSetting`, `EditFdnContactScreen`, `DeleteFdnContactScreen`, `GetPin2Screen`, `sim_ndp.xml`, `SimContacts`, `IccPanel`)**:
   - Removed legacy `#FF000000` black-on-black text and `@android:color/white` list backgrounds; applied VibeOS v5 cream text, orange error hints, and cream-outlined PIN inputs.
5. **Emergency Callback Mode & Error dialogs (`EmergencyCallbackModeExitDialog`, `ErrorDialogActivity`, `RadioInfo`, `PhoneInformationV2`)**:
   - Restyled to `DialerAlertDialogTheme` + `VibeDialogStyler` pill buttons and pure dark engineering screens.
6. **Notifications (`NotificationMgr`)**:
   - Accent color (`dialer_theme_color`) changed from Material blue to VibeOS `#F26B1F` orange.

## How to reach on the phone
- **Emergency Dialer**: Lock screen → **Emergency** slider, Power menu → **Emergency**, or VibeOS Phone dialpad when dialing an emergency number.
- **USSD / MMI**: Dial a carrier MMI/USSD code (e.g. `*#06#` or carrier balance USSD) from VibeOS Phone.
- **Call settings / SIM PIN / FDN**: **Settings → Network & internet → SIMs → Call settings / Call forwarding / Call barring / Fixed Dialing Numbers**, or `android.telecom.action.SHOW_CALL_SETTINGS`.

## On-phone checks (DO NOT place real emergency calls)
1. From the lock screen, open **Emergency** to launch `EmergencyDialer`. Confirm pure `#000000` black background, cream digits/buttons, dark status/nav bars, and the cream-outlined **Emergency information** banner.
2. **Safety check without calling**: Enter a non-emergency test number such as `5551234` and tap the orange Call button. Verify the VibeOS v5 cream-outlined alert dialog rejects it ("Not an emergency number") without placing a call. **Never press Call on 911 / 112 / 999 / local emergency numbers during testing.**
3. Tap the **Emergency information** card once to confirm the orange tap-again confirm banner, then tap again to confirm handoff to `EmergencyInfo` (`ViewInfoActivity`).
4. Dial a carrier USSD code (or `*#21#` call-forwarding interrogation where supported) and verify the rounded cream-outlined black MMI/USSD dialog and pill OK/Cancel/Send buttons.
5. Open Call settings (`CallFeaturesSetting`) and verify dark `#000000` screens, cream titles, orange toggles, and readable SIM PIN / FDN screens.

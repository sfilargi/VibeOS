# TelecomUi (`com.android.server.telecomui`) — VibeOS v5

AOSP `packages/services/Telecomm/TelecomUi` ships inside mainline APEX `com.android.telephonycore` (`TelecomUi.apk`) and serves Telecom system dialogs and fallback settings screens (`BlockedNumbersActivity`, `CallBlockDisabledActivity`, `RespondViaSmsSettings`, `EnableAccountPreferenceActivity`, `ErrorDialogActivity`, `ConfirmCallDialogActivity`, `CallRedirectionTimeoutDialogActivity`, `CallForwardingConfirmationDialogActivity`).

## Screens covered
1. **Call Forwarding Confirmation Dialog (`CallForwardingConfirmationDialogActivity`, `call_forwarding_confirmation_dialog.xml`)**:
   - Pure `#000000` rounded `24 dp` dialog with `1.5 dp` `#F4ECDB` cream outline (`Theme.Telecom.VibeAlertDialog`), `#F26B1F` orange shield header icon, `#F4ECDB` cream headings/guidelines, and `#B3F4ECDB` muted descriptions.
2. **Call Redirection Confirm Dialog (`ConfirmCallDialogActivity`, `call_redirection_confirm_dialog.xml`, `call_redirection_dialog_background.xml`)**:
   - Replaced solid white dialog card and Material ripple with `#000000` black + `1.5 dp` `#F4ECDB` border, `#F26B1F` orange phone icon, `#59F4ECDB` hairlines, and `#22211F` pressed state.
3. **Blocked Numbers, Quick Responses & Calling Accounts (`BlockedNumbersActivity`, `RespondViaSmsSettings`, `EnableAccountPreferenceActivity`, `Theme.Telecom.DialerSettings`)**:
   - Replaced `Theme.DeviceDefault.Light` and `#fafafa`/`#202124` colors (in both `values/` and `values-night/`) with pure `#000000` background, `#F4ECDB` primary text, `#B3F4ECDB` secondary text, `#F26B1F` action buttons, and dark status/navigation bars.
4. **Error & Call-Block Disabled dialogs (`ErrorDialogActivity`, `CallBlockDisabledActivity`, `CallRedirectionTimeoutDialogActivity`)**:
   - Transparent host theme (`Theme.Telecomm.Transparent`) now points `alertDialogTheme` to `Theme.Telecom.VibeAlertDialog`.

## How to reach on the phone
- `android.telecom.action.MANAGE_BLOCKED_NUMBERS` (fallback blocked-numbers UI; VibeOS Phone also manages blocked numbers directly).
- `android.telecom.action.SHOW_RESPOND_VIA_SMS_SETTINGS`.
- Dialing a call-forwarding MMI code (triggers `CallForwardingConfirmationDialogActivity`) or using a third-party `CallRedirectionService`.

## On-phone checks
1. Confirm `macan` boots cleanly with the rebuilt `com.android.telephonycore.capex` and normal voice calls route through `RamsPhone`.
2. Open **Respond via SMS** or trigger `MANAGE_BLOCKED_NUMBERS` and verify pure black background, cream text, orange **Add a number** action, and cream-outlined dialogs.
3. Dial a call-forwarding setup code or test call-redirection dialog and verify the dark cream-outlined confirmation dialog.

# EmergencyInfo (`com.android.emergency`) — VibeOS v5

AOSP `packages/apps/EmergencyInfo` (`system_ext/priv-app/EmergencyInfo/EmergencyInfo.apk`, including bundled `EmergencyGestureAction`) provides the lock-screen **Emergency information** viewer (`ViewInfoActivity`), **Medical information & Emergency contacts** editor (`EditInfoActivity`, `EditMedicalInfoActivity`), and the 5-press power button **Emergency SOS** countdown & cancel slider (`EmergencyActionActivity`).

## Screens covered
1. **View Emergency Information (`ViewInfoActivity`, `AppThemeEmergency`, `view_activity_layout.xml`, `custom_action_bar.xml`, `tabs.xml`)**:
   - Replaced bright red `#D93025` header, yellow `#FFFF00` tab indicator, and light Material background with pure `#000000` black canvas, `#F4ECDB` cream name/medical fields, `#B3F4ECDB` secondary labels, `#F26B1F` VibeOS orange tab indicator and call icons (`ic_local_phone_gm2_24px.xml`), `#59F4ECDB` hairlines (`view_contact_divider.xml`), and dark status/navigation bars.
2. **Edit Medical Info & Emergency Contacts (`EditInfoActivity`, `EditMedicalInfoActivity`, `AppTheme`)**:
   - Pure `#000000` black canvas and zero-elevation action bar, cream text, orange accent, `#59F4ECDB` hairlines, and rounded `24 dp` cream-outlined alert dialogs (`EmergencyAlertDialogTheme` / `EmergencyAppCompatAlertDialogTheme`).
3. **Emergency SOS Countdown & Cancel Slider (`EmergencyGestureAction`, `AppThemeEmergencyAction`, `emergency_action_fragment.xml`, `slider_view.xml`, `slider_view_background.xml`, `ic_cancel.xml`)**:
   - Pure `#000000` black canvas, `#F26B1F` orange emergency accent, `#F4ECDB` cream countdown text, cream-outlined `1.5 dp` black slider groove, and cream circular cancel knob with black `X`.

## How to reach on the phone
- **Settings → Safety and emergency → Medical information / Emergency contacts** (`android.settings.EDIT_EMERGENCY_INFO`).
- Lock screen → **Emergency** → **Emergency information** (`android.telephony.action.EMERGENCY_ASSISTANCE`).
- Pressing power button 5 times when Emergency SOS is enabled (`EmergencyActionActivity`).

## On-phone checks (DO NOT place real emergency calls)
1. Open **Settings → Safety and emergency → Medical information** and verify pure black background, cream text, and dark cream-outlined edit dialogs (e.g. Name, Blood type, Allergies).
2. Add a non-emergency test contact (e.g. your own secondary number) under **Emergency contacts** and verify it appears cleanly.
3. From the lock screen **Emergency** dialer, double-tap **Emergency information** to open `ViewInfoActivity`. Verify pure black header/tabs, orange active tab indicator, and readable medical & contact tabs without unlocking.
4. **SOS check without calling**: Ensure **Emergency SOS** has countdown enabled and set to a test/custom number or cancel immediately during the 5-second countdown by swiping the cream-outlined cancel slider. Never let SOS complete a call to real emergency services during testing.

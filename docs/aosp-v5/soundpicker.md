# SoundPicker — VibeOS v5

AOSP `frameworks/base/packages/SoundPicker` (`com.android.soundpicker`) serves `android.intent.action.RINGTONE_PICKER` for phone ringtone, notification sound, and alarm sound selection.

## Screens covered
1. **Ringtone / Notification / Alarm picker dialog** (`RingtonePickerActivity`, `PickerDialogTheme`, `soundpicker_dialog_bg.xml`, `soundpicker_static_item.xml`, `radio_with_work_badge.xml`, `add_new_sound_item.xml`, `soundpicker_radio.xml`, `soundpicker_divider.xml`):
   - Pure `#000000` dialog with `1.5 dp` `#F4ECDB` cream rounded (`24 dp`) border, `0 dp` elevation, `0.6` scrim dim, and `forceDarkAllowed=false`.
   - `60 dp` rows on pure black with `#59F4ECDB` `1 dp` inset hairlines, `#F4ECDB` `17 sp` labels, zero Material ripples (`soundpicker_row_bg.xml`), and custom `22 dp` cream-outlined radio circles with a `10 dp` `#F26B1F` orange active dot (`soundpicker_radio.xml`).
   - Static items (`Default`, `Silent`) inflate `R.layout.soundpicker_static_item` instead of framework `select_dialog_singlechoice_material`.
   - **Add ringtone / notification / alarm** footer row with a `36 dp` cream-outlined circular `+` badge (`ic_add.xml`, `1.5 dp` monoline stroke) and `#F26B1F` orange action label.
   - Footer action buttons styled in `applyVibeAlertChrome()` as VibeOS v5 pills: cream-outlined **Cancel** pill (`#F4ECDB` on `#000000`) and filled cream **OK** pill (`#000000` on `#F4ECDB`).

## How to reach on the phone
- **Settings → Sound & vibration → Phone ringtone / Default notification sound / Default alarm sound** (or **Clock → Alarm → Sound**): fires `RingtoneManager.ACTION_RINGTONE_PICKER`.

## On-phone checks
1. Open **Settings → Sound → Phone ringtone** and verify the pure black cream-outlined dialog, cream/orange radio circles, hairline dividers, and pill OK/Cancel buttons.
2. Tap several sounds to confirm live preview playback and instant orange radio-dot updates without Material ripples.
3. Scroll to the bottom and tap **Add ringtone**, verify DocumentsUI opens in VibeOS v5 dark style for `audio/*`, and verify returning (save or cancel) preserves the v5 button bar styling.
4. Repeat for Notification sound and Alarm sound.

# MusicFX — VibeOS v5

AOSP `packages/apps/MusicFX` (`com.android.musicfx`) serves the system audio equalizer control panel (`android.media.action.DISPLAY_AUDIO_EFFECT_CONTROL_PANEL`) and control-panel picker dialog.

## Screens covered
1. **Equalizer & Audio Effects Panel** (`ActivityMusic`, `res/layout/music_main.xml`, `res/layout/music_eq.xml`, `res/values/styles.xml`):
   - Replaced `Theme.DeviceDefault.DayNight` with `Theme.MusicFX.Vibe` (`#000000` OLED black, `#F4ECDB` cream labels, `#B3F4ECDB` muted dB/frequency scales, `#F26B1F` orange active sliders & toggle, `0 dp` elevation black ActionBar with Inter ExtraLight title, dark bars, `forceDarkAllowed=false`).
   - Replaced legacy Gingerbread `@android:drawable/list_selector_background` with non-ripple `vibe_row_bg` and `1 dp` `#59F4ECDB` hairlines separating the preset spinner, 5–32 band equalizer, Bass Boost, and Virtualizer rows.
   - Styled dB scale labels (`maxLevelText`, `centerLevelText`, `minLevelText`) in Inter Light tabular numerals (`tnum`).
2. **Control Panel Picker Dialog** (`ControlPanelPicker`):
   - Replaced legacy `@*android:style/Theme.Holo.Dialog.Alert` with `Theme.MusicFX.VibeDialog` (`#000000` fill, `1.5 dp` `#F4ECDB` outline, `24 dp` radius, filled/outlined pills).

## How to reach on the phone
- Open a media player (e.g. Listen or any third-party audio player) and tap **Equalizer** (`DISPLAY_AUDIO_EFFECT_CONTROL_PANEL`).

## On-phone checks
1. Launch Equalizer during audio playback: verify `#000000` canvas, `0 dp` dark header with master toggle, cream/orange EQ sliders, Bass Boost & Virtualizer controls, and zero legacy Holo or Gingerbread highlights.
2. Toggle presets and move EQ bands/Bass Boost sliders: verify live audio effect updates and crisp tabular dB labels.

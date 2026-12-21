# VibeOSRamsSettingsProviderRes

Static product Runtime Resource Overlay (RRO) targeting `com.android.providers.settings` at priority `980`.

## What it does
- Sets `def_window_animation_scale = 100%` and `def_window_transition_scale = 100%` (the actual AOSP 17 resource name in `SettingsProvider/res/values/defaults.xml:41`, rather than `def_transition_animation_scale`).
- Sets `def_haptic_feedback = true`, `def_notification_bubbles = false`, `def_heads_up_enabled = 1`, and `def_show_notification_snooze = true` (release 30 enables stock heads-up notifications and notification snoozing by default; existing installs receive one-time OTA upgrades via `RamsHeadsUpRestoreUpgrade` and `RamsNotificationSnoozeUpgrade` in `SettingsProvider`).

## AOSP 17 note on default IME (`P2.6`)
AOSP 17 `SettingsProvider` has no `def_input_method` or `def_enabled_input_methods` resource keys in `defaults.xml`. Instead, `InputMethodManagerService` selects the default system IME via `InputMethodInfoUtils.getDefaultEnabledImes()` / `getMostApplicableDefaultIME()` when `RamsKeyboard` ships with `overrides: ["LatinIME"]` (and `RamsSetup` can also set `Settings.Secure.DEFAULT_INPUT_METHOD` in `P4.4`).

## How to build
```sh
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_<device>-cp4a-userdebug ./vos build VibeOSRamsSettingsProviderRes
```

## How to use
Not yet included in product builds; task `P1.6` adds `VibeOSRamsSettingsProviderRes` to `vendor/vibeos/ui/rams.mk`.

## On-device verification
- Verify `settings get global heads_up_notifications_enabled` returns `1` and `settings get secure show_notification_snooze` returns `1` on clean installs and OTA upgrades (preserving any explicit prior user toggle).

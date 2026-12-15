# VibeOSRamsSettingsProviderRes

Static product Runtime Resource Overlay (RRO) targeting `com.android.providers.settings` at priority `980`.

## What it does
- Sets `def_window_animation_scale = 100%` and `def_window_transition_scale = 100%` (the actual AOSP 17 resource name in `SettingsProvider/res/values/defaults.xml:41`, rather than `def_transition_animation_scale`).
- Sets `def_screen_brightness_automatic_mode = false`, `def_haptic_feedback = true`, and `def_notification_bubbles = false` to match RamsOS rules.
- Prepares the `def_heads_up_enabled` hook (kept at `1` during Phases 1–2 until `P3.1` flips it to `0` alongside `RamsLedgerLib`).

## AOSP 17 note on default IME (`P2.6`)
AOSP 17 `SettingsProvider` has no `def_input_method` or `def_enabled_input_methods` resource keys in `defaults.xml`. Instead, `InputMethodManagerService` selects the default system IME via `InputMethodInfoUtils.getDefaultEnabledImes()` / `getMostApplicableDefaultIME()` when `RamsKeyboard` ships with `overrides: ["LatinIME"]` (and `RamsSetup` can also set `Settings.Secure.DEFAULT_INPUT_METHOD` in `P4.4`).

## How to build
```sh
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug ./vos build VibeOSRamsSettingsProviderRes
```

## How to use
Not yet included in product builds; task `P1.6` adds `VibeOSRamsSettingsProviderRes` to `vendor/vibeos/ui/rams.mk`.

## What is not done yet
- Task `P3.1` will flip `def_heads_up_enabled` from `1` to `0` when `RamsLedgerLib` replaces heads-up notifications.
- On-device verification happens after `P1.6` wires this overlay into `rams.mk`.

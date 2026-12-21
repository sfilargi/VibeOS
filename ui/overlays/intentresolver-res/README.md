# VibeOSRamsIntentResolverRes

Static product Runtime Resource Overlay (`product_specific: true`, `priority="980"`) targeting `com.android.intentresolver` (`overlayable` `IntentResolver`).

## What it is
- Activates `config_ramsIntentResolverEnabled = true` and `config_chooser_max_targets_per_row = 1` for the gated RamsOS share/chooser sheet added by `vendor/vibeos/patches/packages/modules/IntentResolver/0001-rams-ui.patch`.
- Disables Direct Share shortcuts, App Prediction ranking, pinned-target promotion, and chooser usage telemetry in `ChooserActivity`, presenting every resolved share target in a single alphabetical list of `64dp` monochrome RamsOS `AppRow`s (`44dp` `Paper` tiles with `1px` `QuietInk` borders and `Ink` monoline glyphs or initial monograms, `85dp` text column, `1px` `Hairline` `RowLine`).
- Maps all overlayable `IntentResolver` colours identically in `values/` and `values-night/` to the RamsOS Paper palette (`#F2F2F0`, `#262626`, `#6B6B6B`, `#DBDBD9`, `#D2D2D0`) with **zero `<style>` overrides**.
- Note on AOSP 17 `ResolverActivity`: `com.android.internal.app.ResolverActivity` lives in `frameworks/base` (not `packages/modules/IntentResolver`) and already inherits `VibeOSRamsFrameworkRes`'s Paper `Theme.DeviceDefault` theme.

## How to build
```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_<device>-cp4a-userdebug \
    ./vos build IntentResolver VibeOSRamsIntentResolverRes
```

## How to use
Add `VibeOSRamsIntentResolverRes` to `PRODUCT_PACKAGES` in `vendor/vibeos/ui/rams.mk` (Phase 4 product wiring). Because it is a static product RRO (`android:isStatic="true"`), `OverlayManagerService` enables it automatically on both clean installs and Release 18 -> Release 19 OTAs without any per-user upgrade migration.

On device:
```bash
adb shell cmd overlay list com.android.intentresolver
```

## What is not done yet
- On-device runtime verification firing `Intent.ACTION_CHOOSER` (text, image, and multi-profile share intents) and verifying `cmd uimode night yes` keeps the sheet flat Paper `#F2F2F0`.
- Phase 4 product wiring in `vendor/vibeos/ui/rams.mk` (handled at Phase 4 gate `P4.8`).

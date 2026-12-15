# RamsOS UI (`vendor/vibeos/ui/`)

Shared RamsOS UI foundations, static Resource Overlays (RROs), host screenshot verification harness, and product wiring (`rams.mk`) for VibeOS.

## Layout

- `rams.mk` — Product makefile inherited by `vendor/vibeos/devices/macan/device.mk`. Sets `ro.vibeos.ui.rams=true` and adds shipped RamsOS overlays and sysconfig files to `PRODUCT_PACKAGES`.
- `config/` — `sysconfig-vibeos-rams.xml` (`prebuilt_etc` installed to `/system_ext/etc/sysconfig/sysconfig-vibeos-rams.xml`), skeleton for unstopped RamsOS system packages (`<initial-package-state ... stopped="false" />`).
- `design/` — `RamsCompose-defaults` and `RamsDesignSystem` static Compose library (`org.vibeos.rams.design`, `sdk_version: "current"`).
- `overlays/framework-res/` — `VibeOSRamsFrameworkRes` static product RRO (Paper `#F2F2F0` theme, AlertDialog styling, `forceDarkAllowed=false`, `-night` parity, priority `980`).
- `overlays/systemui-res/` — `VibeOSRamsSystemUIRes` static product RRO (suppresses stock clipboard confirmation chip, disables Monet dynamic wallpaper tinting and wallpaper zoom, neutral Paper SystemUI surfaces, priority `980`).
- `overlays/settingsprovider-res/` — `VibeOSRamsSettingsProviderRes` static product RRO (animation scale, manual brightness default, haptics on, notification bubbles off, `def_heads_up_enabled` hook, priority `980`).
- `screenshot/` — Host-only Robolectric Native Graphics screenshot harness (`RamsStorybookCatalog`, `RamsScreenshotRuleLib`, `RamsScreenshotStubApp`, `RamsDesignSystemRoboTests`; never added to `PRODUCT_PACKAGES`).

## How it is built

Build Phase 1 modules or the full `macan` product image inside `./vos` with the build lock:

```sh
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
    ./vos build RamsDesignSystem VibeOSRamsFrameworkRes VibeOSRamsSystemUIRes \
    VibeOSRamsSettingsProviderRes sysconfig-vibeos-rams.xml

flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
    ./vos build droid
```

Run host tests and SELinux policy verification:

```sh
./vos test
./vos blobs policy-check macan
```

## How to use it

`vendor/vibeos/devices/macan/device.mk` includes `vendor/vibeos/ui/rams.mk` with:

```makefile
$(call inherit-product, vendor/vibeos/ui/rams.mk)
```

On a booted device, verify Phase 1 wiring with:

```sh
adb shell getprop ro.vibeos.ui.rams
adb shell cmd overlay list android
adb shell cmd overlay list com.android.systemui
adb shell cmd overlay list com.android.providers.settings
adb shell cmd uimode night yes
```

Expected: `ro.vibeos.ui.rams` is `true`; all three `org.vibeos.overlay.rams.*` overlays are `[x]` enabled; copying text no longer spawns the stock bottom-left clipboard chip; toggling dark mode leaves system dialogs and `DeviceDefault` surfaces `#F2F2F0` Paper.

## What is not done yet

- **Phase 2:** `RamsKeyboard` (`overrides: ["LatinIME"]`), `RamsLauncher`, and headless `Launcher3QuickStep` gesture-nav/Recents wiring (`sysconfig-vibeos-rams.xml` entries start here).
- **Phase 3:** `RamsLedgerLib` (flipping `def_heads_up_enabled` to `0`), `RamsStatusLine`, `RamsControls`, `RamsLockscreen`, `RamsBouncer`, and Volume/Power surfaces.
- **Phases 4–6:** `RamsSettings`, `VibeOSUpdater` reskin, `PermissionController`/`IntentResolver`, `RamsSetup`, communication apps, tools, media, and networked apps.
- Inclusion in non-`macan` products (`common.mk`) once `macan` on-device validation is complete.

# VibeOS v5 System Font (Inter 4.1)

Replaces Roboto as the Android platform `sans-serif` system font everywhere in VibeOS so every View-based system and app surface (AOSP AlertDialogs, framework notifications, Settings-injected screens, PermissionController, IntentResolver, DocumentsUI, IME/autofill, toasts, and any app using `Theme.DeviceDefault`, `Theme.Material`, or `Typeface.DEFAULT`) renders **Inter 4.1** matching the Compose v5 screens in `vendor/vibeos/ui/design`.

## Source, Pinning & Licence

- **Upstream release:** Inter v4.1 (`https://github.com/rsms/inter/releases/download/v4.1/Inter-4.1.zip`, published 2024-11-16)
- **Archive SHA-256:** `9883fdd4a49d4fb66bd8177ba6625ef9a64aa45899767dde3d36aa425756b11e`
- **Licence:** SIL Open Font License 1.1 (`OFL-1.1`), `LICENSE.txt` SHA-256 `262481e844521b326f5ecd053e59b98c8b2da78c8ee1bdbb6e8174305e54935a` (byte-for-byte identical to `vendor/vibeos/ui/design/INTER-LICENSE.txt`).
- **Handover match proof:** `extras/ttf/Inter-ExtraLight.ttf` (`f3c7079d...7ae80`) and `extras/ttf/Inter-Light.ttf` (`164414f0...71bda`) inside `Inter-4.1.zip` match the handover's `inter_extralight.ttf` and `inter_light.ttf` byte for byte.
- **No binaries in git:** `vendor/vibeos/prebuilts/fonts.txt` pins the archive URL, archive SHA-256, `LICENSE.txt` SHA-256, and all 18 static TTF SHA-256 digests. Run `./vos fonts fetch` (also invoked automatically by `vos release build`) to download into `~/.cache/vibeos/home/fonts/`, verify every SHA-256, and stage the TTFs, `LICENSE.txt`, and generated `Android.bp` (`prebuilt_font` with `product_specific: true`) into `vendor/vibeos-fonts/` (outside git).

## AOSP Mechanism & Citations

1. **`/product/etc/fonts_customization.xml` + `/product/fonts/Inter-*.ttf`:**
   - `SystemFonts.java:67,70` (`OEM_XML = "/product/etc/fonts_customization.xml"`, `OEM_FONT_DIR = "/product/fonts/"`).
   - `FontCustomizationParser.java:133,161-166` parses `<fonts-modification>` and `customizationType="new-named-family"`.
   - `FontListParser.java:189-193,223` skips any named family in `/system/etc/font_fallback.xml` that is defined by `fonts_customization.xml` and installs the product family instead (tested by AOSP `TypefaceSystemFallbackTest.java:787-813`).
   - Replacing `sans-serif` covers `Typeface.DEFAULT_FAMILY` (`Typeface.java:351`), `Typeface.DEFAULT` / `DEFAULT_BOLD` / `SANS_SERIF` / `sDefaults` (`Typeface.java:1705-1741`), Material `font_family_*_material` (`donottranslate_material.xml:19-30`), and all `alias.json:3-10` aliases (`arial`, `helvetica`, `tahoma`, `verdana`, `sans-serif-thin/light/medium/black`) via `Typeface.initSystemDefaultTypefaces` (`Typeface.java:1451-1466`).
   - Replacing `sans-serif-condensed` prevents any legacy condensed layout from falling back to `Roboto-Regular.ttf` (`wdth=75`), and automatically re-targets `sans-serif-condensed-light` / `-medium`.
   - Defining `inter` + `inter-*` + `variable-*` aliases covers `VibeOSRamsFrameworkRes` `config_*FontFamily*` overlays, `FontManagerService` `config_defaultGenericFamilies` (`FontManagerService.java:284-288`, `FontManagerShellCommand.java:699-708`), AOSP 17 framework notification/AppLock `variable-*` styles (`styles_device_defaults.xml:287-306,471-509`), SystemUI (`FontStyles.kt:20-63`, `TypographyTokens.kt:149-268`), and SettingsLib Spa (`SettingsFontFamily.kt:61-75`).
   - NDK `ASystemFontIterator` (`frameworks/base/native/android/system_fonts.cpp:267,394`) and Skia (`external/skia/src/ports/SkFontMgr_android_parser.cpp:35,613-641,882-887`) also read `/product/etc/fonts_customization.xml`.
   - All 9 weights (100..900) × 2 styles (normal + italic) = 18 static Inter 4.1 TTFs are mapped explicitly (`SystemFonts.resolveVarFamilyType` returns `VARIABLE_FONT_FAMILY_TYPE_NONE`, `SystemFonts.java:154-157`), so thin/light/regular/medium/semibold/bold/extrabold/black and italics render from exact static outlines with zero synthetic bolding or oblique slanting.
   - All non-Latin script and emoji fallback families from `/system/etc/font_fallback.xml` stay appended behind Inter (`SystemFonts.java:483-528`).
2. **`VibeOSRamsFrameworkRes` (`vendor/vibeos/ui/overlays/framework-res/res/values/config.xml`):**
   - Overlays `config_bodyFontFamily` (`inter`), `config_bodyFontFamilyMedium` (`inter-medium`), `config_headlineFontFamily` (`inter`), `config_headlineFontFamilyMedium` (`inter-medium`), and `config_defaultGenericFamilies` (`inter`) (`frameworks/base/core/res/res/values/config.xml:5696,5781-5785,8638-8640`).

## On-Phone Checks (After Flashing `macan`)

1. Verify the customization file and all 18 static TTFs are present on `/product`:
   ```bash
   adb shell ls -l /product/etc/fonts_customization.xml /product/fonts/Inter-*.ttf
   adb shell cat /product/etc/fonts_customization.xml
   ```
2. Verify `FontManagerService` resolved `sans-serif`, `sans-serif-condensed`, and `inter` to `/product/fonts/Inter-*.ttf` (weights 100..900 normal + italic, no Roboto under `Named Family (sans-serif)`):
   ```bash
   adb shell dumpsys font | head -n 90
   adb shell cmd font dump sans-serif
   adb shell cmd font dump inter
   ```
3. Verify `VibeOSRamsFrameworkRes` overlay is enabled and its font configs resolve to `inter` / `inter-medium`:
   ```bash
   adb shell cmd overlay lookup android android:string/config_bodyFontFamily
   adb shell cmd overlay lookup android android:string/config_bodyFontFamilyMedium
   adb shell cmd overlay lookup android android:string/config_headlineFontFamily
   adb shell cmd overlay lookup android android:string/config_headlineFontFamilyMedium
   adb shell cmd overlay lookup android android:array/config_defaultGenericFamilies
   ```
4. Visually inspect screenshots of View-based system surfaces (no Roboto anywhere, clean Inter Medium/SemiBold/Bold weights without synthetic thickening):
   - Trigger an AOSP `AlertDialog` (e.g. a runtime permission prompt or power/uninstall confirmation) and capture: `adb exec-out screencap -p > alertdialog.png`
   - Pull down a framework-rendered notification and verify title (`variable-title-small-emphasized` -> `Inter-SemiBold.ttf`) vs body (`variable-body-medium` -> `Inter-Regular.ttf`).
   - Open a Toast, Settings sub-page, DocumentsUI picker, and IntentResolver share sheet.
   - Verify non-Latin scripts (e.g. Greek, Cyrillic, CJK, Arabic) and emoji still render via fallback chains.

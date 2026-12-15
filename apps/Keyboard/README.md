# RamsKeyboard (`org.vibeos.keyboard`)

Standalone RamsOS system input method (`InputMethodService`) replacing `LatinIME` (`overrides: ["LatinIME"]`).

## What It Is
`RamsKeyboard` provides the system software keyboard for VibeOS / RamsOS with:
- **Direct Boot awareness (`android:directBootAware="true"`):** `KeyboardSettings` stores language and feature preferences in Device-Protected (DE) storage (`createDeviceProtectedStorageContext()`), while `ClipboardHistory` keeps pinned clips in Credential-Encrypted (CE) storage and defers loading until `UserManager.isUserUnlocked` / `ACTION_USER_UNLOCKED`.
- **Dual system subtypes (`en_US` and `el_GR`):** Declared in `res/xml/method.xml` with `android:isDefault="true"` and synchronized bidirectionally between `onCurrentInputMethodSubtypeChanged` and the in-keyboard language switch key.
- **Fast offline suggestion dictionaries (`assets/dict/{en.txt,el.txt,NOTICE.txt}`):** 40,000-word English and Greek frequency lists (CC BY-SA 4.0, OpenSubtitles / FrequencyWords) indexed in a compact flat-array prefix trie with per-node `subtreeMaxWeight` branch-and-bound pruning (`P95 < 1 ms` on 5–10 letter words). Zero autocorrect and zero learning.
- **Backspace re-composition & password-field protection:** Deleting back into an immediately preceding finished word re-takes it as composing text when suggestions are allowed; all Android password variations (`TYPE_TEXT_VARIATION_*PASSWORD`, `TYPE_NUMBER_VARIATION_PASSWORD`) hide clipboard history and the `Paste` strip.
- **Non-Activity Compose host:** Uses `ComposeViewOwner` from `RamsDesignSystem` (`org.vibeos.rams.design`) with zero Material dependencies.

## Layout
- `Android.bp` — Builds `RamsKeyboard` (`android_app`, `overrides: ["LatinIME"]`, `sdk_version: "current"`, `min_sdk_version: "35"`, `product_specific: true`).
- `AndroidManifest.xml` — Direct Boot aware `<application>` and `.RamsImeService`.
- `res/xml/method.xml` — `en_US` and `el_GR` keyboard subtypes.
- `assets/dict/{en.txt,el.txt,NOTICE.txt}` — Bundled word lists and licence notice.
- `src/org/vibeos/keyboard/`:
  - `KeyboardLanguage.kt` — `KeyboardLanguage` enum (bitmask key adjacency, locale mapping) and pure `KeyboardSettingsCore`.
  - `KeyboardSettings.kt` — Device-Protected `SharedPreferences` wrapper with Compose state.
  - `Dictionary.kt` — Compact flat-array trie dictionary with branch-and-bound `propose()`.
  - `ClipboardHistoryCore.kt` / `ClipboardHistory.kt` — 1-hour recent / 60-second sensitive / CE-pinned clipboard history with Direct Boot deferral.
  - `InputPolicy.kt` — `InputMode`, `EditAction`, `WordStrip`, `InputPolicy`, `InputPort`, and `ComposingController`.
  - `RamsImeService.kt` — `InputMethodService` wiring subtypes, Direct Boot, dictionary loading, composing, and password suppression.
  - `RamsKeyboard.kt` — Interactive Compose keyboard UI on `org.vibeos.rams.design.*`.
- `tests/` — Pure-JVM JUnit host test suite (`tests/run.sh`).

## How to Build & Test
Build the APK for OnePlus 15R (`macan`):
```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug ./vos build RamsKeyboard
```

Run host tests (JVM engine suite + manifest/subtype/asset/zero-Material checks):
```bash
./vos test
# Or standalone:
bash vendor/vibeos/apps/Keyboard/tests/run.sh
```

## How to Use
Once wired into `vendor/vibeos/ui/rams.mk` and `sysconfig-vibeos-rams.xml` in task **P2.6**, `RamsKeyboard` replaces `LatinIME` and is automatically selected by AOSP 17 `InputMethodManagerService` as the default system IME (`org.vibeos.keyboard/.RamsImeService`). On a device with `adb`:
```bash
adb shell ime enable org.vibeos.keyboard/.RamsImeService
adb shell ime set org.vibeos.keyboard/.RamsImeService
```

## What Is Not Done Yet
- **Task P2.2 (Visual tray & numeric Keypad):** Aligning `RamsKeyboard.kt` to the Dec 14 11-screen `mockup/apps/Keyboard.kt` warm-grey `#E5E1D8` tray specification (round-ended keys, `"Erase"` label, `Toggle` pin, 2-step `Erase recent`) and rendering `RamsDesignSystem`'s 5-row `Keypad` for `InputMode.Number` and `InputMode.Phone` (`NumericKeyboard.kt`), plus host RNG screenshot tests.
- **Task P2.6 (Product wiring):** Adding `RamsKeyboard` to `vendor/vibeos/ui/rams.mk` and adding `org.vibeos.keyboard` (`stopped="false"`) to `vendor/vibeos/ui/config/sysconfig-vibeos-rams.xml`.
- **Task P4.1 (`RamsSettings`):** Surfacing `Open-source licences` (crediting `assets/dict/NOTICE.txt` CC BY-SA 4.0) and syncing `Settings → Keyboard` toggles with `KeyboardSettings`.

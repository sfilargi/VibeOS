# RamsKeyboard (`org.vibeos.keyboard`)

Standalone VibeOS v5 system input method (`InputMethodService`) replacing `LatinIME` (`overrides: ["LatinIME"]`).

## What Changed (VibeOS v5 Migration)
`RamsKeyboard` replaced the legacy RamsOS warm-grey Paper/Ink tray UI with the **VibeOS v5** design (`#000000` Black background, `#F4ECDB` Cream text/outlines, `#F26B1F` Orange active indicators, Inter 4.1 ExtraLight/Light typography, zero Material dependencies) while preserving every production IME capability:
- **VibeOS v5 keyboard UI (`RamsKeyboard.kt`):**
  - Pure `#000000` surface with a 1 dp cream hairline (`topDivider`) along the top edge and 5 dp top inset (`1 dp` border + `4 dp` CSS padding).
  - 44 dp top strip showing 3-column dictionary suggestions (`WordsStrip`, `1 dp` vertical hairlines matching CSS `S103`) while composing, or v5 outlined `Paste` / `Cut` / `Copy` / `Select all` / `Clipboard` (`VibeIcons.Copy` + orange `AccentDot` when open) controls when idle.
  - Four rows of 48 dp rounded-10dp keys (`6 dp` horizontal gaps, `8 dp` vertical gaps, `26 dp` row-2 horizontal inset on 9-key English letters) laid out using CSS Flexbox §9.2.3 border-box rules (`Plain` 10% cream tinted caps, `Special` 1.5 dp CSS-snapped cream outlined caps, filled cream `Enter` cap with black `VibeIcons.Enter` icon).
  - `Shift` (`VibeIcons.Shift` + orange `AccentDot` when active; underline bar for Caps Lock) switches letter keycaps to uppercase; `Delete` (`VibeIcons.Backspace`) auto-repeats after 400 ms every 60 ms; Globe (`VibeIcons.Globe`) switches English ↔ Greek (`Space` shows `"English"` / `"Ελληνικά"`).
  - Non-interactive v5 floating key-press preview bubble (`#000000` fill, `vibeOutline`, `28 sp` Inter Light) above pressed typing keys.
  - Gap-free `KeyHitArea` nearest-key touch routing, multi-touch rollover, slide-off commit, and `WindowInsets.Type.systemBars()` (`navigationBars` + IME `captionBar`) bottom clearance kept outside `KeyHitArea`.
- **Direct Boot awareness (`android:directBootAware="true"`):** `KeyboardSettings` stores language and feature preferences in Device-Protected (DE) storage (`createDeviceProtectedStorageContext()`), while `ClipboardHistory` keeps pinned clips in Credential-Encrypted (CE) storage and defers loading until `UserManager.isUserUnlocked` / `ACTION_USER_UNLOCKED`.
- **Dual system subtypes (`en_US` and `el_GR`):** Declared in `res/xml/method.xml` with `android:isDefault="true"` and synchronized bidirectionally between `onCurrentInputMethodSubtypeChanged` and the Globe language switch key.
- **Fast offline suggestion dictionaries (`assets/dict/{en.txt,el.txt,NOTICE.txt}`):** 40,000-word English and Greek frequency lists (CC BY-SA 4.0, OpenSubtitles / FrequencyWords; generator script in `tools/build_dictionaries.py`) indexed in a compact flat-array prefix trie with per-node `subtreeMaxWeight` branch-and-bound pruning (`P95 < 1 ms`). Zero autocorrect and zero learning.
- **Full printable ASCII + currency symbols (`Symbols` & `SymbolsMore`):** Page 1 (`?123`) matches `KeyboardSymbols.dc.html` character-for-character; Page 2 (`=\<`) covers all remaining printable ASCII symbols (`0x20..0x7E`) plus `€`, `£`, `¢`, `¥`, and typographic symbols across both English (`ABC`) and Greek (`ΑΒΓ`) modes.
- **Greek accents:** Single-tap tonos (`΄` → `ά έ ή ί ό ύ ώ`), double-tap dialytika (`¨` → `ϊ ϋ`), and triple-tap dialytika + tonos (`΅` → `ΐ ΰ`, uppercase `Ϊ Ϋ`).
- **VibeOS v5 numeric & phone `NumericKeyboard` (`NumericKeyboard.kt`):** Pure `#000000` surface with `topDivider`, 10% cream tinted rounded-10dp digit keys (`Inter ExtraLight` tabular numerals), outlined repeating Backspace, filled cream Enter (when `enterIsAction`), input-type-gated `.` / `+` / `-` row-4 slots, non-password Paste/Clipboard strip, and compact landscape height scaling (`screenHeightDp < 500`).
- **Password & Compose hardening:** All Android password variations (`TYPE_TEXT_VARIATION_*PASSWORD`, `TYPE_NUMBER_VARIATION_PASSWORD`) suppress clipboard history, `Paste`, `Cut`, and `Copy` (both UI and `edit()`), while keeping `Select all`. Backspace re-composition reads surrounding text before `beginBatchEdit()` for deferred-batch `InputConnection`s (`BasicTextField`).
- **Accessibility:** Single-node `clearAndSetSemantics` on every key, strip button, Paste button, and clip row (no TalkBack double-focus stops or leaked `"••••••••"` child nodes), capped font scaling inside fixed-size keycaps (`<= 1.25x`), and dynamic `heightIn(min = Grid.Row)` on `ClipRow`.
- **Keyboard settings:** Hosted in `RamsSettings` (`SetKeyboardScreen`, migrated to v5 in `vendor/vibeos/apps/Settings`) and synced live via `Settings.Secure` (`vibeos_keyboard_languages`, `vibeos_keyboard_word_suggestions`, `vibeos_keyboard_clipboard_history`).

## Deviations from VibeOS v5 Mockups
- **`SymbolsMore` (`sym2`) `<` and `>` substitution:** The handover `Keyboard.kt` `sym2` page omits ASCII `<` and `>` (including `¶` and `∆` instead). `KeyboardLayouts.SYMBOLS_MORE_ROWS` replaces `¶` and `∆` with `<` and `>` so every printable ASCII character (`0x20..0x7E`) plus `€` and `£` remains directly typeable on the Lockscreen Bouncer and in password fields without changing Page 1 (`KeyboardSymbols.dc.html`, which matches 100%).
- **Multi-tap Greek accents (`¨` / `΅`):** Extends the mockup's single-tap tonos (`΄`) with double-tap dialytika (`¨`) and triple-tap dialytika + tonos (`΅` → `ΐ`, `ΰ`, uppercase `Ϊ`, `Ϋ`) to preserve full Greek orthography.
- **Caps Lock visual indicator:** Adds a `12 x 1.5 dp` horizontal bar below `VibeIcons.Shift` alongside the orange `AccentDot` when `ShiftState.Locked` is active so Caps Lock is distinguishable from single-shot Shift (`ShiftState.Once` and `ShiftState.Off` match the mockups verbatim).
- **Production idle strip & inline clipboard panel:** When not composing a word, the 44 dp top strip offers `Paste` (for fresh clips), `Cut` / `Copy` (when text is selected on non-password fields), `Select all`, and `Clipboard` (`VibeIcons.Copy`), expanding an inline 160 dp clipboard history panel (`VibeSwitch` pinning + 2-step `Erase recent`) without shifting the window height.
- **System navigation bar clearance (no duplicate `HomeBar` in live IME):** In `RamsImeService`, `showHomeBar` defaults to `false` and the tray pads outside `KeyHitArea` by `WindowInsets.Type.systemBars()` (`navigationBars` + IME `captionBar`) with `Grid.KeyboardLow` (`22 dp`) minimum clearance so keys stay above Android's real navigation bar without drawing a duplicate handle. (`showHomeBar = true` reproduces the exact 316 dp mockup height for offline pixelmatch scoring.)
- **Non-mockup surfaces styled in v5:** `NumericKeyboard` (PIN / decimal / signed / phone), `SymbolsMore`, `Shift Once` / `Caps Lock`, `Greek Accent`, `Selection`, and `Clipboard` / `Erase recent` panels have no HTML mockups and are built on the same `VibeTheme` tokens and components.

## Layout
- `Android.bp` — Builds `RamsKeyboardLib` (`android_library`) and R8-optimized `RamsKeyboard` (`android_app`, `overrides: ["LatinIME"]`, `sdk_version: "current"`, `min_sdk_version: "35"`, `product_specific: true`, with `Android-Apache-2.0` + `SPDX-license-identifier-CC-BY-SA-4.0` license metadata).
- `AndroidManifest.xml` / `lib-manifest.xml` — Direct Boot aware `<application android:theme="@style/Theme.VibeOS">` and `.RamsImeService`.
- `res/xml/method.xml` — `en_US` and `el_GR` keyboard subtypes.
- `assets/dict/{en.txt,el.txt,NOTICE.txt}` — Bundled word lists and CC BY-SA 4.0 licence notice.
- `tools/build_dictionaries.py` — Dictionary cleaning/build script referenced by `assets/dict/NOTICE.txt`.
- `src/org/vibeos/keyboard/`:
  - `KeyboardLanguage.kt` — `KeyboardLanguage`, `AccentState`, `KeyboardLayouts` (v5 `SYMBOLS_ROWS` & `SYMBOLS_MORE_ROWS`), and `KeyboardSettingsCore`.
  - `KeyboardSettings.kt` — Device-Protected `SharedPreferences` wrapper synced with `Settings.Secure`.
  - `Dictionary.kt` — Compact flat-array trie dictionary with branch-and-bound `propose()`.
  - `ClipboardHistoryCore.kt` / `ClipboardHistory.kt` — 1-hour recent / 60-second sensitive / CE-pinned clipboard history with Direct Boot deferral and zero-polling expiry scheduling.
  - `InputPolicy.kt` — `InputMode`, `EditAction`, `WordStrip`, `InputPolicy`, `EditPort`, `InputPort`, and `ComposingController`.
  - `RamsImeService.kt` — `InputMethodService` hosting `VibeTheme { RamsKeyboard(...) }`, subtypes, Direct Boot, dictionary loading, composing, single-IPC selection sync, and password suppression.
  - `RamsKeyboard.kt` — VibeOS v5 Compose keyboard UI (`RamsKeyboard`, `RamsKeyboardTray`, `RamsKeyboardMetrics`, key preview bubble, `WordsStrip`, clipboard panel).
  - `NumericKeyboard.kt` — VibeOS v5 `TYPE_CLASS_NUMBER` / `TYPE_CLASS_PHONE` 5-row keypad surface.
- `tests/` — Pure-JVM JUnit host test suite (`tests/run.sh`).
- `robotests/` — Host Robolectric Native Graphics (`graphicsMode=NATIVE`, `sdk=36`) screenshot, pixelmatch capture, and hitbox test suite (`RamsKeyboardRoboTests`, `robotests/run.sh`).

## How to Build, Test & Score
Build the APK and Robolectric RNG test suite for OnePlus 15R (`macan`):
```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsKeyboard RamsKeyboardRoboTests
```

Run host tests (JVM engine suite + manifest/subtype/asset/license/v5/zero-Material checks):
```bash
./vos test
# Standalone JVM engine tests:
bash vendor/vibeos/apps/Keyboard/tests/run.sh
# Host Robolectric RNG screenshot & hitbox tests:
./vos shell bash vendor/vibeos/apps/Keyboard/robotests/run.sh
```

Score all 3 keyboard mockups (`KeyboardEnglish`, `KeyboardGreek`, `KeyboardSymbols`) offline against the HTML mockups at `1272 x 2800 px @ 480 dpi`:
```bash
vendor/vibeos/tools/pixelmatch/score.sh \
  --robo vendor/vibeos/apps/Keyboard/robotests/run.sh \
  --test org.vibeos.keyboard.RamsKeyboardScreenshotTest \
  --out out/host/linux-x86/v5-scores/Keyboard
```

## On-Phone Verification Checks
1. **Default IME, subtypes & v5 visual appearance:**
   ```bash
   adb shell ime list -s
   # Expected: org.vibeos.keyboard/.RamsImeService (LatinIME absent)
   adb shell settings get secure default_input_method
   # Expected: org.vibeos.keyboard/.RamsImeService
   ```
   Open any text field and confirm the keyboard renders in VibeOS v5 (`#000000` background, `1 dp` cream top hairline, `10%` cream tinted typing keys, `1.5 dp` outlined special keys, filled cream Enter key with black icon, Inter 4.1 typography, no warm-grey RamsOS tray).
2. **Shift, Caps Lock, key previews & Greek accents:**
   Tap Shift once (orange dot, uppercase keycaps, releases after one letter); double-tap Shift (orange dot + underline bar, stays uppercase); hold any letter key and confirm the `#000000` outlined key preview bubble appears above the key without blocking rollover; tap Globe to switch EN ↔ EL (`Space` reads `"English"` / `"Ελληνικά"`); in Greek, tap `΄` once (`ά`), twice (`¨` → `ϊ`), and three times (`΅` → `ΐ`).
3. **Direct Boot Bouncer & complex ASCII password:**
   Set a lockscreen password containing `_ = * # $ \ [ ] { } < > ~ ^ |` and backtick, reboot to BFU Lockscreen, tap `?123` → `=\<`, type every symbol and unlock. Switch to Greek (Globe) → `?123` and verify bottom-left shows `ΑΒΓ`, `€` is on page 1, and `=\<` opens page 2 with `£`, `<`, `>`.
4. **Password Cut/Copy suppression:**
   Open a password field (including a Compose `BasicSecureTextField` and a `VISIBLE_PASSWORD` field), type text, tap `Select all`: verify `Cut`, `Copy`, `Paste`, and `Clipboard` are NOT shown, and repeating Backspace clears the selection cleanly.
5. **Compose `BasicTextField` backspace re-composition & Cut:**
   In a Compose text field (e.g. Notes / Messages), type `"hi hello"`, tap outside composing, place cursor at end, tap Backspace once: verify result is `"hi hell"` (not `"hihello"`). Select a word and tap `Cut`: verify it cuts cleanly once.
6. **Numeric & Phone keypad + landscape height:**
   - Plain PIN field (`TYPE_CLASS_NUMBER | TYPE_NUMBER_VARIATION_PASSWORD`): row 4 has only `0` (empty left/right), no Paste strip, filled cream Enter at row 5 left, repeating outlined Backspace at row 5 right.
   - Decimal/signed field: `.` left of `0`, `-` right of `0`, Paste/Clipboard strip above keypad.
   - Phone field (`TYPE_CLASS_PHONE`): `+` left of `0`, `-` right of `0`, filled cream Enter, Paste/Clipboard strip.
   - Rotate phone to landscape: verify keypad shrinks to ~210–240 dp and the text field stays clearly visible above it.
7. **Clipboard sensitive expiry, TalkBack & large font:**
   Copy a sensitive OTP clip: verify Paste strip hides it at 60 s and it cannot be pinned. Enable TalkBack: verify each key and clip row is a single focus stop and sensitive clips announce `"Paste hidden text"` without a separate `"••••••••"` focus stop. Set Display font size to 2.0x: verify no keycap or clipboard row clips text.
8. **Settings sync & third-party licenses:**
   In `Settings → System → Keyboard`, toggle English/Greek, `Show suggestions`, and `Clipboard history` and confirm live sync in `RamsKeyboard`. In **Settings → About phone → Legal information**, confirm both the CC BY-SA 4.0 dictionary attribution (`FrequencyWords` / `Hermit Dave`) and SIL OFL 1.1 Inter 4.1 licence appear.
9. **IME navigation bar (`captionBar`) clearance & Wi-Fi password field:**
   Open `Settings → Internet` → tap a secured Wi-Fi network to open the password screen with `RamsKeyboard` visible, then verify `adb shell dumpsys input_method | grep NavigationBarFrame` reports `NavigationBarFrame` top at or below the bottom key row, tapping `?123` switches to Symbols without dismissing the IME, and neither word suggestions nor the clipboard/Paste strip appear.

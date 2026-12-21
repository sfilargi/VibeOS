# VibeKeyboard (`org.vibeos.keyboard`)

Standalone VibeOS v5 system input method (`InputMethodService`) replacing `LatinIME` (`overrides: ["LatinIME"]`).

## What Changed (VibeOS v5 Migration)
`VibeKeyboard` replaced the legacy VibeOS warm-grey Paper/Ink tray UI with the **VibeOS v5** design (`#000000` Black background, `#F4ECDB` Cream text/outlines, `#F26B1F` Orange active indicators, Inter 4.1 ExtraLight/Light typography, zero Material dependencies) while preserving every production IME capability:
- **VibeOS v5 keyboard UI (`VibeImeKeyboard.kt`):**
  - Pure `#000000` surface with a 1 dp cream hairline (`topDivider`) along the top edge and 5 dp top inset (`1 dp` border + `4 dp` padding).
  - 42 dp top strip (matching AOSP LatinIME `config_suggestions_strip_height = 40dp`, `packages/inputmethods/LatinIME/java/res/values/config.xml:71`, plus 1 dp vertical margin around 40 dp buttons) showing 3-column dictionary suggestions (`WordsStrip`, `1 dp` vertical hairlines) while composing, or v5 outlined `Paste` / `Cut` / `Copy` / `Select all` / `Clipboard` (`VibeIcons.Copy` + orange `AccentDot` when open) controls when idle.
  - Four full-width rows of **58 dp** tall rounded-10dp keys (`3 dp` horizontal gaps, `6 dp` vertical gaps, `0 dp` outer edge padding — matching AOSP LatinIME `config_keyboard_left_padding` / `config_keyboard_right_padding = 0%p` in `config-common.xml:101-102`). Live IME height is **325 dp** at `Grid.KeyboardLow` (`22 dp`) and **327 dp** with the `24 dp` gesture bar (+10.1% over the previous 295 / 297 dp), with all extra height going to the keys.
  - English 9-key row 2 replaces its former `26 dp` side indents with `1.5x` width edge keys (`a` and `l`, `60.0 dp` wide) and `1.0x` inner keys (`s..k`, `40.0 dp` wide), matching AOSP LatinIME (`rows_qwerty.xml:31-38`, `KeyboardBuilder.java:846,858`, `Key.java:581-587`) so every row reaches `x = 0` and `x = width` while preserving QWERTY stagger.
  - `Plain` 10% cream tinted caps, `Special` caps (`Shift`, `Erase`, `?123`, `=\<`, `Globe`) with no outline and no fill (owner 2026-12-19) using pure proportional weights matching AOSP LatinIME (`rows_qwerty.xml:40-51`, `row_qwerty4.xml:25-39`, no CSS border-box bonus), and filled cream `Enter` cap with black `VibeIcons.Enter` icon.
  - `Shift` (`VibeIcons.Shift` + orange `AccentDot` when active; underline bar for Caps Lock) switches letter keycaps to uppercase; `Delete` (`VibeIcons.Backspace`) auto-repeats after 400 ms every 60 ms; Globe (`VibeIcons.Globe`) switches English ↔ Greek (`Space` shows `"English"` / `"Ελληνικά"`).
  - Non-interactive v5 floating key-press preview bubble (`#000000` fill, `vibeOutline`, `28 sp` Inter Light) above pressed typing keys.
  - Gap-free `KeyHitArea` nearest-key touch routing, multi-touch rollover, slide-off commit, and `WindowInsets.Type.systemBars()` (`navigationBars` + IME `captionBar`) bottom clearance kept outside `KeyHitArea`.
  - Shared `VibeKeyboard` (`vendor/vibeos/ui/design/src/com/vibeos/ui/components/Keyboard.kt`) and `NotesVibeKeyboard` (`vendor/vibeos/apps/Notes/src/org/vibeos/notes/NotesV5Keyboard.kt`) use the same full-width 58 dp key geometry (`344 dp` total with `HomeBar`).
- **Direct Boot awareness (`android:directBootAware="true"`):** `KeyboardSettings` stores language and feature preferences in Device-Protected (DE) storage (`createDeviceProtectedStorageContext()`), while `ClipboardHistory` keeps pinned clips in Credential-Encrypted (CE) storage and defers loading until `UserManager.isUserUnlocked` / `ACTION_USER_UNLOCKED`.
- **Dual system subtypes (`en_US` and `el_GR`):** Declared in `res/xml/method.xml` with `android:isDefault="true"` and synchronized bidirectionally between `onCurrentInputMethodSubtypeChanged` and the Globe language switch key.
- **Fast offline suggestion dictionaries (`assets/dict/{en.txt,el.txt,NOTICE.txt}`):** 40,000-word English and Greek frequency lists (CC BY-SA 4.0, OpenSubtitles / FrequencyWords; generator script in `tools/build_dictionaries.py`) indexed in a compact flat-array prefix trie with per-node `subtreeMaxWeight` branch-and-bound pruning (`P95 < 1 ms`). Zero autocorrect and zero learning.
- **Full printable ASCII + currency symbols (`Symbols` & `SymbolsMore`):** Page 1 (`?123`) matches `KeyboardSymbols.dc.html` character-for-character; Page 2 (`=\<`) covers all remaining printable ASCII symbols (`0x20..0x7E`) plus `€`, `£`, `¢`, `¥`, and typographic symbols across both English (`ABC`) and Greek (`ΑΒΓ`) modes.
- **Greek accents:** Single-tap tonos (`΄` → `ά έ ή ί ό ύ ώ`), double-tap dialytika (`¨` → `ϊ ϋ`), and triple-tap dialytika + tonos (`΅` → `ΐ ΰ`, uppercase `Ϊ Ϋ`).
- **VibeOS v5 numeric & phone `NumericKeyboard` (`NumericKeyboard.kt`):** Pure `#000000` surface with `topDivider`, full-width 0 dp horizontal margin and `3 dp` key gap (`139.3 dp` wide columns on target devices), `79 dp` portrait keys (`6 dp` row gap, `455 dp` PIN height = +9.9% over 414 dp; `507 dp` with strip), 10% cream tinted rounded-10dp digit keys (`Inter ExtraLight` tabular numerals), outlined repeating Backspace, filled cream Enter (when `enterIsAction`), input-type-gated `.` / `+` / `-` row-4 slots, non-password Paste/Clipboard strip, and compact landscape height scaling (`screenHeightDp < 500`).
- **Password & Compose hardening:** All Android password variations (`TYPE_TEXT_VARIATION_*PASSWORD`, `TYPE_NUMBER_VARIATION_PASSWORD`) suppress clipboard history, `Paste`, `Cut`, and `Copy` (both UI and `edit()`), while keeping `Select all`. Backspace re-composition reads surrounding text before `beginBatchEdit()` for deferred-batch `InputConnection`s (`BasicTextField`).
- **Accessibility:** Single-node `clearAndSetSemantics` on every key, strip button, Paste button, and clip row (no TalkBack double-focus stops or leaked `"••••••••"` child nodes), capped font scaling inside fixed-size keycaps (`<= 1.25x`), and dynamic `heightIn(min = Grid.Row)` on `ClipRow`.
- **Keyboard settings:** Hosted in `VibeSettings` (`SetKeyboardScreen`, migrated to v5 in `vendor/vibeos/apps/Settings`) and synced live via `Settings.Secure` (`vibeos_keyboard_languages`, `vibeos_keyboard_word_suggestions`, `vibeos_keyboard_clipboard_history`).

## Deviations from VibeOS v5 Mockups
- **Larger full-width keys & +10% taller IME (owner decision 2026-12-19):** Overrides the `KeyboardEnglish` / `KeyboardGreek` / `KeyboardSymbols` / `NoteEdit` mockups (`48 dp` keys, `6 dp` horizontal gaps, `8 dp` row gaps, `6 dp` edge padding, `26 dp` English row-2 indent, `44 dp` strip). Keys are `58 dp` tall (+20.8%), `3 dp` horizontal gaps, `6 dp` row gaps, `0 dp` outer edge padding (`x = 0` to `x = width`), `42 dp` strip, and `1.5x` wide `a`/`l` keys on English row 2. Special keys (`Shift`, `Erase`, `?123`, `=\<`, `Globe`) have no outline (owner 2026-12-19) and use pure proportional weights. References: AOSP LatinIME `packages/inputmethods/LatinIME/java/res/values/config.xml:29-42,67,71`, `config-common.xml:101-102`, `xml/rows_qwerty.xml:25-51`, `xml/row_qwerty4.xml:25-39`, `KeyboardBuilder.java:247-272,846,858`, and `Key.java:268-274,581-594`.
- **`SymbolsMore` (`sym2`) `<` and `>` substitution:** The handover `Keyboard.kt` `sym2` page omits ASCII `<` and `>` (including `¶` and `∆` instead). `KeyboardLayouts.SYMBOLS_MORE_ROWS` replaces `¶` and `∆` with `<` and `>` so every printable ASCII character (`0x20..0x7E`) plus `€` and `£` remains directly typeable on the Lockscreen Bouncer and in password fields without changing Page 1 (`KeyboardSymbols.dc.html`, which matches 100%).
- **Multi-tap Greek accents (`¨` / `΅`):** Extends the mockup's single-tap tonos (`΄`) with double-tap dialytika (`¨`) and triple-tap dialytika + tonos (`΅` → `ΐ`, `ΰ`, uppercase `Ϊ`, `Ϋ`) to preserve full Greek orthography.
- **Caps Lock visual indicator:** Adds a `12 x 1.5 dp` horizontal bar below `VibeIcons.Shift` alongside the orange `AccentDot` when `ShiftState.Locked` is active so Caps Lock is distinguishable from single-shot Shift (`ShiftState.Once` and `ShiftState.Off` match the mockups verbatim).
- **Production idle strip & inline clipboard panel:** When not composing a word, the 42 dp top strip offers `Paste` (for fresh clips), `Cut` / `Copy` (when text is selected on non-password fields), `Select all`, and `Clipboard` (`VibeIcons.Copy`), expanding an inline 186 dp clipboard history panel (`VibeSwitch` pinning + 2-step `Erase recent`) without shifting the window height.
- **System navigation bar clearance (no duplicate `HomeBar` in live IME):** In `VibeImeService`, `showHomeBar` defaults to `false` and the tray pads outside `KeyHitArea` by `WindowInsets.Type.systemBars()` (`navigationBars` + IME `captionBar`) with `Grid.KeyboardLow` (`22 dp`) minimum clearance so keys stay above Android's real navigation bar without drawing a duplicate handle. (`showHomeBar = true` renders the `344 dp` embedded layout matching `VibeKeyboard` and `NotesVibeKeyboard`.)
- **Non-mockup surfaces styled in v5:** `NumericKeyboard` (PIN / decimal / signed / phone), `SymbolsMore`, `Shift Once` / `Caps Lock`, `Greek Accent`, `Selection`, and `Clipboard` / `Erase recent` panels have no HTML mockups and are built on the same `VibeTheme` tokens and components.

## Layout
- `Android.bp` — Builds `VibeKeyboardLib` (`android_library`) and R8-optimized `VibeKeyboard` (`android_app`, `overrides: ["LatinIME"]`, `sdk_version: "current"`, `min_sdk_version: "35"`, `product_specific: true`, with `Android-Apache-2.0` + `SPDX-license-identifier-CC-BY-SA-4.0` license metadata).
- `AndroidManifest.xml` / `lib-manifest.xml` — Direct Boot aware `<application android:theme="@style/Theme.VibeOS">` and `.VibeImeService`.
- `res/xml/method.xml` — `en_US` and `el_GR` keyboard subtypes.
- `assets/dict/{en.txt,el.txt,NOTICE.txt}` — Bundled word lists and CC BY-SA 4.0 licence notice.
- `tools/build_dictionaries.py` — Dictionary cleaning/build script referenced by `assets/dict/NOTICE.txt`.
- `src/org/vibeos/keyboard/`:
  - `KeyboardLanguage.kt` — `KeyboardLanguage`, `AccentState`, `KeyboardLayouts` (v5 `SYMBOLS_ROWS` & `SYMBOLS_MORE_ROWS`), and `KeyboardSettingsCore`.
  - `KeyboardSettings.kt` — Device-Protected `SharedPreferences` wrapper synced with `Settings.Secure`.
  - `Dictionary.kt` — Compact flat-array trie dictionary with branch-and-bound `propose()`.
  - `ClipboardHistoryCore.kt` / `ClipboardHistory.kt` — 1-hour recent / 60-second sensitive / CE-pinned clipboard history with Direct Boot deferral and zero-polling expiry scheduling.
  - `InputPolicy.kt` — `InputMode`, `EditAction`, `WordStrip`, `InputPolicy`, `EditPort`, `InputPort`, and `ComposingController`.
  - `VibeImeService.kt` — `InputMethodService` hosting `VibeTheme { VibeImeKeyboard(...) }`, subtypes, Direct Boot, dictionary loading, composing, single-IPC selection sync, and password suppression.
  - `VibeImeKeyboard.kt` — VibeOS v5 Compose keyboard UI (`VibeKeyboard`, `VibeKeyboardTray`, `VibeKeyboardMetrics`, key preview bubble, `WordsStrip`, clipboard panel).
  - `NumericKeyboard.kt` — VibeOS v5 `TYPE_CLASS_NUMBER` / `TYPE_CLASS_PHONE` 5-row keypad surface.
- `tests/` — Pure-JVM JUnit host test suite (`tests/run.sh`).
- `robotests/` — Host Robolectric Native Graphics (`graphicsMode=NATIVE`, `sdk=36`) screenshot, pixelmatch capture, and hitbox test suite (`VibeKeyboardRoboTests`, `robotests/run.sh`).

## How to Build, Test & Score
Build the APK and Robolectric RNG test suite for reference phone:
```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_<device>-cp4a-userdebug \
  ./vos build VibeKeyboard VibeKeyboardRoboTests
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
  --test org.vibeos.keyboard.VibeKeyboardScreenshotTest \
  --out out/host/linux-x86/v5-scores/Keyboard
```

## On-Phone Verification Checks
1. **Edge-to-edge typing, app resizing & taller keys (v35-keyboard-size):**
   - Open Notes or Messages and type a full sentence hitting keys at both outer screen edges (`q`, `a`, `p`, `l`, Shift, Erase, `?123`, Enter) with thumbs: verify every edge tap registers reliably without triggering system back-edge gestures unexpectedly, `a` and `l` fill the full row-2 width while `s..k` stay staggered, and key-press preview bubbles stay cleanly inside the glass.
   - Confirm the app above the keyboard (Notes editor, Messages composer, Settings Wi-Fi password dialog, Launcher search/app drawer) resizes cleanly to the new +10% IME height (`325–327 dp`) with no text input or send bar covered by the keyboard (`InputMethodService.onComputeInsets`).
   - Switch to Greek (`Globe`) and Symbols (`?123`, `=\<`): confirm every row spans flush from left edge to right edge with 58 dp keys and Greek accent `΄` reaches the right edge.
   - Open a numeric field (Calculator/PIN, decimal/signed amount, and Phone dialer/number field): confirm the 3-column keypad spans flush across the full width (`0 dp` margin, `3 dp` gaps, `79 dp` tall portrait keys) and stays compact in landscape.
2. **Default IME, subtypes & v5 visual appearance:**
   ```bash
   adb shell ime list -s
   # Expected: org.vibeos.keyboard/.VibeImeService (LatinIME absent)
   adb shell settings get secure default_input_method
   # Expected: org.vibeos.keyboard/.VibeImeService
   ```
   Open any text field and confirm the keyboard renders in VibeOS v5 (`#000000` background, `1 dp` cream top hairline, `10%` cream tinted typing keys, unoutlined `Shift`/`?123`/`Backspace`/`Globe` special keys, filled cream Enter key with black icon, Inter 4.1 typography, no warm-grey VibeOS tray).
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
   In `Settings → System → Keyboard`, toggle English/Greek, `Show suggestions`, and `Clipboard history` and confirm live sync in `VibeKeyboard`. In **Settings → About phone → Legal information**, confirm both the CC BY-SA 4.0 dictionary attribution (`FrequencyWords` / `Hermit Dave`) and SIL OFL 1.1 Inter 4.1 licence appear.
9. **IME navigation bar (`captionBar`) clearance & Wi-Fi password field:**
   Open `Settings → Internet` → tap a secured Wi-Fi network to open the password screen with `VibeKeyboard` visible, then verify `adb shell dumpsys input_method | grep NavigationBarFrame` reports `NavigationBarFrame` top at or below the bottom key row, tapping `?123` switches to Symbols without dismissing the IME, and neither word suggestions nor the clipboard/Paste strip appear.

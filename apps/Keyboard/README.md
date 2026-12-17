# RamsKeyboard (`org.vibeos.keyboard`)

Standalone RamsOS system input method (`InputMethodService`) replacing `LatinIME` (`overrides: ["LatinIME"]`).

## What It Is
`RamsKeyboard` provides the system software keyboard for VibeOS / RamsOS with:
- **Direct Boot awareness (`android:directBootAware="true"`):** `KeyboardSettings` stores language and feature preferences in Device-Protected (DE) storage (`createDeviceProtectedStorageContext()`), while `ClipboardHistory` keeps pinned clips in Credential-Encrypted (CE) storage and defers loading until `UserManager.isUserUnlocked` / `ACTION_USER_UNLOCKED`.
- **Dual system subtypes (`en_US` and `el_GR`):** Declared in `res/xml/method.xml` with `android:isDefault="true"` and synchronized bidirectionally between `onCurrentInputMethodSubtypeChanged` and the in-keyboard language switch key.
- **Fast offline suggestion dictionaries (`assets/dict/{en.txt,el.txt,NOTICE.txt}`):** 40,000-word English and Greek frequency lists (CC BY-SA 4.0, OpenSubtitles / FrequencyWords; generator script in `tools/build_dictionaries.py`) indexed in a compact flat-array prefix trie with per-node `subtreeMaxWeight` branch-and-bound pruning (`P95 < 1 ms` on 5–10 letter words). Zero autocorrect and zero learning. Declared with Soong `SPDX-license-identifier-CC-BY-SA-4.0` license metadata so `/product/etc/NOTICE.xml.gz` displays dictionary attribution in Android Settings → Legal.
- **Dec 14 warm-grey tray UI (`RamsKeyboard.kt`):** Edge-to-edge `Rams.KeyboardTray` (`#E5E1D8`) plate with `Device.Corner` (`45 dp`) top corners, no top hairline, and `Grid.KeyboardLow` (`22 dp`) bottom clearance; 10-column grid of `48 dp` round-ended keys (`6 dp` edge inset and gaps) with `Rams.Paper` typing keys (`18 sp` Regular), `Rams.DarkTone` command keys (`15 sp` Medium words `"Erase"`, `"123"`, `"#+="`, `"ABC"`/`"ΑΒΓ"`, `"ΕΛ"`, `"EN"`, `"Cut"`, `"Copy"`, `"Select all"`), and `Rams.Orange` `Enter` only when `enterIsAction` is true.
- **Full printable ASCII + currency symbols (`Symbols` & `SymbolsMore`):** Reaching page 2 via `#+=` in row 3 col 1 of `123` (and returning via `123`) covers every printable ASCII character (`0x20..0x7E`) plus `€`, `£`, `¥`, and `•` across the 10-column grid in both English (`ABC`) and Greek (`ΑΒΓ`) modes.
- **Greek accents:** Single-tap tonos (`ά έ ή ί ό ύ ώ`), double-tap dialytika (`ϊ ϋ`), and triple-tap dialytika + tonos (`ΐ ΰ`, uppercase `Ϊ Ϋ`).
- **Numeric & phone `Keypad` mode (`NumericKeyboard.kt`):** Renders a 5-row round-ended Braun keypad on `Rams.KeyboardTray` for `TYPE_CLASS_NUMBER` and `TYPE_CLASS_PHONE`:
  - Row 4 uses its empty slots left and right of `0` only where the field allows them: `.` (`TYPE_NUMBER_FLAG_DECIMAL`) or `+` (`TYPE_CLASS_PHONE`) left of `0`, and `-` (`TYPE_NUMBER_FLAG_SIGNED` or `TYPE_CLASS_PHONE`) right of `0`.
  - Row 5 places `Enter` (orange when `enterIsAction`, dark otherwise) at the left and press-and-hold repeating `Erase` at the right.
  - Non-password numeric/phone fields include the top Paste / edit / Clipboard strip and inline clipboard panel; password PIN fields omit it.
  - In landscape (`screenHeightDp < 500`), key height and padding scale down (`210–240 dp` total) so the input field stays visible on the `424 dp` landscape viewport.
- **Password & Compose hardening:**
  - All Android password variations (`TYPE_TEXT_VARIATION_*PASSWORD`, `TYPE_NUMBER_VARIATION_PASSWORD`) suppress clipboard history, `Paste`, `Cut`, and `Copy` (both UI and `edit()`), while keeping `Select all` to clear mistyped input.
  - Backspace re-composition reads surrounding text before `beginBatchEdit()` so deferred-batch `InputConnection`s (Jetpack Compose `BasicTextField` / `RecordingInputConnection`) never corrupt text.
  - `edit()` avoids double-firing Cut/Copy when Compose `performContextMenuAction` dispatches synthesized `KEYCODE_CUT`/`KEYCODE_COPY` and returns `false`.
  - `onUpdateSelection()` uses a single `getSurroundingText()` IPC and skips `getCursorCapsMode()` when no auto-cap flags are set.
  - `ClipboardHistory` reads explicit `Item.text` only (no main-thread `ContentProvider` `coerceToText` I/O), caps clips at 16 KB, enforces 60 s expiry on `fresh` sensitive clips, unpins any colliding clip re-copied as sensitive, stops listening when disabled, and schedules one-shot exact expiry timers only while `RESUMED`.
- **Accessibility:** Single-node `clearAndSetSemantics` on every key, strip button, Paste button, and clip row (no TalkBack double-focus stops or leaked `"••••••••"` child nodes), capped font scaling inside fixed-size keycaps (`<= 1.25x`), and dynamic `heightIn(min = Grid.Row)` on `ClipRow`.

## Deviations from Dec 14 Static Mockup
- **`Symbols` row 3 col 1 (`#+=`) & `SymbolsMore` layer (Release 19 owner decision B-1):** Replaced the Dec 14 mockup's empty spacer in row 3 col 1 of `Symbols` with `#+=` to reach a second 10-column symbols page covering all remaining printable ASCII symbols plus `€` and `£` (prevents Bouncer password lockout on OTA).
- **Greek Symbols return key (`ΑΒΓ`):** Uses `language.lettersLabel` (`"ΑΒΓ"` in Greek, `"ABC"` in English) instead of hardcoding `"ABC"`.
- **Numeric / Phone keypad slots, `Enter`, Paste strip, and landscape cap (Release 19 owner decision B-4):** Extends the 5-row keypad with `.`/`+` left of `0` and `-` right of `0` only where the field's `InputType` permits, orange `Enter` at row 5 left, repeating `Erase` at row 5 right, the Paste/Clipboard strip on non-password fields, and compact height in landscape.

## Layout
- `Android.bp` — Builds `RamsKeyboardLib` (`android_library`) and R8-optimized `RamsKeyboard` (`android_app`, `overrides: ["LatinIME"]`, `sdk_version: "current"`, `min_sdk_version: "35"`, `product_specific: true`, with `Android-Apache-2.0` + `SPDX-license-identifier-CC-BY-SA-4.0` license metadata).
- `AndroidManifest.xml` / `lib-manifest.xml` — Direct Boot aware `<application>` and `.RamsImeService`.
- `res/xml/method.xml` — `en_US` and `el_GR` keyboard subtypes.
- `assets/dict/{en.txt,el.txt,NOTICE.txt}` — Bundled word lists and CC BY-SA 4.0 licence notice.
- `tools/build_dictionaries.py` — Dictionary cleaning/build script referenced by `assets/dict/NOTICE.txt`.
- `src/org/vibeos/keyboard/`:
  - `KeyboardLanguage.kt` — `KeyboardLanguage`, `AccentState`, `KeyboardLayouts`, and `KeyboardSettingsCore`.
  - `KeyboardSettings.kt` — Device-Protected `SharedPreferences` wrapper with Compose state.
  - `Dictionary.kt` — Compact flat-array trie dictionary with branch-and-bound `propose()`.
  - `ClipboardHistoryCore.kt` / `ClipboardHistory.kt` — 1-hour recent / 60-second sensitive / CE-pinned clipboard history with Direct Boot deferral and zero-polling expiry scheduling.
  - `InputPolicy.kt` — `InputMode`, `EditAction`, `WordStrip`, `InputPolicy`, `EditPort`, `InputPort`, and `ComposingController`.
  - `RamsImeService.kt` — `InputMethodService` wiring subtypes, Direct Boot, dictionary loading, composing, single-IPC selection sync, and password suppression.
  - `RamsKeyboard.kt` — Dec 14 warm-grey tray Compose keyboard UI (`RamsKeyboard` and stateless `RamsKeyboardTray`).
  - `NumericKeyboard.kt` — `TYPE_CLASS_NUMBER` / `TYPE_CLASS_PHONE` 5-row `Keypad` surface on `Rams.KeyboardTray`.
- `tests/` — Pure-JVM JUnit host test suite (`tests/run.sh`).
- `robotests/` — Host Robolectric Native Graphics (`graphicsMode=NATIVE`, `sdk=36`) screenshot and interaction test suite (`RamsKeyboardRoboTests`, `robotests/run.sh`).

## How to Build & Test
Build the APK and Robolectric RNG test suite for OnePlus 15R (`macan`):
```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsKeyboard RamsKeyboardRoboTests
```

Run host tests (JVM engine suite + manifest/subtype/asset/license/zero-Material checks):
```bash
./vos test
# Or standalone JVM engine tests:
bash vendor/vibeos/apps/Keyboard/tests/run.sh
# And host Robolectric RNG screenshot tests:
./vos shell bash vendor/vibeos/apps/Keyboard/robotests/run.sh
```

## On-Phone Verification Checks
1. **Default IME & subtypes:**
   ```bash
   adb shell ime list -s
   # Expected: org.vibeos.keyboard/.RamsImeService (LatinIME absent)
   adb shell settings get secure default_input_method
   # Expected: org.vibeos.keyboard/.RamsImeService
   ```
2. **Direct Boot Bouncer & complex ASCII password (B-1):**
   Set a lockscreen password containing `_ = * # $ \ [ ] { } < > ~ ^ | `` ` ``, reboot to BFU Lockscreen, tap `123` → `#+=`, type every symbol and unlock. Switch to Greek (`ΕΛ`) → `123` and verify bottom-left shows `ΑΒΓ`, `#+=` opens page 2 with `€` and `£`.
3. **Password Cut/Copy suppression (B-2):**
   Open a password field (including a Compose `BasicSecureTextField` and a `VISIBLE_PASSWORD` field), type text, tap `Select all`: verify `Cut`, `Copy`, `Paste`, and `Clipboard` are NOT shown, and `Erase` clears the selection cleanly.
4. **Compose `BasicTextField` backspace re-composition (B-3) & Cut (B-13):**
   In a Compose text field (e.g. RamsOS Notes / Messages), type `"hi hello"`, tap outside composing, place cursor at end, tap `Erase` once: verify result is `"hi hell"` (not `"hihello"`). Select a word and tap `Cut`: verify it cuts cleanly once.
5. **Numeric & Phone keypad + landscape height (B-4):**
   - Plain PIN field (`TYPE_CLASS_NUMBER | TYPE_NUMBER_VARIATION_PASSWORD`): row 4 has only `0` (empty left/right), no Paste strip, orange `Enter` at row 5 left, repeating `Erase` at row 5 right.
   - Decimal/signed field: `.` left of `0`, `-` right of `0`, Paste strip above keypad.
   - Phone field (`TYPE_CLASS_PHONE`): `+` left of `0`, `-` right of `0`, orange `Enter`, Paste strip.
   - Rotate phone to landscape: verify keypad shrinks to ~210–240 dp and the text field stays clearly visible above it.
6. **Clipboard sensitive expiry & TalkBack / large font (B-5, B-10):**
   Copy a sensitive OTP clip: verify Paste strip hides it at 60 s and it cannot be pinned. Enable TalkBack: verify each key and clip row is a single focus stop and sensitive clips announce `"Paste hidden text"` without a separate `"••••••••"` focus stop. Set Display font size to 2.0x: verify no keycap or clipboard row clips text.
7. **On-device CC BY-SA 4.0 license notice (B-15):**
   Open **Settings → About phone → Legal information → Third-party licenses** (or inspect `/product/etc/NOTICE.xml.gz`):
   ```bash
   adb shell zcat /product/etc/NOTICE.xml.gz | grep -E "FrequencyWords|CC BY-SA 4.0|Hermit Dave"
   # Expected: matching attribution lines from assets/dict/NOTICE.txt
   ```
8. **IME navigation bar (`captionBar`) clearance & Wi-Fi password field:**
   Open RamsSettings → Internet → tap a secured Wi-Fi network to open the password screen with `RamsKeyboard` visible, then check:
   ```bash
   adb shell dumpsys input_method | grep NavigationBarFrame
   # Expected: NavigationBarFrame frame top equals the keyboard tray's bottom key row bottom or lower (frame.top >= bottomRow.bottom)
   ```
   Tap `123` (bottom-left): verify the keyboard switches to the Symbols layer and stays open (does not dismiss the IME via Back). Verify neither word suggestions nor the clipboard/Paste strip appear on the Wi-Fi password field.

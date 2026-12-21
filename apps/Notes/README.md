# RamsNotes (`vendor/vibeos/apps/Notes/`)

Standalone VibeOS v5 Notes application (`org.vibeos.notes`, `/product/app/RamsNotes`) backed by local-only SQLite storage with zero network access or permissions.

## What Changed (VibeOS v5 Migration)

- **Design system & theme:** Replaced all legacy RamsOS (`org.vibeos.rams.design.*`) composables, Paper/Ink tokens, and `Theme.RamsOS` with the VibeOS v5 design system (`RamsDesignSystem`, `com.vibeos.ui.*`, `Theme.VibeOS`, `VibeTheme`, `#000000` black / `#F4ECDB` cream / `#F26B1F` orange, Inter 4.1 ExtraLight & Light, zero Material dependencies) and dark edge-to-edge system bar icons (`SystemBarStyle.dark`).
- **Mockup screens ported (`>= 99%` pixel match on target devices `1272 × 2800` @ 480 dpi):**
  - **`NotesList` (`NotesListContent`):** `ListScreen` with `ScreenHeader("Notes", HeaderNav.home)` + Search button, 2-column grid of outlined `20 dp` cards (`150 dp` min height, CSS border-box `16 dp + cssBorderInset()` padding, title / body snippet / relative or short date), and floating `"New note"` cream pill (`FloatingPillButton`). Shows a `Deleted` section & `ListRow` below the grid only when soft-deleted notes exist.
  - **`NoteEdit` (`NoteEditorContent`):** `VibeScreen` with `ScreenHeader("", HeaderNav.back)` and `Add checklist`, `Share`, and `More options` circular icon buttons; `30 sp` ExtraLight title, `13 sp` faint edited timestamp (`"Edited just now"`, `"Edited today at HH:mm"`, etc.), and `18 sp` / `1.55 em` body with orange caret and selection colors.
- **Native non-mockup screens rebuilt on v5 components:**
  - **`NotesSearch` (`NotesSearchContent`):** Search header following the `MsgSearch` v5 pattern filtering real active notes live into the 2-column card grid.
  - **`NotesDeleted` (`NotesDeletedContent`):** Soft-deleted notes list (`ListRow`s) with `SectionLabel("Erase")` and `ListRow("Erase deleted notes")`.
  - **`DeletedNoteDetail` (`DeletedNoteDetailContent`):** Read-only view of a soft-deleted note with a filled cream `Put back` `PillButton`.
  - **`NotesErase` (`NotesEraseContent`):** Step 2 of 2-step permanent Erase with plain-English loss copy and filled cream `Erase N notes` `PillButton`.
- **Preserved & newly wired real behaviour:**
  - Existing local SQLite database (`rams_notes.db`, `notes(_id, text, edited_at, deleted_at)`), debounced auto-save, blank-new-note discard on Back, clearing-existing-note soft-delete guard, 1-step reversible soft Delete (`Put back`), 2-step permanent Erase, and incoming `ACTION_SEND` (`text/plain`) ingestion stay intact. First line of `text` maps to Title and remaining lines to Body (`Note.splitTitleAndBody` / `Note.combineTitleAndBody`) with zero schema migration.
  - **Search:** Live case-insensitive filtering over real SQLite-backed `activeNotes`.
  - **Add checklist:** Appends a plain-text checklist line (`☐ `) to the note body.
  - **Share:** Launches `Intent.createChooser(Intent(Intent.ACTION_SEND), "Share note")` with `text/plain` payload.
  - **More options:** Opens an outlined v5 action card showing live word count and 1-step soft `Delete`.

## Deviations from the Mockups

- **System IME (`RamsKeyboard`) in live editing:** On-device `NoteEditorContent` uses real Compose `BasicTextField`s with `navigationBarsPadding()` + `imePadding()` so Android invokes `RamsKeyboard` (`InputMethodService`), rather than drawing an embedded in-app keyboard. Passing `embeddedKeyboard` renders the full-frame `NoteEdit.dc.html` layout with `TextWithCaret` and `NotesVibeKeyboard` for pixelmatch verification.
- **`NotesVibeKeyboard` local variant:** Implements CSS Flexbox §9.2.3 bordered-key base width (`2 * snapBorderWidth(outline)`) and suggestion-divider width subtraction (mirroring `MessagesV5Parts.kt`) because shared `VibeKeyboard` does not yet apply CSS border-box base widths on key rows. Listed for `v5-design` upstreaming.
- **Plain-text checklist items:** Tapping `Add checklist` inserts `☐ ` plain text rather than structured interactive checkboxes so existing SQLite plain-text storage (`notes.text`) remains backwards-compatible.
- **`Deleted` section on `NotesList`:** Hidden when `deletedCount == 0` (matching `NotesList.dc.html`); shown below the card grid when soft-deleted notes exist so `Put back` and 2-step `Erase` remain reachable.

## How to Build & Test

- **Build for target devices:**
  ```bash
  flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_<device>-cp4a-userdebug \
    ./vos build RamsNotes RamsNotesRoboTests
  ```
- **Host unit + manifest/Soong tests (`./vos test`):**
  ```bash
  ./vos test
  ```
- **Robolectric SQLite, Compose UI flow, and screenshot tests (`1272 × 2800` @ 480 dpi):**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Notes/robotests/run.sh
  ```
- **Offline containerized v5 pixelmatch scoring:**
  ```bash
  vendor/vibeos/tools/pixelmatch/score.sh \
    --robo vendor/vibeos/apps/Notes/robotests/run.sh \
    --test org.vibeos.notes.NotesScreenshotTest \
    --out out/host/linux-x86/v5-scores/Notes
  ```

## On-Phone Verification Checks (target device)

1. Launch `Notes` from Launcher: verify pure `#000000` background, light status/navigation bar icons (`SystemBarStyle.dark`), Inter 4.1 typography, crisp `1.5 dp` cream card outlines, and no flash of light theme on cold start (`Theme.VibeOS`).
2. Tap `"New note"`: confirm `RamsKeyboard` opens smoothly, `imePadding()` keeps the scrollable note body above the soft keyboard, typing in Title and pressing IME Next moves focus to Body, and backing out with empty fields discards the note cleanly.
3. Tap `Add checklist` (`✓`), `Share` (verify Android IntentResolver chooser opens in v5 dark theme with the note text), and `More options` (`⋮`) → verify word count and 1-step `Delete` into `Deleted`.
4. Open `Search` (`🔍`), filter notes, open a match, then verify `Deleted` → read-only detail → `Put back` and `Deleted` → `Erase deleted notes` → `Erase N notes`.
5. Share plain text from another app (`Share → Notes` via `ACTION_SEND` `text/plain`): confirm the shared subject becomes the note title and body becomes the note body, persisted across process kill and relaunch.

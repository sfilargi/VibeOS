# RamsNotes (`vendor/vibeos/apps/Notes/`)

Standalone RamsOS Notes application (`org.vibeos.notes`, `/product/app/RamsNotes`) backed by local-only SQLite storage with zero network access or permissions.

## What It Is

- **Plain-text sheets, no titles or folders:** Every line is set at `17 sp` in `Rams.Ink` on `Rams.Paper` (`#F2F2F0`).
- **Day-grouped list (`NotesListContent`):** Active notes grouped by `Today`, `Yesterday`, `This week`, and `Earlier` in `TimeRow`s (`HH:mm` for today/yesterday, `d MMM` earlier), showing up to 2 lines with line breaks joined by `·`.
- **Single-note editor (`NoteEditorContent`):** Untitled `Header(null, back = "Notes")`, quiet status line (`"Edited today at HH:MM  ·  N words"`), `BasicTextField` with `RamsTextSelectionColors`, `Delete` red side-act at footer left, and `Done` forward act at footer right while writing (hiding the keyboard). Opening `New note` and pressing `Back` with no text discards the blank note cleanly without putting it in `Deleted`.
- **Unified Delete and 2-step Erase:**
  - `Delete` is 1 step and reversible, moving the note into the `Deleted` `PageRow` at the end of the list (`NotesDeletedContent`, never auto-emptied).
  - Opening a deleted note (`DeletedNoteDetailContent`) displays its text read-only with `Put back` at footer right.
  - `Section("Erase")` → `PageRow("Erase deleted notes")` → `NotesEraseContent` states the exact loss in plain words with the filled red `Erase N notes` (`main = true`) button at footer left.
- **`ACTION_SEND` (`text/plain`) receiver:** Sharing plain text (e.g. from Browser `Share → Notes`) creates a note directly in SQLite and opens it.

## How to Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsNotes RamsNotesRoboTests
```

## How to Test

- **Pure-JVM unit tests + manifest/Soong checks (`./vos test`):**
  ```bash
  ./vos test
  ```
- **Host Robolectric SQLite, Compose UI, and RNG screenshot tests (at `1272 × 2800` `macan` geometry):**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Notes/robotests/run.sh
  ```

## What Is Not Done Yet

- Product wiring into `vendor/vibeos/ui/rams.mk` (deferred to Phase 5 integration in task `P5.7`).
- On-device runtime verification on OnePlus 15R (`macan`), including soft-keyboard (`RamsKeyboard`) `imePadding()` behaviour and `Browser → Share → Notes` round-trip.

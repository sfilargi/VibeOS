# RamsPeople (`org.vibeos.people`)

Privileged VibeOS v5 address book replacing AOSP `Contacts` (`overrides: ["Contacts"]`) while keeping system `ContactsProvider` and `ContactsPicker` intact. Holds `android.app.role.SYSTEM_CONTACTS` via `config_systemContacts` in `VibeOSRamsFrameworkRes` (a `static="true"` role in AOSP 17, so both clean installs and OTA upgrades receive it automatically).

## What Changed (VibeOS v5 UI)

All UI surfaces were migrated from legacy RamsOS Paper/Ink composables (`org.vibeos.rams.design.*`) to the VibeOS v5 Black (`#000000`) / Cream (`#F4ECDB`) / Orange (`#F26B1F`) design system (`com.vibeos.ui.*`, `VibeTheme`, Inter 4.1 ExtraLight/Light, zero Material dependencies, zero network access):

- **Contacts list (`PhoneContactsScreen`, mockup `PhoneContacts`):** `ListScreen` with `ScreenHeader` (Home, Search, More), `Create new contact` row (`IconBadge(VibeIcons.UserPlus)`), alphabetical `SectionLabel` headings, `72 dp` contact rows with `InitialBadge`, inline search pill, soft-deleted `Deleted` entry, and `Files` section (`Import from file` / `Export to file`).
- **Contact details (`PhoneContactDetailsScreen`, mockup `PhoneContactDetails`):** Untitled header with Favorite toggle (`ContactsContract.Contacts.STARRED`), Edit (`Pen`), and More (`MoreVertical`, opens quick inline details); `112 dp` `InitialBadge` and `38 sp` name; 4-action row (`Call`, `Text`, `Video`, `Email`); multi-number `Chip` selector (`IS_SUPER_PRIMARY`) when a person has more than one phone number; `Contact info` rows with inline action buttons (`Video`, `Message`, `Mail`, `MapPin`); `More` section (`Share contact` as `.vcf`, `Add to emergency contacts`, `Call history` -> timeline, `Block numbers`, `Delete contact`).
- **Edit & New contact (`PhoneEditContactScreen` / `PhoneNewContactScreen`, mockups `PhoneEditContact`, `PhoneNewContact`):** `Cancel` (`×`) and filled `Save` pill in header, `96 dp` photo circle (solid for edit, dashed for new) with `Change picture` / `Add picture`, underline inputs (`First name`, `Last name`, `Company`, `Phone` + cycleable type pill, `Email` + cycleable type pill, `Address` + cycleable type pill, `Birthday`, `Notes`), dynamic `Add phone` and `Add email` rows, and `More fields`.
- **Messages & calls timeline (`MomScreen`, mockup `Mom`):** Contact header with clickable name and `Pen` button to open `MomDetails`, chronologically grouped real `CallLog.Calls` + `Telephony.Sms` timeline (filtered queries, honest empty state when none exist), and floating bottom composer (hands off message text via `ACTION_SENDTO` `smsto:` with `sms_body`) + `60 dp` Call button.
- **Quick inline details (`MomDetailsScreen`, mockup `MomDetails`):** Tap-to-edit `77 dp` CSS content-box rows (`Name`, `Mobile`, `Work`, `Email`, `Address`, `Birthday`) with inline `PeopleUnderlineInput` and trailing `44 dp` Call/Email/Directions buttons, `Favorite` `SwitchRow`, and bottom `Delete contact` row.
- **Native non-mockup screens (v5 look):** `PeopleDeletedScreen`, `PeopleDeletedPersonScreen` (with header `Put back` pill), `PeopleEraseScreen`, and all 5 vCard transfer screens (`VCardImportConfirmContent`, `VCardTransferProgressContent`, `VCardImportResultContent`, `VCardImportLoadingContent`, `VCardImportErrorContent`).
- **Data & system integration preserved:** `ContactsProvider` in-place diff updates (`StructuredName`, `Phone`, `Email`, `StructuredPostal`, `Organization`, `Event.TYPE_BIRTHDAY`, `Note`, `STARRED`), local SQLite `PeopleDeletedStore` (`rams_people_deleted.db`, schema v2 preserving company/birthday/starred), streaming iPhone/iCloud vCard 3.0 + 2.1 + 4.0 import/export/share (`VCardEngine`, `VCardTransferService`, `VCardImportActivity`), and `MAIN`/`VIEW`/`INSERT`/`EDIT`/`INSERT_OR_EDIT`/`PICK` intents.

## Deviations From Mockups & Stock

- **Standalone People header vs `PhoneContacts` Phone chrome:** In `PeopleActivity`, `PhoneContactsScreen` shows `"People"` (or `"Choose a person"` in `ACTION_PICK` mode) with inline search, `Deleted`, and `Files` (`Import from file` / `Export to file`) instead of the 4-tab Phone dialer bar and dialpad FAB (which live in `RamsPhone`). Passing `showPhoneChrome = true` renders the exact `PhoneContacts` mockup layout through the same composable.
- **Unbacked mockup controls show honest notices (no fake data):**
  - `Add picture` / `Change picture` (contact photo picker not yet wired in `RamsPeople`).
  - `More fields` (`Nickname, website, relationship, label` editor rows not yet wired).
  - `Video` action buttons (carrier ViLTE not wired in `RamsPeople`).
  - `Add to emergency contacts` (points user to Settings).
  - `Block numbers` (points user to Phone, which holds `BlockedNumberContract` write access).
- **SMS composer in `MomScreen`:** `RamsPeople` intentionally does not hold `SEND_SMS`; sending a message launches `ACTION_SENDTO` `smsto:<number>` with `sms_body` in the Messages app.
- **`AndroidManifest.xml` theme attribute:** Keeps `@style/Theme.RamsOS` (an alias of `@style/Theme.VibeOS` in `RamsDesignSystem`) because shared host test `vendor/vibeos/tools/vblobs/tests/test_rams_people_host.py:89` asserts that exact attribute string.
- **vCard single-contact `Share` & photo downscaling:** Unchanged from stock-deviation rules — writes vCard 3.0 UTF-8 to `cacheDir/vcard/<Name>.vcf` served via `FileProvider`, downscales inline `PHOTO` blobs > 512 KiB to <= 720 px JPEG, and ignores external `http://`/`https://` `PHOTO` URLs (`RamsPeople` holds no `INTERNET` permission).

## On-Phone Verification Checks

```bash
# 1. Confirm RamsPeople handles VIEW/SEND for vCard MIME types
adb shell cmd package resolve-activity --brief -a android.intent.action.VIEW -t text/x-vcard
# Expected: org.vibeos.people/.VCardImportActivity

adb shell cmd package resolve-activity --brief -a android.intent.action.VIEW -t text/vcard
# Expected: org.vibeos.people/.VCardImportActivity

adb shell cmd package resolve-activity --brief -a android.intent.action.SEND -t text/x-vcard
# Expected: org.vibeos.people/.VCardImportActivity

# 2. Confirm RamsPeople holds no INTERNET permission
adb shell dumpsys package org.vibeos.people | grep -E "INTERNET|CONTACTS|NOTIFICATIONS"
# Expected: READ_CONTACTS, WRITE_CONTACTS, POST_NOTIFICATIONS granted; no INTERNET

# 3. Manual checks on OnePlus 15R (macan):
# - Open People: verify pure black #000000 background, cream #F4ECDB Inter Light/ExtraLight type,
#   and orange #F26B1F accent (zero RamsOS paper #F2F2F0 surfaces anywhere).
# - Create a new contact (First name, Last name, Company, Phone with type cycling, Email,
#   Address, Birthday, Notes, Add phone, Add email) -> Save -> verify persistence in ContactsProvider.
# - Open a contact -> toggle Favorite star -> verify STARRED updates in ContactsProvider and Phone.
# - On a contact with multiple numbers -> switch "Number to call and message" chip -> tap Call ->
#   verify chosen number dials.
# - Tap Call history -> verify real CallLog + SMS timeline renders on MomScreen; tap Edit pen ->
#   verify inline editing on MomDetailsScreen saves changes back to ContactsProvider.
# - Delete contact -> verify 1-step move to Deleted -> Put back restores all fields (including
#   company, birthday, starred) -> Delete again -> Erase permanently clears Deleted.
# - Import/Export/Share .vcf flows with DocumentsUI, Open-with from Files/Mail/Messages, and
#   Share sheet (<Name>.vcf).
# - Verify ACTION_PICK from a third-party app returns the selected contact/phone/email URI.
# - Pinned "Search people" bar (PhoneContactsScreen, owner 2026-12-19): moved PeopleSearchBar into
#   shared PinnedListScreen (FloatingSearchPill, 16 dp below title row when search or pick mode is
#   active; PhoneContacts mockup at rest unchanged at 99.55%). Tap Search in People and confirm the
#   search bar sits right under the title, is fully bright, stays put while contacts scroll, and
#   rows fade cleanly under the block.
```

## How It Is Built

From `/home/localadmin/Projects/VibeOS`:

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
    ./vos build RamsPeople RamsPeopleRoboTests
```

## How to Test & Score

```bash
# Pure-JVM formatting, grouping, search, and draft tests (also run by ./vos test)
bash vendor/vibeos/apps/People/tests/run.sh

# Host Robolectric Native Graphics (1272 x 2800) v5 screenshot, flow, store & vCard tests
./vos shell bash vendor/vibeos/apps/People/robotests/run.sh

# Offline containerized pixelmatch scoring across all 6 mockups
vendor/vibeos/tools/pixelmatch/score.sh \
  --robo vendor/vibeos/apps/People/robotests/run.sh \
  --test org.vibeos.people.PeopleScreenshotTest \
  --out out/host/linux-x86/v5-scores/People

# Full VibeOS host test suite
./vos test
```

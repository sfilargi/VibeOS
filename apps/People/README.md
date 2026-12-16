# RamsPeople (`org.vibeos.people`)

Privileged RamsOS address book replacing AOSP `Contacts` (`overrides: ["Contacts"]`) while keeping system `ContactsProvider` and `ContactsPicker` intact. Holds `android.app.role.SYSTEM_CONTACTS` via `config_systemContacts` in `VibeOSRamsFrameworkRes` (a `static="true"` role in AOSP 17, so both clean installs and Release 18 -> Release 19 OTA upgrades receive it automatically).

## What It Is

Implements all 10 screens of `mockup/apps/People.kt` strictly on `RamsDesignSystem` (zero Material dependencies, zero network access, zero favourites or algorithmic ranking):

- **List (`people-list`, `people-list-end`, `people-empty`):** Alphabetical by display name as written under `Section("A")` labels, `62 dp` tile-free rows, full hairlines, filled `Search people` `Field`, `"N people"` count and `New person` forward act, `PageRow("Deleted")` when deleted entries exist, and a `Files` section with `Import from file` and `Export to file`.
- **Person page (`people-person`, `people-person-numbers`):** Untitled header with `Back` to `People`, `34 sp` Light `Name`, detail rows for numbers, emails, addresses, and note, explicit `Choice("Number to call and message", ...)` stored on `ContactsContract.Data.IS_SUPER_PRIMARY` when a person has multiple numbers, live `In Phone`, `In Messages`, `Edit`, and `Share` (as `.vcf`) rows, red side-act `Delete` at footer left, and filled green `Call` (`main = true`) at footer right.
- **New / Edit form (`people-new`, `people-edit`):** `FormField`, `FieldPair` (`112 dp` human-written kind fields with trailing blank row to add more), `BackNote`, and `Save`.
- **Delete & Erase (`people-deleted`, `people-deleted-person`, `people-erase`):** 1-step reversible `Delete` removes the contact from `ContactsProvider` and snapshots every field in local SQLite (`PeopleDeletedStore`, `rams_people_deleted.db`, never auto-emptied) so `Put back` restores it faithfully; 2-step `Erase` permanently clears Deleted.
- **vCard import, export & share (`VCardEngine`, `VCardTransferService`, `VCardImportActivity`):** Built on AOSP's `com.android.vcard` (`frameworks/opt/vcard`) with streaming O(single-contact) parsing, Binder-safe batched `ContactsContract` inserts into the local/device account (`null` account name/type), cancellable foreground progress + completion notifications (`"Imported N contacts"` / `"Exported N contacts"`), no silent duplicate merging (matching stock), and full iPhone / iCloud vCard 3.0 compatibility (`itemN.X-ABLabel` standard & custom labels, `PHOTO;ENCODING=b` inline folded base64 with >512 KiB downscaling, `BDAY` with `X-APPLE-OMIT-YEAR` / `--MMDD`, `X-ABDATE` anniversaries, `X-ABRELATEDNAMES`, `X-SOCIALPROFILE`, `ORG`/`TITLE`, `NICKNAME`, `NOTE`, `X-PHONETIC-*`, plus vCard 2.1 `CHARSET`/`QUOTED-PRINTABLE` and vCard 4.0 `data:` photos).
- **System intents:** `MAIN` (`LAUNCHER`, `APP_CONTACTS`), `VIEW`, `INSERT`, `EDIT`, `INSERT_OR_EDIT`, and `PICK` on `ContactsContract` MIME types; `VCardImportActivity` handles `ACTION_VIEW` and `ACTION_SEND` for `text/x-vcard`, `text/vcard`, and `text/directory`.

## Deviations From Stock

- Single-contact `Share` composes vCard 3.0 UTF-8 via `VCardComposer` into `cacheDir/vcard/<Name>.vcf` served through `androidx.core.content.FileProvider` (`org.vibeos.people.fileprovider`) rather than `ContactsContract.Contacts.CONTENT_VCARD_URI` (which defaults to vCard 2.1 and lacks a `.vcf` filename).
- Inline `PHOTO` blobs larger than 512 KiB are downscaled to <= 720 px JPEG before inserting into `ContactsContract` so Binder's 1 MiB IPC transaction limit cannot fail on full-resolution iPhone contact photos.
- External `http://`/`https://` `PHOTO` URLs are ignored because `RamsPeople` holds no `INTERNET` permission.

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

# 3. Manual checks on device:
# - In People -> Files -> Import from file: tap the FILE NAME (not only the right-hand
#   preview icon) of an iPhone/iCloud exported .vcf in DocumentsUI, verify it returns to
#   RamsPeople and opens the confirm count screen ("Import N people from <file>?"), progress
#   notification with Cancel, completion notification "Imported N contacts", and custom
#   labels / phonetic names / birthday / anniversary / photo.
# - Tap a .vcf attachment in Files, Mail, or Messages -> verify Open-with opens "Import to People"
#   with the contact count confirmation screen.
# - In People -> Files -> Export to file: save contacts.vcf, inspect VERSION:3.0 and PHOTO lines.
# - Open any person -> Share -> verify RamsOS share sheet opens cleanly (no IntentResolver crash)
#   and shares <Name>.vcf.
```

## How It Is Built

From `/home/localadmin/Projects/VibeOS`:

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
    ./vos build RamsPeople RamsPeopleRoboTests VibeOSRamsFrameworkRes
```

Modules defined in `Android.bp` and `robotests/Android.bp`:
- `RamsPeopleLib`: `android_library` (`sdk_version: "current"`, `min_sdk_version: "35"`).
- `RamsPeople`: privileged `/product/priv-app/RamsPeople` APK (`overrides: ["Contacts"]`, `certificate: "platform"`), pulling in `privapp-permissions-org.vibeos.people.xml` and `default-permissions-org.vibeos.people.xml`.
- `RamsPeopleRoboApp` / `RamsPeopleRoboTests`: host-only Robolectric Native Graphics test modules (must not be added to `PRODUCT_PACKAGES`).

## How to Test

```bash
# Pure-JVM formatting, grouping, search, and draft tests (also run by ./vos test)
bash vendor/vibeos/apps/People/tests/run.sh

# Host Robolectric Native Graphics (1272 x 2800) 10-screen golden & UI flow tests
./vos shell bash vendor/vibeos/apps/People/robotests/run.sh

# Full VibeOS host test suite
./vos test
```

## What Is Not Done Yet

- Phase 4 product wiring in `vendor/vibeos/ui/rams.mk` (`PRODUCT_PACKAGES += RamsPeople`) and `sysconfig-vibeos-rams.xml` (owned by the Phase 4 wiring step in P4.8).
- On-device verification on OnePlus 15R (`macan`): creating, editing, choosing default number, deleting, putting back, and erasing contacts against live `ContactsProvider`, plus verifying `ContactsPicker` for third-party apps.

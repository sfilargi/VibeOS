# RamsPeople (`org.vibeos.people`)

Privileged RamsOS address book replacing AOSP `Contacts` (`overrides: ["Contacts"]`) while keeping system `ContactsProvider` and `ContactsPicker` intact. Holds `android.app.role.SYSTEM_CONTACTS` via `config_systemContacts` in `VibeOSRamsFrameworkRes` (a `static="true"` role in AOSP 17, so both clean installs and Release 18 -> Release 19 OTA upgrades receive it automatically).

## What It Is

Implements all 10 screens of `mockup/apps/People.kt` strictly on `RamsDesignSystem` (zero Material dependencies, zero network access, zero favourites or algorithmic ranking):

- **List (`people-list`, `people-list-end`, `people-empty`):** Alphabetical by display name as written under `Section("A")` labels, `62 dp` tile-free rows, full hairlines, filled `Search people` `Field`, `"N people"` count and `New person` forward act, and `PageRow("Deleted")` at the end of the list.
- **Person page (`people-person`, `people-person-numbers`):** Untitled header with `Back` to `People`, `34 sp` Light `Name`, detail rows for numbers, emails, addresses, and note, explicit `Choice("Number to call and message", ...)` stored on `ContactsContract.Data.IS_SUPER_PRIMARY` when a person has multiple numbers, live `In Phone` and `In Messages` activity rows, `Edit`, red side-act `Delete` at footer left, and filled green `Call` (`main = true`) at footer right.
- **New / Edit form (`people-new`, `people-edit`):** `FormField`, `FieldPair` (`112 dp` human-written kind fields with trailing blank row to add more), `BackNote`, and `Save`.
- **Delete & Erase (`people-deleted`, `people-deleted-person`, `people-erase`):** 1-step reversible `Delete` removes the contact from `ContactsProvider` and snapshots every field in local SQLite (`PeopleDeletedStore`, `rams_people_deleted.db`, never auto-emptied) so `Put back` restores it faithfully; 2-step `Erase` permanently clears Deleted.
- **System intents:** `MAIN` (`LAUNCHER`, `APP_CONTACTS`), `VIEW`, `INSERT`, `EDIT`, `INSERT_OR_EDIT`, and `PICK` on `ContactsContract` MIME types.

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

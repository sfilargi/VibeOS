# ContactsPicker — VibeOS v5

AOSP `packages/apps/ContactsPicker` (`com.android.contactspicker`) serves `android.intent.action.PICK` (contact / phone / email) and `android.provider.action.PICK_CONTACTS` at priority `101`, including VibeOS Phone's **Add favorite** (`ACTION_PICK` on `Phone.CONTENT_URI`).

## Screens covered
1. **Contacts list bottom sheet** (`ContactsPickerBottomSheet` + `ContactsPickerScreen` + `ContactsPickerTopBar` + `ContactsPickerBody` + `SectionHeader` + `ContactItem` + `Avatar` + `PrivacyBanner` + `Scrubber` / `ScrubberLabel`): pure `#000000` canvas, `#F4ECDB` cream ink, `#F26B1F` orange accent, Inter 4.1 typography (`RamsDesignSystem`), `1.5 dp` cream-outlined circular initial avatars, `1 dp` `#59F4ECDB` row hairlines, `VibePressIndication` (zero Material ripples), cream-outlined search pill, cream-outlined overflow button and dropdown, cream-outlined privacy notice card.
2. **Multi-select & selection bar** (`SelectionBottomBar` + expanded multi-phone/email rows): floating pure-black pill with `1.5 dp` cream border and `blackHalo`, solid cream checkmarks on selected avatars, custom VibeOS v5 cream-outlined checkboxes and orange-dot radio controls, filled cream **Done** pill.
3. **Search** (`ContactsPickerSearchBar` + `SearchResultsList`): pure black search field with `VibeIcons.Search` / `ArrowLeft` / `Close`, orange cursor, muted placeholder, hairline-separated results.
4. **Selection preview** (`PreviewScreen` + `TitleTopBar`): `48 dp` cream-outlined circular Back button (`VibeIcons.ArrowLeft`), Inter ExtraLight title, selected contact rows.
5. **Privacy details** (`PrivacyDetailsScreen` + `PrivacyDetailsBody`): `TitleTopBar`, hairline-separated requested-field rows with `40 dp` cream-outlined circular icon badges.
6. **Empty / Error / Profile switching / Blocked profile** (`EmptyContactsScreen`, `ProfileSwitcher`, `ProfileBlockedDialog`): cream-outlined `56 dp` empty icon badge, cream-outlined profile switcher pill & dropdown, cream-outlined pure-black alert dialog with filled cream **OK** pill.

## How to reach on the phone
- **Phone → Favorites → Add favorite (`+`)**: launches `ACTION_PICK` on `ContactsContract.CommonDataKinds.Phone.CONTENT_URI`.
- **Any third-party app requesting `android.provider.action.PICK_CONTACTS`** (single- or multi-select): opens the full sheet with privacy banner, search, multi-select bar, preview, and **More options → Privacy details**.

## On-phone checks
1. Open **Phone → Favorites → +** and verify the sheet opens with pure black background, cream circular initial badges (zero pastel Material colors), dark status/nav bar contrast (`windowLightStatusBar=false`), and selecting a contact stars it as a favorite.
2. Tap the search pill, type using the VibeOS system keyboard (`org.vibeos.keyboard`), and verify orange cursor, instant filtering, and zero keyboard overlap (`imePadding`).
3. Tap a contact with multiple phone numbers, expand its entries, and verify cream/orange radio or checkbox indicators.
4. Open **More options → Privacy details** and confirm the `48 dp` circular back button and hairline-separated field list.
5. On a device with a Work or Private profile, switch profiles and trigger a paused-profile dialog to confirm the cream-outlined dark alert dialog.

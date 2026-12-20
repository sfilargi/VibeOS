# AvatarPicker — VibeOS v5

AOSP `packages/apps/AvatarPicker` (`com.android.avatarpicker`) serves user profile avatar selection (`com.android.avatarpicker.FULL_SCREEN_ACTIVITY` and `com.android.avatarpicker.SETUP_WIZARD_ACTIVITY`).

## Screens covered
1. **Avatar picker full-screen activity (`AvatarPickerActivity`)**:
   - Linked `RamsDesignSystem` (`VibeTheme`, `VibePalette`, `VibeAlpha`, `VibePressIndication`, `vibeOutline`, `VibeIcons`).
   - Replaced dynamic light/dark Material You theme in `AvatarPickerTheme` (`Theme.kt`, `Type.kt`) and `Theme.AvatarPicker` XML (`themes.xml`) with VibeOS v5 pure `#000000` canvas, `#F4ECDB` cream ink, `#F26B1F` orange accent, Inter 4.1 ExtraLight/Light typography, zero ripples (`LocalRippleConfiguration provides null`), and dark system bars (`isAppearanceLightStatusBars=false`, `isAppearanceLightNavigationBars=false`).
   - `InfoCard`: `48 dp` circular cream-outlined icon badge, ExtraLight `30 sp` title, muted cream description.
   - `DetailsList` / `Modifiers.kt` / `SelectorWrapper.kt`: circular `1.5 dp` cream-outlined avatar items; selected item shows a `2 dp` `#F26B1F` orange ring and a solid cream `VibeIcons.Check` badge.
   - `BottomActionBar`: `1 dp` `#59F4ECDB` top hairline, cream-outlined **Cancel** pill, filled cream **Done** pill with black text (dimmed cream outline when disabled).
2. **Setup wizard avatar picker (`AvatarPickerSetupWizardActivity`)**:
   - Replaced `SudThemeGlif.Light` and `GlifLayout` with native VibeOS v5 Compose (`AvatarPickerTheme` + `AdaptivePane` + `InfoCard` + `DetailsList` + cream-outlined **Cancel** / filled cream **Next** pills) while preserving `EXTRA_INTENTIONALLY_CANCELLED`, `PHOTO_PICKER`/`CAMERA` filtering, and `RESULT_OK` intent contract.

## How to reach on the phone
- **Settings → System → Multiple users → tap user icon** (or `am start -a com.android.avatarpicker.FULL_SCREEN_ACTIVITY`).

## On-phone checks
1. Open the user profile picture picker from Multiple users settings and verify pure `#000000` background, Inter ExtraLight heading, cream-outlined camera/photo/illustration circles, and disabled **Done** pill.
2. Tap an avatar and confirm the orange selection ring, cream check badge, and active filled cream **Done** pill.
3. Tap **Choose a photo** to confirm handoff into the v5 PhotoPicker, and tap **Done** to confirm the selected avatar persists.

# IntentResolver & "Open with" ResolverActivity — VibeOS v5

- **Share sheet** (`packages/modules/IntentResolver`, `com.android.intentresolver`, `ACTION_CHOOSER`): upgraded from the earlier RamsOS Paper (`#F2F2F0`) patches (`0001`/`0002`) to VibeOS v5 across both View layouts and Compose surfaces.
- **"Open with" disambiguation chooser** (`frameworks/base/core/res`, `com.android.internal.app.ResolverActivity` and `MiniResolver`): updated button pills and row height on top of `VibeOSRamsFrameworkRes`.

## Screens covered
1. **Share sheet (`ChooserActivity` + `chooser_rams_row.xml` + `RamsAppTileDrawable.kt`)**:
   - Pure `#000000` sheet and `72 dp` rows (pressed `#22211F`, zero fade), `1 dp` `#59F4ECDB` hairlines at `24 dp` page margins, `#F4ECDB` `17 sp` Inter Light titles and `#B3F4ECDB` subtitles.
   - `RamsAppTileDrawable` upgraded from the old Paper squircle to a VibeOS v5 `44 dp` circular `IconBadge` (`#000000` fill, `1.5 dp` `#F4ECDB` cream outline, `#F4ECDB` monoline glyph or light monogram).
   - `Theme.DeviceDefault.Chooser` / `Theme.DeviceDefault.Resolver`: dark status and navigation bars (`windowLightStatusBar=false`, `windowLightNavigationBar=false`), `backgroundDimAmount=0.6`, `forceDarkAllowed=false`.
2. **Content previews & action pills** (`chooser_content_preview_rounded.xml`, `chooser_action_button_bg.xml`, `chooser_grid_preview_*.xml`): pure `#000000` preview cards with `1.5 dp` `#59F4ECDB` outline, cream-outlined `999 dp` action pills (`Copy`, `Edit`, `Nearby`, etc.) with zero Material ripples.
3. **Target actions / stacked-app dialogs & empty states** (`chooser_dialog_background.xml`, `chooser_dialog.xml`, `resolver_empty_states.xml`): pure `#000000` dialog with `1.5 dp` `#F4ECDB` border (`24 dp` radius).
4. **Compose surfaces inside IntentResolver** (`ShareouselContentPreviewUi.kt`, `TapShareNotificationViewFactory.kt`, `VibeIntentResolverTheme.kt`): replaced `dynamicLightColorScheme` / `dynamicDarkColorScheme` with `VibeIntentResolverColorScheme` (`#000000` / `#F4ECDB` / `#F26B1F`).
5. **"Open with" chooser (`frameworks/base/core/res`)**: `resolver_outlined_button_bg.xml` (`Just once` cream-outlined pill), `resolver_button_bg.xml` + `color/resolver_button_text.xml` (`Always` / `Open` filled cream pill with black text), `64 dp` `resolve_list_item.xml` rows.

## Overlays
- `VibeOSRamsIntentResolverRes` stays active (`config_ramsIntentResolverEnabled=true`, `config_chooser_max_targets_per_row=1`, and v5 dark color tokens).

## How to reach on the phone
- **Share sheet**: tap **Share** from Notes, Photos, Files, Browser, or Mail (`ACTION_CHOOSER`).
- **Open with**: tap a link or file handled by two or more apps (e.g. `.pdf`, `.txt`, or `https://` without a default) (`ResolverActivity`).

## On-phone checks
1. Share text from **Notes** and a file from **Files**: verify pure black sheet, cream-outlined preview card and Copy pill, circular cream-outlined app badges in alphabetical order, and dark status/navigation bars.
2. Share multiple photos from **Photos** to confirm the Shareousel preview uses pure black surfaces and cream/orange selection badges.
3. Long-press an app row in the share sheet to confirm the target-actions popup renders with a `1.5 dp` cream border on pure black.
4. Open an ambiguous file or URL to verify **Open with** shows a dark sheet with an outlined **Just once** pill and filled cream **Always** pill.

# AccessibilityMenu — VibeOS v5

AOSP `frameworks/base/packages/SystemUI/accessibility/accessibilitymenu` (`com.android.systemui.accessibility.accessibilitymenu`) provides the floating on-screen Accessibility Menu shortcut grid and its settings screen.

## Screens covered
1. **Floating Shortcut Grid Overlay** (`AccessibilityMenuService`, `paged_menu.xml`, `grid_item.xml`, `footerlayout_switch_page.xml`, `view_background.xml`, `colors.xml`, `values-night/colors.xml`, `styles.xml`, `values-night/styles.xml`):
   - Unified day/night themes and colors to pure `#000000` black overlay card with `1.5 dp` `#F4ECDB` cream outline (`24 dp` corners), `#F4ECDB` Inter Light labels, `#59F4ECDB` `1 dp` footer dividers, `#F4ECDB` enabled / `#59F4ECDB` disabled pager arrows, and non-ripple circular tap tint (`menuitem_background_ripple.xml`).
   - Recolored all 12 `ic_logo_a11y_*.xml` shortcut badges from hard-coded pastel rainbow fills (`#FFB3AE`, `#60D5F3`, etc.) to `#000000` circular medallions with `1.5` `#F4ECDB` cream outline and `#F4ECDB` cream glyphs (`#F26B1F` orange glyph for Power).
2. **Accessibility Menu Settings** (`A11yMenuSettingsActivity`):
   - Applied `Theme.A11yMenu.VibeSettings` (`#000000` background, `#F4ECDB` primary, `#B3F4ECDB` secondary, `#F26B1F` orange accent, dark bars, `forceDarkAllowed=false`).

## How to reach on the phone
- Settings -> Accessibility -> **Accessibility Menu** -> enable shortcut -> tap the Accessibility Menu shortcut.

## On-phone checks
1. Enable Accessibility Menu and tap its floating shortcut: verify the overlay panel renders in pure `#000000` with a `1.5 dp` cream border, uniform cream-outlined dark circular shortcut buttons (with orange Power glyph), cream labels, and clean page switcher arrows.
2. Open Accessibility Menu Settings: verify pure black background, cream text, and orange toggle accents.

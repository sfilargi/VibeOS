# Tag — NFC Tag Viewer (`com.android.apps.tag`) — VibeOS v5

AOSP `packages/apps/Tag` (`system/priv-app/Tag/Tag.apk`) serves `android.nfc.action.TECH_DISCOVERED` and `vnd.android.cursor.item/ndef_msg` to display scanned NFC NDEF text, URI, and image tags when no more specific app handles the tag.

## Screens covered
1. **Tag Viewer (`TagViewer`, `TagTheme`, `tag_viewer.xml`, `tag_text.xml`, `tag_uri.xml`, `tag_divider.xml`)**:
   - Assigned `@style/TagTheme` in `AndroidManifest.xml`: pure `#000000` black background and zero-elevation action bar, `#F4ECDB` cream record text (`18 sp` light), `#B3F4ECDB` URI subtitle, `#F26B1F` orange link color, `#59F4ECDB` `1 dp` inset hairlines, `24 dp` horizontal padding, and dark status/navigation bars.
2. **About Dialog (`AboutTheme`)**:
   - Switched off `@android:style/Theme.Light` to dark VibeOS v5 dialog style.

## How to reach on the phone
- Tap an NDEF text or generic NFC tag against the back of `macan` with NFC enabled.

## On-phone checks
1. Scan a plain-text or URL NFC tag and verify `TagViewer` opens on pure `#000000` black with cream text, orange clickable URLs, and crisp hairline dividers.
2. Tap a URL record and verify it opens in VibeOS Browser.

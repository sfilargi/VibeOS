# HTMLViewer — VibeOS v5

AOSP `packages/apps/HTMLViewer` (`com.android.htmlviewer`) views local `content://` and `file://` HTML, XHTML, gzipped HTML (`.html.gz`), and plain-text documents, notably Android's **Open source licenses** (`NOTICE.html.gz`).

## Screens covered
1. **HTML / NOTICE Licence Viewer** (`HTMLViewerActivity`, `res/layout/main.xml`, `res/values/styles.xml`):
   - Replaced `Theme.DeviceDefault.Settings` and white root background (`@*android:color/white`) with `Theme.HTMLViewer.Vibe` (`Theme.DeviceDefault.NoActionBar`, pure `#000000` black, dark system bars, `forceDarkAllowed=false`).
   - Added a native VibeOS v5 header bar (`48 dp` circular cream-outlined back button, `25 sp` Inter ExtraLight `#F4ECDB` title, `1 dp` `#59F4ECDB` hairline), black `WebView` surface (eliminating white load flash), and `#F26B1F` orange loading spinner.
   - Added O(1)-memory streaming VibeOS v5 CSS injection (`injectVibeStylesIntoHtml` / `wrapPlainTextAsVibeHtml`) inside `shouldInterceptRequest()` for both `content://` and `file://` (including `.gz` streams), rendering NOTICE licence tables, headings, `<pre>` blocks, and links in `#000000` / `#F4ECDB` / `#F26B1F` / `#59F4ECDB` with JavaScript strictly disabled and zero network access.

## How to reach on the phone
- Settings -> About phone -> **Open source licenses** (or open any local `.html` / `.txt` file via Files).

## On-phone checks
1. Open **Open source licenses** from Settings: verify pure `#000000` black background immediately on launch (no white flash), VibeOS v5 circular back button + ExtraLight title, `#F4ECDB` readable licence text, `#F26B1F` links, and dark `<pre>` blocks.
2. Confirm scrolling and pinch-to-zoom remain smooth on the full AOSP `NOTICE.html.gz` and tapping the back button returns cleanly.

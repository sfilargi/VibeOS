# VibeOS Apps (`vendor/vibeos/apps/`)

## App Icons

Every user-visible VibeOS app (any package with an `Activity` or user-facing service such as an IME, following AOSP's rule) must declare an adaptive launcher icon in its `AndroidManifest.xml`:

```xml
<application
    android:icon="@mipmap/ic_launcher"
    android:roundIcon="@mipmap/ic_launcher"
    ...>
```

### Where icons live

For each user-visible app under `vendor/vibeos/apps/<App>/`:
- `res/mipmap-anydpi/ic_launcher.xml` — `<adaptive-icon>` (AOSP `AdaptiveIconDrawable`: 108 dp canvas, 72 dp masked viewport, 66 dp safe zone) with:
  - `<background android:drawable="@color/vibe_black" />` (`#000000`)
  - `<foreground android:drawable="@drawable/ic_launcher_foreground" />`
  - `<monochrome android:drawable="@drawable/ic_launcher_foreground" />` (for themed icons)
- `res/drawable/ic_launcher_foreground.xml` — 108×108 dp `<vector>` containing the exact `pathData` from `com.vibeos.ui.icons.VibeIcons` (`vendor/vibeos/ui/design/src/com/vibeos/ui/icons/VibeIcons.kt`) in `@color/vibe_cream` (`#F4ECDB`) with `strokeWidth="1.5"`, `strokeLineCap="round"`, `strokeLineJoin="round"`, placed inside `<group android:translateX="30" android:translateY="30" android:scaleX="2" android:scaleY="2">` (48 dp glyph centered in the 108 dp canvas, well inside the 66 dp safe zone).

### Rules & enforcement

1. **Glyph source:** Apps mapped in `apps/Launcher/src/org/vibeos/launcher/VibeLauncherIcons.kt` use the exact same `VibeIcons.*` glyph. User-visible apps not mapped by the launcher (`Keyboard`, `Launcher`, `NetworkLocation`, `Setup`, `Updater`) use the closest glyph from the v5 icon set (`VibeIcons.kt` / `design/ICONS.md`).
2. **Headless packages:** Packages with no UI and no user-facing runtime permissions (currently `Preinstall`) are exempt.
3. **Host test:** `vendor/vibeos/tools/vblobs/tests/test_app_icons.py` (run by `./vos test`) verifies that every user-visible app under `vendor/vibeos/apps/*` declares `android:icon` and `android:roundIcon`, that the adaptive icon and foreground vector resources exist, and that the vector `pathData` matches `VibeIcons.kt` verbatim.

### On-phone verification

After flashing a device build:
1. Open **Settings → Apps → See all apps** (including **Show system**) and verify every VibeOS app shows its black-and-cream v5 adaptive icon instead of the default green Android robot.
2. Open **Settings → Apps → Default apps**, **App info**, a **Share sheet**, a **Permission dialog**, and **Recents** to confirm the adaptive icon renders cleanly at all system icon sizes and masks.
3. Enable themed/monochrome icons (if enabled in wallpaper/style) and verify the `<monochrome>` layer tints cleanly.

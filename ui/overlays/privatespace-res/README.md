# VibeOSPrivateSpaceRes

Static product Runtime Resource Overlay (`product_specific: true`, `priority="980"`) targeting `com.android.privatespace`.

## What it does
- Binds `materialColorSurfaceContainer` and `materialColorOnSurface` (from `dynamiccolors`, used by `ic_shortcut_add_files.xml` and `ic_shortcut_open_market_app.xml`) to `@android:color/system_surface_container_dark` and `@android:color/system_on_surface_dark` identically in `values/` and `values-night/`, so PrivateSpace shortcut icons stay v5 dark while the platform runs in `MODE_NIGHT_NO`.

## How to build
```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_<device>-cp4a-userdebug \
    ./vos build VibeOSPrivateSpaceRes
```

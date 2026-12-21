# EyeDropper — VibeOS v5

AOSP `packages/apps/EyeDropper` (`com.android.eyedropper`) serves `android.intent.action.OPEN_EYE_DROPPER`, rendering a full-screen magnification reticle overlay (`EyeDropperControllerService` + `TouchscreenReticle`) for picking a pixel color from the screen.

## Screens covered
1. **Touchscreen color-picker reticle overlay (`EyeDropperControllerService` + `TouchscreenReticle`)**:
   - Linked `VibeDesignSystem` (`VibeTheme`, `VibePalette`, `VibeAlpha`, `VibePressIndication`, `vibeOutline`, `blackHalo`, `VibeIcons`).
   - Replaced `dynamicDarkColorScheme` / `dynamicLightColorScheme` in `EyeDropperControllerService.kt` with a fixed VibeOS v5 dark color scheme (`#000000` reticle frame and panel, `#F4ECDB` reticle outline, arrows, and hex label, `#F26B1F` focus ring) and non-ripple press indication.
   - Restyled the floating `Controls` panel (`TouchscreenReticle.kt`) as a `CircleShape` pure-black pill with `1.5 dp` cream `vibeOutline` and `blackHalo`, cream monospace `#RRGGBB` readout, a cream-outlined circular Cancel button (`VibeIcons.Close`), and a filled cream circular Apply button (`VibeIcons.Check`, black tint).

## How to reach on the phone
- Any app invoking `Intent("android.intent.action.OPEN_EYE_DROPPER")` via `startActivityForResult`.

## On-phone checks
1. Launch `ACTION_OPEN_EYE_DROPPER` from a color-picker client app.
2. Drag the reticle across the screen and confirm the black/cream magnified loupe, directional micro-step arrows, and floating `#RRGGBB` pill with black halo and cream outline.
3. Tap **Apply** (filled cream check circle) to confirm the exact sampled color int returns to the caller, and **Cancel** (cream-outlined close circle) to confirm `RESULT_CANCELED`.

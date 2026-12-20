# DeviceAsWebcam — VibeOS v5

AOSP `packages/services/DeviceAsWebcam` (`com.android.DeviceAsWebcam`) provides the USB UVC webcam preview, zoom & high-quality controls, and camera lens picker dialog (`DeviceAsWebcamPreview`).

## Screens covered
1. **Webcam Preview & Controls** (`DeviceAsWebcamPreview`, `preview_layout.xml`, `zoom_controller.xml`, `colors.xml`, `themes.xml`):
   - Replaced Material You `system_accent1` / `system_primary_fixed` / `system_secondary_fixed` pastels and `#DB222222` greys with VibeOS v5 tokens: `#000000` canvas, `1.5 dp` `#F4ECDB` cream-outlined circular flip & HQ-off buttons (`ic_camera_flip_bg.xml`, `ic_high_quality_off_bg.xml`), filled `#F4ECDB` cream HQ-on & zoom knob/toggle buttons with `#000000` ink (`ic_high_quality_on_bg.xml`), `#F26B1F` orange focus indicator & warning accent, zero ripples.
2. **Camera Lens Picker Dialog** (`camera_picker_dialog.xml`, `list_item_camera.xml`, `list_item_header.xml`, `ic_camera_picker_bg.xml`):
   - Pure `#000000` fill with `1.5 dp` `#F4ECDB` cream outline (`24 dp` radius), cream camera icons, Inter Light `#F4ECDB` labels, `#B3F4ECDB` section headers, `#F26B1F` orange radio selection, and non-ripple press tint.

## How to reach on the phone
- Connect the phone to a host computer over USB -> USB preferences -> **Webcam** -> tap the **Device as Webcam** notification (`DeviceAsWebcamPreview`).

## On-phone checks
1. Connect via USB in Webcam mode and open the preview notification: verify `#000000` background, cream-outlined Flip/HQ circular buttons, filled cream active HQ/zoom badges, and orange tap-to-focus ring.
2. Tap camera selector to open the lens picker: verify `1.5 dp` cream-outlined black dialog with cream icons and orange selected radio button.

# Bluetooth System Dialogs (`com.android.bluetooth`) — VibeOS v5

AOSP `packages/modules/Bluetooth` builds into mainline APEX `com.android.bt` (`Bluetooth.apk`) and owns the Bluetooth system dialogs outside Settings:
- **Bluetooth OPP (file transfer) dialogs**: `BluetoothOppBtEnableActivity`, `BluetoothOppBtErrorActivity`, `BluetoothOppBtEnablingActivity`, `BluetoothOppIncomingFileConfirmActivity`, `BluetoothOppTransferActivity`.
- **Bluetooth OPP Transfer History**: `BluetoothOppTransferHistory` (`com.android.bluetooth.action.TransferHistory`).
- **Bluetooth PBAP (phonebook access) dialog**: `BluetoothPbapActivity`.

**Ownership note (Bluetooth Pairing & Permission dialogs)**: In AOSP 17, `BluetoothPairingDialog` (`android.bluetooth.device.action.PAIRING_REQUEST`), `BluetoothPairingDeviceInfoDialog`, `RequestPermissionActivity` (BT enable/discoverable), and `BluetoothPermissionActivity` (MAP/PBAP/SAP connection access) live in `packages/apps/Settings`, outside this track's module ownership (`Settings` is color-themed via `VibeOSRamsSettingsRes`).

## Screens covered
1. **OPP & PBAP Alert Dialogs (`dialog`, `dialog_day_night`, `vibe_dialog_bg.xml`, `incoming_dialog.xml`, `file_transfer.xml`)**:
   - Replaced `Theme.Material.Light.Dialog.Alert` with pure `#000000` black `24 dp` rounded dialog + `1.5 dp` `#F4ECDB` cream border (`vibe_dialog_bg.xml`), `#F4ECDB` content text, `#B3F4ECDB` field labels, `#F26B1F` orange accent and transfer progress bar.
2. **Bluetooth Transfer History (`BluetoothOppTransferHistory`, `BluetoothTransferHistoryTheme`, `bluetooth_transfer_item.xml`)**:
   - Replaced `@android:style/Theme.DeviceDefault.Settings` and light row override with pure `#000000` black canvas and action bar, `#F4ECDB` titles/icons, `#B3F4ECDB` device/size metadata, `#59F4ECDB` inset hairlines, and dark status/navigation bars.

## How to reach on the phone
- Share a file to `macan` over Bluetooth OPP from another device (`BluetoothOppIncomingFileConfirmActivity` / `BluetoothOppTransferActivity`), or tap a completed Bluetooth file-transfer notification (`BluetoothOppTransferHistory`).

## On-phone checks
1. Confirm `macan` boots cleanly with the rebuilt `com.android.bt.capex` and normal Bluetooth pairing/audio works.
2. Send a file over Bluetooth from another device and verify the incoming-file dialog, progress bar, and transfer history render in pure black + cream + orange VibeOS v5.

# VibeOSRamsTelecomRes

Static product Runtime Resource Overlay (RRO) targeting `com.android.server.telecom.resources` (`TelecomLibCustomization`, priority `980`) for RamsPhone (`org.vibeos.phone`).

## What it does
- Overlays `incall_default_class` to `org.vibeos.phone.incall.RamsInCallService` so AOSP Telecom's `DefaultDialerCache.getSystemDialerComponent()` resolves to `RamsInCallService` (`IN_CALL_SERVICE_TYPE_SYSTEM_UI`), enabling emergency call in-call UI handoff and automatic mid-call crash reconnection.
- Overlays `dialer_default_class` to `org.vibeos.phone.PhoneActivity` so `DefaultDialerCache.getDialtactsSystemDialerComponent()` and `NewOutgoingCallIntentBroadcaster.launchSystemDialer()` resolve to `RamsPhone`'s main dialer activity.
- Leaves all device hardware Telecom resources (`tty_enabled`, `config_audio_parameter_key_crs_volume` in `device Telecom overlays` at priority `900`) untouched with zero key collisions.

## How to build
```sh
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_<device>-cp4a-userdebug ./vos build VibeOSRamsTelecomRes
```

## Host tests
Covered by `vendor/vibeos/tools/vblobs/tests/test_rams_phone_host.py` (`./vos test`), which pins both resource values to `RamsPhone`'s `AndroidManifest.xml` components and verifies `TelecomLibCustomization` overlayable parity and zero collision with `device Telecom overlays`.

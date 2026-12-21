#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Ultrasonic UDFPS hardware overlays and Goodix AIDL HAL compat on OnePlus 15R (macan).
# Standard AOSP double-press Power launches Camera (config_cameraDoubleTapPowerGestureEnabled).

PRODUCT_PACKAGES += \
    VibeOSMacanFingerprintPowerFrameworkRes \
    VibeOSMacanFingerprintPowerSystemUIRes

# Enable Goodix ultrasonic UDFPS SensorProps resolution, screen-state (1011) and
# blind-unlock active-flag (1020) HAL commands, and custom ISessionCallback handling.
PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.fingerprint.oplus_udfps_props=true

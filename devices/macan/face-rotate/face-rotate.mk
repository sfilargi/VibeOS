#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Face unlock (Class 1 / CONVENIENCE 2D RGB) hardware config for OnePlus 15R (macan).
# Standard AOSP orientation listeners handle auto-rotate without vendor overrides.

PRODUCT_PACKAGES += \
    VibeOSMacanFaceRotateFrameworkRes \
    VibeOSMacanFaceRotateSettingsRes

# Declare android.hardware.biometrics.face so SystemServer starts FaceService.
PRODUCT_COPY_FILES += \
    vendor/vibeos/devices/macan/face-rotate/vibeos-macan-face.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/permissions/vibeos-macan-face.xml

# Enable macan-only IFace HAL compat (screen-state 1011, close-eye switch 1001,
# and ISessionCallback custom callback 1001 in FaceService).
PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.face.oplus_hal_compat=true

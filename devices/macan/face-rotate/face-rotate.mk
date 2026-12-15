#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Face unlock (W6.20, Class 1 / CONVENIENCE 2D RGB) and smart auto-rotate
# orientation solution (W6.23) for OnePlus 15R (macan). See face-rotate/README.

PRODUCT_PACKAGES += \
    VibeOSMacanFaceRotateFrameworkRes \
    VibeOSMacanFaceRotateSettingsRes

# Declare android.hardware.biometrics.face (as stock my_stock
# com.oplus.android-features.xml does) so SystemServer starts FaceService,
# and install stock's per-app orientation filter configuration.
PRODUCT_COPY_FILES += \
    vendor/vibeos/devices/macan/face-rotate/vibeos-macan-face.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/permissions/vibeos-macan-face.xml \
    vendor/vibeos/devices/macan/face-rotate/oplus_sys_sensor_config.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/sensor/oplus_sys_sensor_config.xml

# Enable macan-only framework hooks (default false on all other devices):
# - Oplus UFF face HAL screen-state (1011), close-eye switch (1001), and
#   ISessionCallback custom callback (1001) compat in FaceService.
# - Oplus OrientationEventListener per-app sensor/filter policy.
PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.face.oplus_hal_compat=true \
    ro.vibeos.sensor.oplus_orientation_solution=true

#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Device-layer sensors HAL wrapper plugin for OnePlus 15R (macan / CPH2771):
# provides standard SENSOR_TYPE_LIGHT and fused ambient colour temperature
# sensor qti.sensor.rgb via AOSP SensorDevice's generic HAL wrapper plugin
# interface (ro.vibeos.sensor.hal_wrapper_lib).

PRODUCT_PACKAGES += \
    libvibeos_macan_sensors \
    macan_fusionlight_profile.json

PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.sensor.hal_wrapper_lib=/system_ext/lib64/libvibeos_macan_sensors.so \
    ro.vibeos.sensor.fusionlight_profile=/product/etc/vibeos/fusionlight_profile.json

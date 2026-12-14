#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Stock OxygenOS linear-motor haptics and vibration settings on OnePlus 15R (macan).
# See haptics/README.

PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.haptics.oplus_linear_motor=true

PRODUCT_COPY_FILES += \
    vendor/vibeos/devices/macan/haptics/etc/effect_waveform.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/vibrator/effect_waveform.xml \
    vendor/vibeos/devices/macan/haptics/etc/effect_waveform_override.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/vibrator/effect_waveform_override.xml \
    vendor/vibeos/devices/macan/haptics/etc/vibrator_customized_etc.json:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/vibrator/vibrator_customized_etc.json

PRODUCT_PACKAGES += \
    VibeOSMacanHaptics

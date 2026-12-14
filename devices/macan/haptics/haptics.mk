#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Stock OxygenOS linear-motor haptics and vibration settings on OnePlus 15R (macan).
# See haptics/README.

PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.haptics.oplus_linear_motor=true

# Stock waveform tables and IME/RichTap rules (effect_waveform.xml,
# effect_waveform_override.xml, vibrator_customized_etc.json) are staged into
# /system_ext/etc/vibrator/ via devices/macan/ports.txt (`vos blobs ports macan`).

PRODUCT_PACKAGES += \
    VibeOSMacanHaptics

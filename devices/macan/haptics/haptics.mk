#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Standard AOSP AIDL V5 IVibratorManager / IVibrator wrapper HAL for OnePlus 15R (macan).
# Wraps the immutable stock vendor IVibrator/default + IOplusVibrator V2 extension and
# reads the stock hardware waveform XML data tables from /system_ext/etc/vibrator/
# (staged via devices/macan/ports.txt). See haptics/README.

PRODUCT_PACKAGES += \
    android.hardware.vibrator-service.vibeos_macan

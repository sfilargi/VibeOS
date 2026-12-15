#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Fingerprint base (W6.18) and power-button / quick-launch shortcuts (W4.19)
# on OnePlus 15R (macan). See fingerprint-power/README.

PRODUCT_PACKAGES += \
    VibeOSMacanFingerprintPower \
    VibeOSMacanFingerprintPowerFrameworkRes \
    VibeOSMacanFingerprintPowerSystemUIRes

# Enable Oplus ultrasonic UDFPS SensorProps resolution, screen-state (1011) and
# blind-unlock active-flag (1020) HAL commands, and custom ISessionCallback
# transaction (1001/1002) handling in frameworks/base.
PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.fingerprint.oplus_udfps_props=true

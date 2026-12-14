#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Always-on display panel plumbing and auto-brightness virtual light sensor
# calibration on OnePlus 15R (macan). See aod/README.

PRODUCT_PACKAGES += \
    VibeOSMacanAod \
    VibeOSMacanAodFrameworkRes \
    VibeOSMacanAodSystemUIRes \
    macan_fusionlight_profile.json

PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.sensor.fusionlight_profile=/product/etc/vibeos/fusionlight_profile.json

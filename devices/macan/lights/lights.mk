#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Lights behaviour on OnePlus 15R (macan). See lights/README.
# Stock disables the battery/charging LED on macan (oplus.misc.lights.support
# is absent), while the stock vendor lights HAL unconditionally reports
# LightType.BATTERY from ILights.getLights(). Match stock by disabling
# BatteryService.Led.

PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.lights.disable_battery_led=true

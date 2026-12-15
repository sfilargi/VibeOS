#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Stock OxygenOS screenshot & scroll capture settings + 3-finger swipe-down
# gesture (W7.29, W4.18), screen recorder privacy protection switch (W7.30),
# and power-off alarm via vendor QTI IAlarm HAL (W7.13) for OnePlus 15R (macan).
# See screenshot-alarm/README.

# Gate framework (WMS, KeyGestureController) and SystemUI (Screenshot, ScreenRecord)
# hooks strictly to macan so all other devices stay stock AOSP.
PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.screenshot_alarm.enabled=true \
    persist.sys.unified_poweroffalarm=true

PRODUCT_PACKAGES += \
    VibeOSMacanScreenshotAlarm

#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Hardware power-off alarm shim via vendor QTI IAlarm HAL (/dev/rtc0) on
# OnePlus 15R (macan). Standard AOSP ScreenshotController, ScrollCapture,
# and ScreenRecordingService handle screenshots and screen recording.

PRODUCT_PRODUCT_PROPERTIES += \
    persist.sys.unified_poweroffalarm=true

PRODUCT_PACKAGES += \
    VibeOSMacanScreenshotAlarm

#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# VibeOS Camera app (option 3b, replacing AOSP Camera2) backed by stock
# com.oplus.camera.unit.sdk.jar + vibeos-oplus-camera-compat.jar (from camera-ext.mk).

PRODUCT_PACKAGES += \
    VibeOSCamera \
    vibeos-camera-app-sysconfig.xml \
    vibeos-camera-default-permissions.xml

#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Stock Camera2/CameraX Extensions stack and CameraUnit SDK shim on macan
# (W3.32-W3.35; see README). The stock binaries, jars, and ExtensionsService.apk
# come from ../ports.txt (staged by `vos blobs ports macan`).

PRODUCT_PACKAGES += \
    vibeos-oplus-camera-compat \
    public.libraries-oplus.txt \
    com.oplus.camera.unit.sdk.xml \
    vibeos-camera-extensions.xml \
    vibeos-camera-ext-sysconfig.xml

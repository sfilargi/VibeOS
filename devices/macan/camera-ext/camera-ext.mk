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

# Stock CPH2771 build properties read by com.oplus.os.OplusBuild and stock native
# camera/APS libraries (system_ext/etc/build.prop:184-185, my_product/build.prop:95).
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    ro.build.version.oplus.api=40 \
    ro.build.version.oplus.sub_api=25 \
    ro.build.version.oplusrom=V17.0.0

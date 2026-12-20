#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# GrapheneOS Sandboxed Google Play compatibility layer (GmsCompat, GmsCompatLib,
# GmsCompatConfig). Built from source pinned to GrapheneOS 17-qpr2 (commit 1e9a644,
# tag 2026121600). Google's unmodified Play services and Play Store APKs are
# installed separately as ordinary unprivileged user apps via VibeOSPreinstall.

PRODUCT_PACKAGES += \
    GmsCompat \
    GmsCompatLib \
    GmsCompatConfig \
    etc_default-permissions_app.grapheneos.gmscompat.xml \
    etc_sysconfig_app.grapheneos.gmscompat.xml

# GmsCompatLib must live at /system/app/GmsCompatLib/GmsCompatLib.apk so ART's
# IsGmsCompatLibDexLocation() grants it Domain::kPlatform hidden-API access.
# Allow these system-partition artifacts under strict product artifact checks.
PRODUCT_ARTIFACT_PATH_REQUIREMENT_ALLOWED_LIST += \
    system/app/GmsCompat/% \
    system/app/GmsCompatLib/% \
    system/app/GmsCompatConfig/% \
    system/etc/default-permissions/app.grapheneos.gmscompat.xml \
    system/etc/sysconfig/app.grapheneos.gmscompat.xml

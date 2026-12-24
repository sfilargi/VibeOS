#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Google Pixel 11 Pro (grizzly, Tensor G6 "malibu"). Only system/system_ext/product
# are ours; the vendor side is the verified stock CP4A.261205.008.B2 image set
# (see BoardConfig.mk).
# Modelled on vendor/vibeos/devices/macan/device.mk and cross-checked against:
#   - ref-pixel/device_google_zumapro/device.mk:436,1348
#   - ref-pixel/device_google_gs-common/gs_watchdogd/watchdog.mk:1-6
#   - ref-pixel/grapheneos_device_google_caimito/device-caiman.mk:206

# Dynamic partitions in super, Virtual A/B with lz4 compression, as stock
# (vendor/build.prop:103-109, super_empty.img virtual_ab_device).
PRODUCT_USE_DYNAMIC_PARTITIONS := true
$(call inherit-product, $(SRC_TARGET_DIR)/product/virtual_ab_ota/vabc_features.mk)
PRODUCT_VIRTUAL_AB_COMPRESSION_METHOD := lz4

# Stock boot-chain images (boot, init_boot, vendor_boot, vendor_kernel_boot,
# dtbo, pvmfw, vbmeta_vendor) ship byte-identical via devices/grizzly/Android.mk
# (add-radio-file) and are never rebuilt by Soong/Make.
# Ref: build/make/core/board_config.mk:475-563.
PRODUCT_BUILD_BOOT_IMAGE := false
PRODUCT_BUILD_INIT_BOOT_IMAGE := false
PRODUCT_BUILD_VENDOR_BOOT_IMAGE := false
PRODUCT_BUILD_VENDOR_KERNEL_BOOT_IMAGE := false
PRODUCT_BUILD_RECOVERY_IMAGE := false

# Shipping API level 37 (stock vendor/build.prop: ro.product.first_api_level=37).
# Dual-mode 16 KB page-size support on the stock 4 KB GKI 6.12.81 kernel
# (stock product/etc/build.prop:82-86; ref device_google_zumapro/device.mk:1348).
# TARGET_BOOTS_16K stays unset (stock boot.img is 4 KB, userdata f2fs is 4 KB).
PRODUCT_SHIPPING_API_LEVEL := 37
PRODUCT_MAX_PAGE_SIZE_SUPPORTED := 16384
PRODUCT_NO_BIONIC_PAGE_SIZE_MACRO := true
PRODUCT_ENABLE_UFFD_GC := true

PRODUCT_CHARACTERISTICS := nosdcard

# WindowManager Extensions (stock product/etc/build.prop:91;
# ref grapheneos_device_google_caimito/device-caiman.mk:206).
$(call inherit-product, $(SRC_TARGET_DIR)/product/window_extensions.mk)

PRODUCT_SOONG_NAMESPACES += vendor/vibeos/devices/grizzly

# Product sepolicy: Pixel camera service types/labels the stock camera HAL looks up.
# Ref: device_google_gs-common/camera/dump.mk:2-3 (same variables, same partition as stock).
PRODUCT_PUBLIC_SEPOLICY_DIRS += vendor/vibeos/devices/grizzly/sepolicy/product/public
PRODUCT_PRIVATE_SEPOLICY_DIRS += vendor/vibeos/devices/grizzly/sepolicy/product/private

# Device-specific framework compatibility matrix for stock vendor and vendor-APEX
# AIDL HALs (installed to /product/etc/vintf/compatibility_matrix.xml).
# Ref: device_google_zumapro/device.mk:436; devices/macan/vintf/Android.bp:1-10.
PRODUCT_PACKAGES += vibeos_grizzly_product_compatibility_matrix

# Because vendor.img is prebuilt (BUILDING_VENDOR_IMAGE != true), AOSP's
# build/make/core/Makefile:5911-5920 runs `vintffm --check` against the frozen
# level 7/8 matrices (system/libhidl/vintfdata/frozen/{7,8}.xml), which require
# android.hidl.{allocator,manager,token} (all tagged max-level="8"). Stock
# grizzly system_ext ships these exact modules (stock system_ext/etc/vintf/
# manifest.xml and manifest/android.hidl.allocator@1.0-service.xml); at runtime
# on FCM level 202604, hwservicemanager disables itself cleanly
# (system/hwservicemanager/service.cpp:152-153) and hidl_memory stays stopped.
PRODUCT_PACKAGES += \
    hwservicemanager \
    android.hidl.allocator@1.0-service \
    android.hidl.memory@1.0-impl

# Boot-critical Tensor hardware watchdog daemon, built from Apache-2.0 AOSP source
# (devices/grizzly/gs_watchdogd; ref device_google_gs-common/gs_watchdogd/watchdog.mk:2).
PRODUCT_PACKAGES += gs_watchdogd

# Core hardware/platform system_ext properties from stock CP4A.261205.008.B2
# system_ext/etc/build.prop:35 (RKP KeyMint).
# Not ro.config.isolated_compilation_enabled (stock :32): AOSP sets it only together
# with the CompOS APEX (packages/modules/Virtualization/build/apex/product_packages.mk:20-33);
# alone it makes SystemServer.java:3392-3395 start IsolatedCompilationService, which is
# not on the device, and system_server crash-loops (seen on the first grizzly boot,
# 2026-12-21). CompOS is AOSP, not hardware; VibeOS does not ship it (macan neither).
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    remote_provisioning.use_cert_processor=false

# Core hardware product properties from stock CP4A.261205.008.B2
# product/etc/build.prop:100,239-267 (Titan-M3 StrongBox, thermal warmreset,
# boot watchdog timeout, FUSE passthrough, F2FS fsck, ARMv9 MTE bootctl/exclusions,
# media performance class 37, dataroaming default overriding vibeos_product.mk).
# Platform/audio/BT/ZRAM and telephony/eSIM properties are layered in by the
# v38-grizzly-platform and v38-grizzly-telephony tracks.
PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.device=grizzly \
    ro.com.android.dataroaming=false \
    ro.strongbox.model=Titan-M3 \
    ro.strongbox.manufacturer=Google \
    ro.thermal_warmreset=true \
    ro.board.boot_timeout=300 \
    persist.sys.fuse.passthrough.enable=true \
    persist.fsck.disable_linear_lookup=on \
    ro.arm64.memtag.bootctl_supported=1 \
    ro.arm64.memtag.bootctl_device_policy_manager=true \
    persist.arm64.memtag.app.com.android.se=off \
    persist.arm64.memtag.app.com.android.nfc=off \
    persist.arm64.memtag.system_server=off \
    ro.odm.build.media_performance_class=37

# Platform hardware overlays, ported display plugin & audio parser service,
# Bluetooth/NFC config, ADPF, audio offload, and ZRAM (platform/platform.mk).
$(call inherit-product, vendor/vibeos/devices/grizzly/platform/platform.mk)

# Telephony (MediaTek T900 + AOSP open-source IMS/IWLAN/QNS/GBA + CarrierConfig RRO
# + biometrics.face feature XML) and eSIM (OpenEUICC + MEP feature XMLs).
$(call inherit-product, vendor/vibeos/devices/grizzly/telephony/telephony.mk)
$(call inherit-product, vendor/vibeos/devices/grizzly/esim/esim.mk)

# Shared VibeOS system components (identical to devices/macan/device.mk).
PRODUCT_PACKAGES += \
    VibeOSUpdater \
    VibeOSBrowser

# Passwords (Bitwarden) is not shipped since 2026-12-24 (owner): VibePass is the password and
# passkey manager and the Autofill service (apps/VibePass, config/common.mk).
$(call inherit-product, vendor/vibeos/ui/vibe.mk)

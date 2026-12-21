#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Platform hardware configuration for Pixel 11 Pro (grizzly):
#   - Generated hardware RRO overlays from verified stock CP4A.261205.008.B2
#     (vblobs overlays grizzly; devices/grizzly/overlay-keys.txt)
#   - Vendor-overlay neutralization RROs (prio 950, below VibeOS v5 prio 980)
#   - Ported stock system-side display plugin & AIDL audio parameter parser
#     (devices/grizzly/ports.txt -> vendor/google/grizzly/ports/ports.mk)
#   - Hardware Bluetooth & NFC config (devices/grizzly/connectivity/)
#   - Power HAL ADPF rate, audio offload, one-handed mode, and ZRAM (mmd) props
#
# Ref: review/grizzly-platform-spec-2026-12-20.md,
#      review/grizzly-radios-spec-2026-12-20.md §3-5,
#      review/r37-track-reviews.md (v38-spec-platform),
#      ref-pixel/device_google_gs-common/audio/aidl.mk:7,30-31.

# Generated stock hardware RROs (priority 900, product-specific).
# VibeOSGrizzlyTeleServiceRes also overrides immutable stock
# /vendor/overlay/TeleService__grizzly__auto_generated_rro_vendor.apk's
# stale com.shannon.{ims,rcs}service keys to AOSP com.android.imsstack /
# com.android.gbaservice.
PRODUCT_PACKAGES += \
    VibeOSGrizzlyConnectivityRes \
    VibeOSGrizzlyFrameworkRes \
    VibeOSGrizzlyNetworkStackRes \
    VibeOSGrizzlyNfcRes \
    VibeOSGrizzlySettingsProviderRes \
    VibeOSGrizzlySettingsRes \
    VibeOSGrizzlySystemUIRes \
    VibeOSGrizzlyTeleServiceRes \
    VibeOSGrizzlyTetheringRes \
    VibeOSGrizzlyWifiRes

# Vendor-overlay neutralization RROs (priority 950): clears non-hardware
# Google/Pixel keys baked into immutable /vendor/overlay/*.apk without
# neutralizing config_highBrightnessModeControllerOverridden or
# config_pluginsProviderJarPath (kept for ported malibu-plugin-provider.jar).
PRODUCT_PACKAGES += \
    VibeOSGrizzlyVendorFixupFrameworkRes \
    VibeOSGrizzlyVendorFixupSystemUIRes

# Ported stock system_ext files (malibu-plugin-provider.jar and
# vendor.google.whitechapel.audio.hal.parserservice + .rc), staged and
# SHA-256 verified by `vos blobs ports grizzly`. With ports.namespace=true in
# device.json, vendor/google/grizzly/ports/Android.bp defines its own child
# soong_namespace (overriding vendor/google/grizzly/Android.bp's namespace per
# build/soong/android/namespace.go:468-476) and ports.mk exports it to Make.
$(call inherit-product, vendor/google/grizzly/ports/ports.mk)

# Enable AOSP audioserver IHalAdapterVendorExtension/default lookup for
# ported vendor.google.whitechapel.audio.hal.parserservice
# (stock system_ext/etc/build.prop:34; ref device_google_gs-common/audio/aidl.mk:31;
# frameworks/av/media/libaudiohal/impl/HalAdapterVendorExtensionWrapper.cpp:52).
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    ro.audio.ihaladaptervendorextension_enabled=true

# Hardware Power HAL ADPF frame cadence (60/120 Hz -> 16.666 ms), audio SW
# offload, and one-handed mode (stock product/etc/build.prop:224,295,298).
# Note: ro.thermal_warmreset=true is already set in devices/grizzly/device.mk.
PRODUCT_PRODUCT_PROPERTIES += \
    vendor.powerhal.adpf.rate=16666666 \
    persist.vendor.audio.sw_offload=true \
    ro.support_one_handed_mode=true

# Hardware ZRAM / writeback configuration for AOSP mmd
# (stock product/etc/build.prop:186-199,250-251; matches devices/macan/perf-battery/).
PRODUCT_PRODUCT_PROPERTIES += \
    ro.zram_backing_device_min_free_mb=1536 \
    mmd.zram.enabled=true \
    mmd.zram.size=50% \
    mmd.zram.comp_algorithm=lz4 \
    mmd.zram.writeback.enabled=true \
    mmd.zram.writeback.limit.enabled=true \
    mmd.zram.writeback.max_bytes_per_day=25769803776 \
    mmd.zram.writeback.idle.enabled=true \
    mmd.zram.writeback.huge_idle.enabled=false \
    mmd.zram.writeback.min_idle_seconds=0 \
    mmd.zram.writeback.max_idle_seconds=86400 \
    mmd.zram.writeback.use_nr_tags_prop=true \
    mmd.zram.writeback.partition_name=userdata_exp.zram \
    mmd.zram.writeback.device_size=2147483648 \
    mm.zram.maintenance.first_delay_seconds=86400 \
    mm.zram.maintenance.periodic_delay_seconds=86400

# Bluetooth and NFC hardware configuration.
$(call inherit-product, vendor/vibeos/devices/grizzly/connectivity/connectivity.mk)

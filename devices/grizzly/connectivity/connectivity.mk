#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Hardware Bluetooth and NFC system-side configuration for Pixel 11 Pro (grizzly).
# Modelled on vendor/vibeos/devices/macan/connectivity/connectivity.mk and
# cross-checked against:
#   - stock CP4A.261205.008.B2 product/etc/build.prop:63-79,202-234,254,262-297
#   - stock CP4A.261205.008.B2 product/etc/libnfc-nci.conf
#   - ref-pixel/device_google_caimito/device-caiman.mk:222-450
#   - ref-pixel/device_google_caimito/nfc/libnfc-nci.conf
#   - packages/modules/Nfc/libnfc-nci/src/adaptation/nfc_config.cc:42-47

# NFC NCI stack config (/product/etc/libnfc-nci.conf is read first by AOSP
# com.android.nfcservices before /vendor/etc/ and apex etc/).
# Vendor HAL (/vendor/bin/hw/android.hardware.nfc2-service.st), hardware feature
# XMLs, and NfcOverlayGrizzlyGsi.apk stay byte-identical on stock /vendor;
# VibeOSGrizzlyNfcRes adds nfc_proprietary_getcaps_supported=true.
PRODUCT_COPY_FILES += \
    vendor/vibeos/devices/grizzly/connectivity/libnfc-nci.conf:$(TARGET_COPY_OUT_PRODUCT)/etc/libnfc-nci.conf

# Bluetooth profiles (stock product/etc/build.prop:202-223,270-278,290;
# AOSP com.android.bt leaves profiles disabled unless set here).
# Google Voice Assistant Profile (vap.server) and Find My Device (finder) are dropped.
PRODUCT_PRODUCT_PROPERTIES += \
    bluetooth.device.class_of_device=90,66,12 \
    bluetooth.device_id.product_id=16667 \
    bluetooth.profile.a2dp.source.enabled=true \
    bluetooth.profile.asha.central.enabled=true \
    bluetooth.profile.avrcp.target.enabled=true \
    bluetooth.profile.bap.broadcast.assist.enabled=true \
    bluetooth.profile.bap.broadcast.source.enabled=true \
    bluetooth.profile.bap.unicast.client.enabled=true \
    bluetooth.profile.bas.client.enabled=true \
    bluetooth.profile.ccp.server.enabled=true \
    bluetooth.profile.csip.set_coordinator.enabled=true \
    bluetooth.profile.gatt.enabled=true \
    bluetooth.profile.gmap.enabled=true \
    bluetooth.profile.hap.client.enabled=true \
    bluetooth.profile.hfp.ag.enabled=true \
    bluetooth.profile.hid.device.enabled=true \
    bluetooth.profile.hid.host.enabled=true \
    bluetooth.profile.map.server.enabled=true \
    bluetooth.profile.mcp.server.enabled=true \
    bluetooth.profile.opp.enabled=true \
    bluetooth.profile.pan.nap.enabled=true \
    bluetooth.profile.pan.panu.enabled=true \
    bluetooth.profile.pbap.server.enabled=true \
    bluetooth.profile.sap.server.enabled=true \
    bluetooth.profile.tmap.broadcast_media_receiver.enabled=true \
    bluetooth.profile.vcp.controller.enabled=true

# Bluetooth audio, LE Audio offload, codecs, BLE subrate/RPA, and SWB
# (stock product/etc/build.prop:263-297). A2DP offload properties
# (ro.bluetooth.a2dp_offload.*) already live on stock /vendor/build.prop:393-395.
PRODUCT_PRODUCT_PROPERTIES += \
    persist.bluetooth.opus.enabled=true \
    persist.bluetooth.a2dp_aac.vbr_supported=true \
    ro.bluetooth.leaudio_switcher.supported=true \
    ro.bluetooth.leaudio_offload.supported=true \
    persist.bluetooth.leaudio_offload.disabled=false \
    ro.bluetooth.leaudio_broadcast_switcher.supported=true \
    bluetooth.core.le_audio.codec_extension_aidl.enabled=true \
    bluetooth.ble.allow_enc_with_bredr=true \
    bluetooth.ble.client.subrate_le_audio_mode_max_subrate.config=2 \
    bluetooth.ble.client.subrate_le_audio_mode_min_subrate.config=2 \
    bluetooth.core.le.dsa_transport_preference=iso-sw,le-acl \
    bluetooth.core.le.rpa_offload=true \
    bluetooth.hfp.swb.supported=true \
    bluetooth.leaudio.dual_bidirection_swb.supported=true \
    bluetooth.server.automatic_turn_on=true \
    persist.bluetooth.sw_offload=true \
    persist.bluetooth.leaudio.notify.idle.during.call=true \
    bluetooth.sco.managed_by_audio=true

# Bluetooth Quality Report (BQR) hardware controller telemetry parameters
# (stock product/etc/build.prop:228-234,265-268).
PRODUCT_PRODUCT_PROPERTIES += \
    persist.bluetooth.bqr.event_mask=295262 \
    persist.bluetooth.bqr.min_interval_ms=500 \
    persist.bluetooth.bqr.offload.eventid=3,4,2 \
    persist.bluetooth.bqr.offload.weight=20,10,40 \
    persist.bluetooth.bqr.offload.mode=1,1,3 \
    persist.bluetooth.bqr.offload.timeout_s=0,0,300 \
    persist.bluetooth.bqr.offload.associate_eventid=9,17 \
    persist.bluetooth.bqr.offload.associate_eventmask=14,15 \
    persist.bluetooth.bqr.vnd_quality_mask=16 \
    persist.bluetooth.bqr.vnd_trace_mask=0 \
    persist.bluetooth.vendor.btsnoop=false

# ARMv9 MTE exclusion for AOSP Bluetooth stack (stock product/etc/build.prop:254
# disables MTE on com.google.android.bluetooth; AOSP mainline package is
# com.android.bluetooth).
PRODUCT_PRODUCT_PROPERTIES += \
    persist.arm64.memtag.app.com.android.bluetooth=off

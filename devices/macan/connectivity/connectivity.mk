#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Stock OxygenOS Bluetooth (W6.11) and NFC (W6.13) base system-side
# configuration for OnePlus 15R (macan). See connectivity/README.

# Bluetooth profiles (stock system_ext/etc/build.prop lines 24-39).
# LE Audio profiles (bap.*, vcp, csip, mcp, ccp, hap) and ASHA are already
# enabled in stock vendor/build.prop; classic profiles default to false in
# AOSP com.android.bt unless explicitly enabled here.
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    bluetooth.profile.a2dp.source.enabled=true \
    bluetooth.profile.avrcp.target.enabled=true \
    bluetooth.profile.avrcp.controller.enabled=false \
    bluetooth.profile.hfp.ag.enabled=true \
    bluetooth.profile.gatt.enabled=true \
    bluetooth.profile.hid.host.enabled=true \
    bluetooth.profile.hid.device.enabled=true \
    bluetooth.profile.map.server.enabled=true \
    bluetooth.profile.opp.enabled=true \
    bluetooth.profile.pbap.server.enabled=true \
    bluetooth.profile.bas.client.enabled=true \
    bluetooth.profile.sap.server.enabled=false \
    bluetooth.profile.pbap.sim.enabled=false \
    bluetooth.profile.pan.nap.enabled=true \
    bluetooth.profile.pan.panu.enabled=true

# Bluetooth device identity, class of device, and BLE/ISO link parameters
# (stock system_ext/etc/build.prop lines 35, 43, 49-51).
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    bluetooth.device_id.vendor_id=0x001D \
    bluetooth.device.class_of_device=90,2,12 \
    bluetooth.core.le.max_number_of_concurrent_connections=10 \
    bluetooth.ble.iso_min_connection_interval=24 \
    bluetooth.ble.iso_max_connection_interval=40

# Bluetooth HFP aptX Voice / SWB and in-band ringing
# (stock system_ext/etc/build.prop lines 40-41, 136).
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    bluetooth.hfp.codec_aptx_voice.enabled=true \
    bluetooth.hfp.swb.aptx.power_management.enabled=true \
    persist.bluetooth.disableinbandringing=false

# Bluetooth LE Audio hardware offload and capabilities
# (stock system_ext/etc/build.prop lines 42, 44-47).
# A2DP offload (ro.bluetooth.a2dp_offload.supported, cap, codec extensibility)
# and bluetooth.core.le_audio.codec_extension_aidl.enabled are already set in
# stock vendor/build.prop.
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    ro.bluetooth.leaudio_offload.supported=true \
    persist.bluetooth.leaudio_offload.disabled=false \
    persist.bluetooth.leaudio.bypass_allow_list=true \
    bluetooth.leaudio.dual_bidirection_swb.supported=true \
    persist.bluetooth.leaudio.notify.idle.during.call=true

# Bluetooth A2DP source codec priorities matching stock
# system_ext/overlay/OplusBluetoothResource.apk (SBC=1001, Opus=1501, AAC=2001
# stay at AOSP defaults; aptX=3001, aptX HD=4001, LDAC=8001, LHDCv5=9002).
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    bluetooth.a2dp.source.aptx_priority.config=3001 \
    bluetooth.a2dp.source.aptx_hd_priority.config=4001 \
    bluetooth.a2dp.source.ldac_priority.config=8001 \
    bluetooth.a2dp.source.lhdcv5_priority.config=9002

# Bluetooth HCI snoop log privacy filters when filtered mode is used
# (stock system_ext/etc/build.prop lines 156-159).
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    persist.bluetooth.snooplogfilter.profiles.a2dp.enabled=true \
    persist.bluetooth.snooplogfilter.profiles.map=fullfilter \
    persist.bluetooth.snooplogfilter.profiles.pbap=fullfilter \
    persist.bluetooth.snooplogfilter.profiles.rfcomm.enabled=true

# NFC base properties (stock system/system/build.prop lines 167-168).
# Hardware features, /odm/etc/libnfc-nci.conf, and NXP AIDL v2 HAL live on
# stock odm; VibeOSMacanNfcRes overlays all stock NfcResCommon_Sys values.
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    ro.nfc.port=I2C \
    persist.nfc.secure_nfc=true

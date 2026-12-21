#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Telephony (MediaTek T900 AIDL v5 modem), AOSP open-source IMS stack, IWLAN,
# QualifiedNetworksService, GBA, CarrierConfig RRO, and hardware biometric
# permission XMLs for Google Pixel 11 Pro (grizzly).
#
# References:
#   - packages/modules/ImsStack/java/Android.bp:83-105
#   - packages/modules/ImsMedia/imsmedia.mk:2-5
#   - packages/modules/GenericBootstrappingArchitecture/Android.bp:19-43
#   - packages/services/Iwlan/Android.bp:16-61; ref-pixel/device_google_zumapro/device.mk:1083
#   - packages/services/QualifiedNetworksService/Android.bp:31-67
#   - stock CP4A.261205.008.B2 product/overlay/{TeleService,ImsStack,framework-res}__grizzly__auto_generated_rro_product.apk
#   - stock CP4A.261205.008.B2 product/etc/build.prop:200-201
#   - stock CP4A.261205.008.B2 product/etc/permissions/android.hardware.biometrics.face.xml
#   - ref-pixel/device_google_caimito/device-tokay.mk:114

# AOSP open-source IMS, IMS Media, GBA, IWLAN, and QualifiedNetworksService stack
# talking directly to stock /vendor MediaTek T900 AIDL HALs (IRadioIms v4, IImsMedia v2).
PRODUCT_PACKAGES += \
    ImsStack \
    ImsMediaService \
    libimsmedia \
    preinstalled-packages-imsmedia.xml \
    GbaService \
    Iwlan \
    QualifiedNetworksService

# Static product RROs:
# - VibeOSGrizzlyCarrierConfigRes: decoded from stock product/etc/CarrierSettings/*.pb
#   (devices/grizzly/carrierconfig.txt) targeting unchanged AOSP com.android.carrierconfig.
# - VibeOSGrizzlyTelephonyTeleServiceRes: overrides stock vendor/overlay/TeleService's
#   legacy com.shannon.* IMS/RCS/GBA package keys to AOSP com.android.imsstack and
#   com.android.gbaservice (matching stock product/overlay/TeleService).
# - VibeOSGrizzlyImsStackRes: mirrors stock product/overlay/ImsStack device-family map.
# - VibeOSGrizzlyTelephonyFrameworkRes: sets config_qualified_networks_service_package
#   to AOSP com.android.telephony.qns and carries stock product/overlay/framework-res
#   telephony/IMS/STK hardware keys.
PRODUCT_PACKAGES += \
    VibeOSGrizzlyCarrierConfigRes \
    VibeOSGrizzlyTelephonyTeleServiceRes \
    VibeOSGrizzlyImsStackRes \
    VibeOSGrizzlyTelephonyFrameworkRes

# Hardware biometric feature XML placed in /product/etc/permissions/ (as stock does,
# NOT in /vendor) so SystemServer binds to stock vendor APEX
# com.google.android.hardware.biometrics.face.apex (Tuscany IFace/default v4).
PRODUCT_PACKAGES += \
    vibeos-grizzly-biometrics-face.xml

# DSDS dual-SIM (via MEP eUICC on US SKU G7SWN) and modem-change behavior
# (stock product/etc/build.prop:200-201), plus HDR camera viewfinder layer handling
# (stock baseline/getprop.txt:926; ref-pixel/device_google_caimito/device-tokay.mk:114).
PRODUCT_PRODUCT_PROPERTIES += \
    persist.radio.multisim.config=dsds \
    persist.radio.reboot_on_modem_change=false \
    ro.surface_flinger.ignore_hdr_camera_layers=true

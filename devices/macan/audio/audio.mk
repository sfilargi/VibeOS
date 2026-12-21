#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Hardware audio HAL parameter shim on OnePlus 15R (macan):
# - Enables QTI AIDL VString vendor parameters in ParameterParser (frameworks/av/0002).
# - Runs VibeOSMacanAudio to send required libopluspal.so / libaudiocorehal.qti.so
#   parameters (speaker_mute, ringer_mode, audio_det_enable, init_atlas, and
#   vendor_audiorecord_orientation) via standard AudioManager.setParameters().

PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.audio.qti_vendor_params=true

PRODUCT_PACKAGES += \
    VibeOSMacanAudio

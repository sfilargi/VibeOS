#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Stock OxygenOS Clear Voice / Voice Isolation v2 (W1.5) for OnePlus 15R (macan).
# See call-voice/README.

# Signal VibeOSMacanAudio to delegate Voice Isolation v2 HAL parameters and UI
# to VibeOSMacanCallVoice so only one controller owns op_voice_call_nc_enabled
# and update_voice_call_nc_state.
PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.audio.call_voice_controller=true

PRODUCT_PACKAGES += \
    VibeOSMacanCallVoice

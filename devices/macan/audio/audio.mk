#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Stock OxygenOS audio parameter layer and policies on OnePlus 15R (macan).
# See audio/README.

PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.audio.qti_vendor_params=true \
    ro.vibeos.audio.macan_volume_tables=true \
    ro.vibeos.audio.stepless_volume=true \
    ro.vibeos.audio.multi_sounds_play=true \
    ro.vibeos.audio.volume_default_adjust=true \
    ro.vibeos.audio.speaker_clean=true \
    ro.vibeos.audio.a2dp_lea_delay_optimize=true

PRODUCT_PACKAGES += \
    VibeOSMacanAudio

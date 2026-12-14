// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio;

/** Exact stock OxygenOS Settings keys used on OnePlus 15R (macan). */
final class Keys {
    /** Settings.System: underwater camera mode (0 = off, 1 = on -> speaker_mute=On). */
    static final String SYS_UNDER_WATER_CAMERA_STATUS = "under_water_camera_status";

    /** Settings.System: allow simultaneous media playback (0 = off, 1 = on). */
    static final String SYS_MULTI_SOUNDS_PLAY = "multi_sounds_play";

    /** Settings.System: Voice Isolation v2 user switch (0 = off, 1 = on). */
    static final String SYS_VOICE_CALL_NC_ENABLED = "op_voice_call_nc_enabled";

    /** Settings.System: super power-save mode (disables voice isolation when 1). */
    static final String SYS_SUPER_POWERSAVE_MODE = "super_powersave_mode_state";

    /** Settings.System: VibeOS toggle for stock OplusMuteOnCall (default 1 = on, matching stock). */
    static final String SYS_MUTE_ON_CALL = "vibeos_audio_mute_on_call";

    /** Settings.Global: Voice Isolation v2 active runtime state (0 = inactive, 1 = active). */
    static final String GLOBAL_VOICE_CALL_NC_STATE = "op_voice_call_nc_state";

    /** Settings.Global: play ringtone only on Bluetooth headset when connected (0 = both, 1 = BT only). */
    static final String GLOBAL_RING_NOT_DUPLICATE_OUTPUT = "ring_not_duplicate_output";

    /** Settings.Secure: default volume button target (0 = media, 1 = ringtone). */
    static final String SECURE_DEFAULT_VOLUME_TYPE = "oplus_customize_default_volume_type";

    /** Settings.Secure: thermal safety volume mode (0 = stock heavy-game threshold 10; 1 = all-apps threshold 9). */
    static final String SECURE_THERMAL_SAFETY_MODE = "thermal_safety_mode";

    /** Broadcast sent by stock AudioServiceExtImpl when Voice Isolation v2 active state changes. */
    static final String ACTION_AUDIO_NCSTATE_UPDATE = "android.media.ACTION_AUDIO_NCSTATE_UPDATE";

    private Keys() {}
}

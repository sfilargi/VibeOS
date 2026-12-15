// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.callvoice;

/** Exact stock OxygenOS Settings keys, broadcast actions, and preferences for W1.5. */
final class Keys {
    /** Settings.System (per-user): Clear Voice / Voice Isolation v2 master switch (0 = off, 1 = on). */
    static final String SYS_VOICE_CALL_NC_ENABLED = "op_voice_call_nc_enabled";

    /** Settings.System (per-user): whether Clear Voice detail page has been shown (0 = no, 1 = yes). */
    static final String SYS_HAS_SHOW_VOICE_CALL_NC_DETAIL = "has_show_voice_call_nc_detail";

    /** Settings.System (user 0): super power-save mode (1 suppresses voice isolation). */
    static final String SYS_SUPER_POWERSAVE_MODE = "super_powersave_mode_state";

    /** Settings.Global: live runtime Voice Isolation v2 active state (0 = inactive, 1 = active). */
    static final String GLOBAL_VOICE_CALL_NC_STATE = "op_voice_call_nc_state";

    /** Protected broadcast sent on Voice Isolation active-state transitions (stock AudioServiceExtImpl). */
    static final String ACTION_AUDIO_NCSTATE_UPDATE = "android.media.ACTION_AUDIO_NCSTATE_UPDATE";

    /** Stock action that opens the Clear Voice detail page. */
    static final String ACTION_VOICE_NC_PAGE_DETAIL = "oplus.intent.action.voice_nc_page_detail";

    /** SharedPreferences name and key matching stock VoiceCallNcSettingsHelper. */
    static final String PREFS_NAME = "voice_call_nc_preferences";
    static final String PREF_FIRST_HEADSET_SHOW = "first_headset_show";

    private Keys() {}
}

// SPDX-License-Identifier: Apache-2.0
package org.vibeos.settings

/**
 * Sound themes, like Samsung's (owner decision 2026-12-24): Galaxy, Calm, Fun and Retro, from the
 * owner's Galaxy S26 sounds (vendor/vibeos/prebuilts/sounds.txt). A theme is
 *
 *  - an overlay of the framework's touch and keyboard sounds (vendor/vibeos/sounds/themes/), one
 *    per theme in [CATEGORY], switched with `OverlayManager.setEnabledExclusiveInCategory` as
 *    Navigation mode switches its overlays; Galaxy is the default (sounds/sounds.mk);
 *  - Samsung's theme files for the charging and low-battery sounds, which Android reads from the
 *    `Settings.Global` paths [chargingStartedSound] and [lowBatterySound];
 *  - a ringtone and a notification sound from the theme's folder: Samsung's own theme leaves
 *    those alone, the owner chose that picking a theme sets them too. Galaxy's are the defaults of
 *    a new setup (ro.config.ringtone / ro.config.notification_sound); the others follow Samsung's
 *    showcase track per theme (Calm "Bach Siciliano", Fun "Lalala", Retro "80s Phone").
 */
data class SoundTheme(
    val name: String,
    val overlayPackage: String,
    val ringtoneFile: String,
    val notificationFile: String,
    /** Samsung's file-name suffix of the theme's UI sounds: "" for Galaxy, "_Calm", ... */
    val uiSuffix: String,
) {
    val lowBatterySound: String get() = "${SoundThemes.UI_DIR}/LowBattery$uiSuffix.ogg"
    val chargingStartedSound: String get() = "${SoundThemes.UI_DIR}/ChargingStarted$uiSuffix.ogg"

    /** "Over the Horizon 2026 · Signal": the theme's ringtone and notification sound. */
    val summary: String
        get() = "${SoundThemes.titleOf(ringtoneFile)} · ${SoundThemes.titleOf(notificationFile)}"
}

object SoundThemes {
    const val CATEGORY = "org.vibeos.theme.sound"
    const val UI_DIR = "/product/media/audio/ui"

    val GALAXY = SoundTheme(
        "Galaxy", "org.vibeos.overlay.soundtheme.galaxy",
        "ACH_Over_the_Horizon_2026.ogg", "ACH_Signal.ogg", "",
    )
    val CALM = SoundTheme(
        "Calm", "org.vibeos.overlay.soundtheme.calm",
        "ACH_Bach_Siciliano.ogg", "ACH_Gentle_Bells.ogg", "_Calm",
    )
    val FUN = SoundTheme(
        "Fun", "org.vibeos.overlay.soundtheme.fun",
        "ACH_Lalala.ogg", "ACH_Bright.ogg", "_Fun",
    )
    val RETRO = SoundTheme(
        "Retro", "org.vibeos.overlay.soundtheme.retro",
        "ACH_80s_Phone.ogg", "ACH_90s_Text.ogg", "_Retro",
    )

    val ALL: List<SoundTheme> = listOf(GALAXY, CALM, FUN, RETRO)

    fun forOverlay(overlayPackage: String?): SoundTheme? = ALL.firstOrNull { it.overlayPackage == overlayPackage }

    /** The sound's title as Samsung names it: "ACH_Over_the_Horizon_2026.ogg" -> "Over the Horizon 2026". */
    fun titleOf(file: String): String = file.removePrefix("ACH_").removeSuffix(".ogg").replace('_', ' ')
}

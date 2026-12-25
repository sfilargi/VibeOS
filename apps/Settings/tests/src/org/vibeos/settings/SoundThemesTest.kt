// SPDX-License-Identifier: Apache-2.0
package org.vibeos.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Sound themes (SoundThemes.kt): the owner's 2026-12-24 picks and Samsung's file names. */
class SoundThemesTest {

    @Test
    fun fourThemesInSamsungsOrderWithGalaxyFirst() {
        assertEquals(listOf("Galaxy", "Calm", "Fun", "Retro"), SoundThemes.ALL.map { it.name })
        assertEquals(SoundThemes.GALAXY, SoundThemes.ALL.first())
    }

    @Test
    fun galaxyUsesTheNewSetupDefaults() {
        // sounds/sounds.mk ro.config.ringtone / ro.config.notification_sound
        assertEquals("ACH_Over_the_Horizon_2026.ogg", SoundThemes.GALAXY.ringtoneFile)
        assertEquals("ACH_Signal.ogg", SoundThemes.GALAXY.notificationFile)
    }

    @Test
    fun uiSoundsAreSamsungsThemeVariants() {
        assertEquals("/product/media/audio/ui/LowBattery.ogg", SoundThemes.GALAXY.lowBatterySound)
        assertEquals("/product/media/audio/ui/ChargingStarted.ogg", SoundThemes.GALAXY.chargingStartedSound)
        assertEquals("/product/media/audio/ui/LowBattery_Calm.ogg", SoundThemes.CALM.lowBatterySound)
        assertEquals("/product/media/audio/ui/ChargingStarted_Retro.ogg", SoundThemes.RETRO.chargingStartedSound)
    }

    @Test
    fun overlaysMatchTheThemeOverlayPackages() {
        // vendor/vibeos/sounds/themes/<Theme>/AndroidManifest.xml
        for (theme in SoundThemes.ALL) {
            assertEquals("org.vibeos.overlay.soundtheme.${theme.name.lowercase()}", theme.overlayPackage)
            assertEquals(theme, SoundThemes.forOverlay(theme.overlayPackage))
        }
        assertNull(SoundThemes.forOverlay("com.android.internal.systemui.navbar.gestural"))
        assertNull(SoundThemes.forOverlay(null))
    }

    @Test
    fun summaryNamesTheRingtoneAndNotificationSound() {
        assertEquals("Over the Horizon 2026 · Signal", SoundThemes.GALAXY.summary)
        assertEquals("Bach Siciliano · Gentle Bells", SoundThemes.CALM.summary)
        assertEquals("Lalala · Bright", SoundThemes.FUN.summary)
        assertEquals("80s Phone · 90s Text", SoundThemes.RETRO.summary)
    }
}

// SPDX-License-Identifier: Apache-2.0
package org.vibeos.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vibeos.launcher.workspace.UninstallSpec

/** Launcher3 `SecondaryDropTarget.supportsDrop` rules for the Home "Uninstall" target. */
class UninstallSpecTest {
    private fun can(
        resolves: Boolean = true,
        system: Boolean = false,
        private: Boolean = false,
        restricted: Boolean = false,
    ) = UninstallSpec.canUninstall(resolves, system, private, restricted)

    @Test
    fun userInstalledAppOffersUninstall() = assertTrue(can())

    @Test
    fun systemAppNeverOffersUninstall() = assertFalse(can(system = true))

    @Test
    fun privateSpaceAppDoesNotOfferUninstall() = assertFalse(can(private = true))

    @Test
    fun restrictedUserDoesNotOfferUninstall() = assertFalse(can(restricted = true))

    @Test
    fun unresolvedActivityDoesNotOfferUninstall() = assertFalse(can(resolves = false))

    @Test
    fun deleteIntentFlagsMatchLauncher3() {
        // FLAG_ACTIVITY_NEW_TASK (0x10000000) | FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS (0x00800000)
        assertEquals(0x10000000 or 0x00800000, UninstallSpec.DELETE_INTENT_FLAGS)
    }
}

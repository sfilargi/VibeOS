// SPDX-License-Identifier: Apache-2.0
package org.vibeos.settings

import android.os.Bundle
import android.os.Parcel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The back stack survives recreation (SettingsBackStackState; owner 2026-12-26). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsBackStackStateRoboTest {

    private val sessionRoutes: (SettingsRoute) -> Boolean = {
        it is SettingsRoute.ConfirmCredential || it is SettingsRoute.ScreenLock
    }

    /** Writes the state to a Parcel and reads it back, as the system does across processes. */
    private fun roundTrip(state: Bundle): Bundle {
        val parcel = Parcel.obtain()
        try {
            state.writeToParcel(parcel, 0)
            val bytes = parcel.marshall()
            val back = Parcel.obtain()
            try {
                back.unmarshall(bytes, 0, bytes.size)
                back.setDataPosition(0)
                return Bundle.CREATOR.createFromParcel(back).apply {
                    classLoader = SettingsRoute::class.java.classLoader
                }
            } finally {
                back.recycle()
            }
        } finally {
            parcel.recycle()
        }
    }

    @Test
    fun soundThemePickerStackIsRestoredAsIs() {
        val stack = listOf(SettingsRoute.Main, SettingsRoute.Sound, SettingsRoute.SoundThemePicker)
        val state = Bundle()
        SettingsBackStackState.save(state, stack, launchedDirectly = false, needsSession = sessionRoutes)

        val restored = SettingsBackStackState.restore(roundTrip(state))

        assertEquals(SettingsBackStackState.Restored(stack, launchedDirectly = false), restored)
    }

    @Test
    fun routesWithArgumentsKeepTheirValues() {
        val stack = listOf(
            SettingsRoute.Main,
            SettingsRoute.WifiConnect(ssid = "Home", secured = true, securityTypes = listOf(1, 2)),
            SettingsRoute.ApnEdit(subId = 3, apnId = 42L),
            SettingsRoute.SpecialAccessList(AppsSettingsLogic.SpecialAccessType.DISPLAY_OVER_OTHER_APPS),
            SettingsRoute.AppInfo(packageName = "org.vibeos.settings", userId = 10),
        )
        val state = Bundle()
        SettingsBackStackState.save(state, stack, launchedDirectly = true, needsSession = sessionRoutes)

        val restored = SettingsBackStackState.restore(roundTrip(state))

        assertEquals(SettingsBackStackState.Restored(stack, launchedDirectly = true), restored)
    }

    @Test
    fun credentialSessionRoutesAndAnythingAboveThemAreDropped() {
        val stack = listOf(
            SettingsRoute.Main,
            SettingsRoute.Security,
            SettingsRoute.ConfirmCredential(SecurityConfirmPurpose.OPEN_SCREEN_LOCK),
            SettingsRoute.ScreenLock(),
        )

        assertEquals(
            listOf(SettingsRoute.Main, SettingsRoute.Security),
            SettingsBackStackState.restorable(stack, sessionRoutes),
        )
    }

    @Test
    fun nothingToRestoreStartsFromTheIntent() {
        assertNull(SettingsBackStackState.restore(null))
        assertNull(SettingsBackStackState.restore(Bundle()))
        val onlySession = Bundle()
        SettingsBackStackState.save(
            onlySession,
            listOf(SettingsRoute.ConfirmCredential(SecurityConfirmPurpose.OPEN_SCREEN_LOCK)),
            launchedDirectly = true,
            needsSession = sessionRoutes,
        )
        assertNull(SettingsBackStackState.restore(roundTrip(onlySession)))
    }
}

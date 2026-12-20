/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.overlay.rams.settingsres

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.core.view.WindowInsetsControllerCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.settingslib.spa.framework.BrowseActivity
import com.android.settingslib.spa.framework.common.SettingsPageProvider
import com.android.settingslib.spa.framework.common.SettingsPageProviderRepository
import com.android.settingslib.spa.framework.common.SpaEnvironment
import com.android.settingslib.spa.framework.common.SpaEnvironmentFactory
import com.android.settingslib.spa.framework.common.createSettingsPage
import com.android.settingslib.spa.framework.theme.SettingsTheme
import com.android.settingslib.spa.framework.theme.settingsBackground
import com.android.settingslib.spa.framework.util.SESSION_BROWSE
import com.android.settingslib.spa.framework.util.appendSpaParams
import com.android.settingslib.spa.widget.preference.Preference
import com.android.settingslib.spa.widget.preference.PreferenceModel
import com.android.settingslib.spa.widget.preference.SwitchPreference
import com.android.settingslib.spa.widget.preference.SwitchPreferenceModel
import com.android.settingslib.spa.widget.scaffold.SettingsScaffold
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(AndroidJUnit4::class)
class SpaDarkThemeRoboTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "notnight")
    fun settingsTheme_inSystemLightMode_resolvesVibeOsV5DarkPalette() {
        var systemDark = true
        var resolved: ColorScheme? = null

        composeRule.setContent {
            systemDark = isSystemInDarkTheme()
            SettingsTheme {
                resolved = MaterialTheme.colorScheme
            }
        }
        composeRule.waitForIdle()

        assertFalse("VibeOS runs the platform in light mode", systemDark)
        assertVibeOsV5DarkScheme(resolved)
    }

    @Test
    @Config(qualifiers = "night")
    fun settingsTheme_inSystemNightMode_matchesVibeOsV5DarkPalette() {
        var systemDark = false
        var resolved: ColorScheme? = null

        composeRule.setContent {
            systemDark = isSystemInDarkTheme()
            SettingsTheme {
                resolved = MaterialTheme.colorScheme
            }
        }
        composeRule.waitForIdle()

        assertTrue("Expected night configuration", systemDark)
        assertVibeOsV5DarkScheme(resolved)
    }

    @Test
    @Config(qualifiers = "notnight")
    fun browseActivity_appNotifications_appInfo_allApps_resolveDarkSchemeAndDarkSystemBars() {
        val appContext = ApplicationProvider.getApplicationContext<Context>()
        val captured = LinkedHashMap<String, ColorScheme>()
        val providers = listOf(
            RecordingSpaPageProvider(
                name = "AppListNotifications",
                title = "App notifications",
                onComposed = { scheme -> captured["AppListNotifications"] = scheme },
            ),
            RecordingSpaPageProvider(
                name = "AppInfoSettings",
                title = "App info",
                onComposed = { scheme -> captured["AppInfoSettings"] = scheme },
            ),
            RecordingSpaPageProvider(
                name = "AllAppList",
                title = "All apps",
                onComposed = { scheme -> captured["AllAppList"] = scheme },
            ),
        )
        SpaEnvironmentFactory.reset(TestSpaEnvironment(appContext, providers))

        for (provider in providers) {
            val intent = Intent(appContext, BrowseActivity::class.java).appendSpaParams(
                destination = provider.name,
                sessionName = SESSION_BROWSE,
            )
            ActivityScenario.launch<BrowseActivity>(intent).use { scenario ->
                ShadowLooper.idleMainLooper()
                composeRule.waitForIdle()
                scenario.onActivity { activity ->
                    val insetsController =
                        WindowInsetsControllerCompat(activity.window, activity.window.decorView)
                    assertFalse(
                        "${provider.name} must keep light status bar icons on #000000 canvas",
                        insetsController.isAppearanceLightStatusBars,
                    )
                    assertFalse(
                        "${provider.name} must keep light navigation bar icons on #000000 canvas",
                        insetsController.isAppearanceLightNavigationBars,
                    )
                }
                composeRule.onNodeWithText(provider.title).assertIsDisplayed()
            }
            assertVibeOsV5DarkScheme(captured[provider.name])
        }
    }

    @Test
    @Config(qualifiers = "notnight")
    fun classicSettingsLibAndGlifColors_remainVibeOsV5Dark() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val res = context.resources
        val pkg = context.packageName

        fun colorByName(name: String): Int {
            val id = res.getIdentifier(name, "color", pkg)
            assertTrue("Expected color resource $name in overlay", id != 0)
            return res.getColor(id, context.theme)
        }

        // Classic PreferenceFragment tokens (SettingsLibSettingsTheme)
        assertEquals(0xFF000000.toInt(), colorByName("settingslib_materialColorBackground"))
        assertEquals(0xFF000000.toInt(), colorByName("settingslib_materialColorSurface"))
        assertEquals(0xFF000000.toInt(), colorByName("settingslib_materialColorSurfaceContainer"))
        assertEquals(0xFFF4ECDB.toInt(), colorByName("settingslib_materialColorOnSurface"))
        assertEquals(0xFFF4ECDB.toInt(), colorByName("settingslib_materialColorPrimary"))
        assertEquals(0xFFF26B1F.toInt(), colorByName("settingslib_materialColorError"))
        assertEquals(0xFFF26B1F.toInt(), colorByName("settingslib_thumb_on_color"))
        assertEquals(0xFFF4ECDB.toInt(), colorByName("settingslib_track_on_color"))

        // Material semantic aliases and Glif / biometric enrollment tokens
        assertEquals(0xFF000000.toInt(), colorByName("materialColorSurfaceContainer"))
        assertEquals(0xFFF4ECDB.toInt(), colorByName("materialColorOnSurface"))
        assertEquals(0xFFF26B1F.toInt(), colorByName("materialColorTertiary"))
        assertEquals(0xFF000000.toInt(), colorByName("sud_color_background_light"))
        assertEquals(0xFF000000.toInt(), colorByName("sud_system_surface_container_light"))
        assertEquals(0xFFF4ECDB.toInt(), colorByName("sud_system_primary_text"))
    }

    private fun assertVibeOsV5DarkScheme(scheme: ColorScheme?) {
        assertNotNull("ColorScheme must be resolved", scheme)
        val s = scheme!!
        assertEquals(VIBE_BLACK, s.background)
        assertEquals(VIBE_BLACK, s.surface)
        assertEquals(VIBE_BLACK, s.surfaceContainer)
        assertEquals(VIBE_BLACK, s.settingsBackground)
        assertEquals(VIBE_BLACK, s.surfaceBright)
        assertEquals(VIBE_BLACK, s.surfaceContainerLow)
        assertEquals(VIBE_BLACK, s.surfaceContainerLowest)
        assertEquals(VIBE_TINT, s.surfaceContainerHigh)
        assertEquals(VIBE_TINT, s.surfaceContainerHighest)
        assertEquals(VIBE_TINT, s.surfaceVariant)
        assertEquals(VIBE_CREAM, s.onBackground)
        assertEquals(VIBE_CREAM, s.onSurface)
        assertEquals(VIBE_MUTED, s.onSurfaceVariant)
        assertEquals(VIBE_CREAM, s.primary)
        assertEquals(VIBE_BLACK, s.onPrimary)
        assertEquals(VIBE_TINT, s.primaryContainer)
        assertEquals(VIBE_CREAM, s.onPrimaryContainer)
        assertEquals(VIBE_CREAM, s.secondary)
        assertEquals(VIBE_BLACK, s.onSecondary)
        assertEquals(VIBE_TINT, s.secondaryContainer)
        assertEquals(VIBE_CREAM, s.onSecondaryContainer)
        assertEquals(VIBE_ORANGE, s.tertiary)
        assertEquals(VIBE_BLACK, s.onTertiary)
        assertEquals(VIBE_ORANGE, s.error)
        assertEquals(VIBE_BLACK, s.onError)
        assertEquals(VIBE_TINT, s.errorContainer)
        assertEquals(VIBE_ORANGE, s.onErrorContainer)
        assertEquals(VIBE_MUTED, s.outline)
        assertEquals(VIBE_LINE, s.outlineVariant)
        assertEquals(VIBE_TINT, s.primaryFixed)
        assertEquals(VIBE_CREAM, s.onPrimaryFixed)
        assertEquals(VIBE_CREAM, s.inverseSurface)
        assertEquals(VIBE_BLACK, s.inverseOnSurface)
        assertEquals(VIBE_ORANGE, s.inversePrimary)
    }

    private class RecordingSpaPageProvider(
        override val name: String,
        val title: String,
        private val onComposed: (ColorScheme) -> Unit,
    ) : SettingsPageProvider {
        @Composable
        override fun Page(arguments: Bundle?) {
            onComposed(MaterialTheme.colorScheme)
            SettingsScaffold(title = title) {
                SwitchPreference(
                    object : SwitchPreferenceModel {
                        override val title = "Allow notifications"
                        override val checked = { true }
                        override val onCheckedChange: (Boolean) -> Unit = {}
                    }
                )
                Preference(
                    object : PreferenceModel {
                        override val title = "Permissions"
                    }
                )
            }
        }
    }

    private class TestSpaEnvironment(
        context: Context,
        private val providers: List<SettingsPageProvider>,
    ) : SpaEnvironment(context) {
        override val pageProviderRepository = lazy {
            SettingsPageProviderRepository(
                allPageProviders = providers,
                rootPages = listOf(providers.first().createSettingsPage()),
            )
        }
    }

    companion object {
        private val VIBE_BLACK = Color(0xFF000000)
        private val VIBE_CREAM = Color(0xFFF4ECDB)
        private val VIBE_MUTED = Color(0xB3F4ECDB)
        private val VIBE_LINE = Color(0x59F4ECDB)
        private val VIBE_TINT = Color(0xFF22211F)
        private val VIBE_ORANGE = Color(0xFFF26B1F)
    }
}

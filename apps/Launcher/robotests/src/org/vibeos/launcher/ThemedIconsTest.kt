/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.ComponentName
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.os.Process
import android.os.UserHandle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule

/**
 * Themed icons the AOSP Launcher3 way (iconloaderlib mono/MonoIconThemeController.kt): an app's
 * monochrome layer replaces its monogram; apps without one keep the monogram (owner 2026-12-19,
 * StavMail ships the v5 Mail icon itself).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class ThemedIconsTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    /** A monochrome layer that is opaque in the central [visible] of the 108 dp canvas. */
    private fun monoCovering(visible: Float): Drawable =
        InsetDrawable(ColorDrawable(Color.BLACK), (1f - visible) / 2f)

    @Test
    fun alphaBitmapShowsTheVisible72dpOfTheAdaptiveCanvasLikeLauncher3() {
        // Opaque over exactly the visible 72 of 108 dp: Launcher3's -extraInset maps it onto the
        // whole bitmap, corners included.
        val full = monochromeAlphaBitmap(monoCovering(72f / 108f), 90)
        assertEquals(255, Color.alpha(full.getPixel(1, 1)))
        assertEquals(255, Color.alpha(full.getPixel(45, 45)))

        // A 48 dp glyph (the adaptive icon keyline): 2/3 of the bitmap, centred.
        val glyph = monochromeAlphaBitmap(monoCovering(48f / 108f), 90)
        assertEquals(0, Color.alpha(glyph.getPixel(10, 45)))
        assertEquals(255, Color.alpha(glyph.getPixel(20, 45)))
        assertEquals(255, Color.alpha(glyph.getPixel(45, 45)))
        assertEquals(255, Color.alpha(glyph.getPixel(69, 45)))
        assertEquals(0, Color.alpha(glyph.getPixel(80, 45)))
    }

    @Test
    fun drawerDrawsTheThemedIconOfAnAppThatShipsOneAndTheMonogramOtherwise() {
        val user = Process.myUserHandle()
        val apps = listOf(
            app("com.example.art", "Art", user),
            app("com.stavmail.mail", "StavMail", user),
        )
        val source = object : ThemedIconSource {
            override fun monochrome(packageName: String, className: String?, user: UserHandle?): Drawable? =
                if (packageName == "com.stavmail.mail") monoCovering(48f / 108f) else null
        }

        val rule = screenshotRule.composeRule
        rule.setContent {
            CompositionLocalProvider(LocalThemedIconSource provides source) {
                AllAppsDrawerBody(
                    apps = apps,
                    query = "",
                    keyboardVisible = false,
                    onActivateSearch = {},
                    onClearQuery = {},
                    onLaunchApp = { _, _ -> },
                    onClose = {},
                )
            }
        }
        // ListRow merges its children into the row, so look in the unmerged tree.
        rule.onNodeWithTag("themed-icon-com.stavmail.mail", useUnmergedTree = true).assertIsDisplayed()
        // Art ships no monochrome layer: it keeps its monogram (the drawer's section letters
        // are text too, so check the absence of a themed icon instead of counting letters).
        rule.onNodeWithTag("themed-icon-com.example.art", useUnmergedTree = true).assertDoesNotExist()
    }

    private fun app(pkg: String, label: String, user: UserHandle) = InstalledApp(
        componentName = ComponentName(pkg, "$pkg.MainActivity"),
        userHandle = user,
        userSerialNumber = 0L,
        label = label,
        tool = LauncherCatalogSpec.resolveTool(pkg),
        monogram = LauncherCatalogSpec.monogramChar(label),
        isWorkProfile = false,
    )
}

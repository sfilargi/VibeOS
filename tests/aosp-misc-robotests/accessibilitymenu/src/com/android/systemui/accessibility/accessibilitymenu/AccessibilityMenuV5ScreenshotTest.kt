/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.systemui.accessibility.accessibilitymenu

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "w424dp-h933dp-xxhdpi")
class AccessibilityMenuV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("vibe.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/vibe-screenshots"
            return File(base, "v36-aosp-misc/accessibilitymenu").apply { mkdirs() }
        }

    @Test
    fun captureAccessibilityMenuV5Screen() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        activity.setTheme(R.style.ServiceTheme)
        val inflater = LayoutInflater.from(activity)

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.view_background)
            setPadding(36, 48, 36, 24)
        }
        val grid = GridLayout(activity).apply {
            columnCount = 3
            rowCount = 3
        }
        val items = listOf(
            R.drawable.ic_logo_a11y_power to "Power",
            R.drawable.ic_logo_a11y_volume_down to "Volume down",
            R.drawable.ic_logo_a11y_volume_up to "Volume up",
            R.drawable.ic_logo_a11y_recent_apps to "Recent apps",
            R.drawable.ic_logo_a11y_brightness_down to "Brightness down",
            R.drawable.ic_logo_a11y_brightness_up to "Brightness up",
            R.drawable.ic_logo_a11y_lock to "Lock screen",
            R.drawable.ic_logo_a11y_quick_settings to "Quick Settings",
            R.drawable.ic_logo_a11y_screenshot to "Screenshot",
        )
        for ((iconRes, label) in items) {
            val cell = inflater.inflate(R.layout.grid_item, grid, false)
            cell.findViewById<ImageButton>(R.id.shortcutIconBtn).setImageResource(iconRes)
            cell.findViewById<TextView>(R.id.shortcutLabel).text = label
            val lp = GridLayout.LayoutParams().apply {
                width = 340
                height = 340
            }
            grid.addView(cell, lp)
        }
        card.addView(grid)
        val footer = inflater.inflate(R.layout.footerlayout_switch_page, card, false)
        footer.visibility = View.VISIBLE
        card.addView(footer)

        val root = FrameLayout(activity).apply {
            setBackgroundColor(Color.BLACK)
            addView(card, FrameLayout.LayoutParams(
                1140, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = 144 })
        }
        val wSpec = View.MeasureSpec.makeMeasureSpec(1272, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(2800, View.MeasureSpec.EXACTLY)
        root.measure(wSpec, hSpec)
        root.layout(0, 0, 1272, 2800)
        val bmp = Bitmap.createBitmap(1272, 2800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        root.draw(canvas)
        val dest = File(outDir, "01_paged_menu_grid.png")
        FileOutputStream(dest).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(dest.length() > 1000L)
    }
}

/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.intentresolver

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class IntentResolverV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("vibe.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/vibe-screenshots"
            return File(base, "v36-aosp-pickers/intentresolver").apply { mkdirs() }
        }

    private fun renderAndSave(name: String, view: View): Bitmap {
        val wSpec = View.MeasureSpec.makeMeasureSpec(1272, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(2800, View.MeasureSpec.EXACTLY)
        view.measure(wSpec, hSpec)
        view.layout(0, 0, 1272, 2800)
        val bmp = Bitmap.createBitmap(1272, 2800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        view.draw(canvas)
        val dest = File(outDir, "$name.png")
        FileOutputStream(dest).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(dest.length() > 1000L)
        return bmp
    }

    @Test
    fun captureIntentResolverV5Screens() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.Theme_DeviceDefault_Chooser)
        val inflater = LayoutInflater.from(activity)
        val density = activity.resources.displayMetrics.density

        // 1. Share sheet: headline + text preview + action pills + alphabetical VibeOS v5 rows
        val sheetRoot = FrameLayout(activity).apply { setBackgroundColor(0x99000000.toInt()) }
        val sheet = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(0, (24 * density).toInt(), 0, (48 * density).toInt())
        }
        val headline = inflater.inflate(R.layout.chooser_headline_row, sheet, false)
        headline.findViewById<TextView>(R.id.headline)?.apply {
            visibility = View.VISIBLE
            text = "Share"
            setTextColor(0xFFF4ECDB.toInt())
        }
        sheet.addView(headline)

        val preview = inflater.inflate(R.layout.chooser_grid_preview_text, sheet, false)
        preview.findViewById<TextView>(R.id.content_preview_title)?.text = "Dinner plans"
        preview.findViewById<TextView>(R.id.content_preview_text)?.text =
            "Meet at 7:30 PM at the corner bistro."
        sheet.addView(preview)

        val actionsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding((24 * density).toInt(), (8 * density).toInt(), (24 * density).toInt(), (12 * density).toInt())
        }
        listOf("Copy", "Nearby", "Edit").forEach { label ->
            val btn = inflater.inflate(R.layout.chooser_action_view, null) as Button
            btn.text = label
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = (10 * density).toInt() }
            actionsRow.addView(btn, lp)
        }
        sheet.addView(actionsRow)

        val targets = listOf(
            "Browser" to "org.vibeos.browser",
            "Files" to "org.vibeos.files",
            "Mail" to "org.vibeos.mail",
            "Messages" to "org.vibeos.messages",
            "Notes" to "org.vibeos.notes",
            "Signal" to "org.thoughtcrime.securesms",
        )
        val tileSizePx = (44 * density).toInt()
        for ((label, pkg) in targets) {
            val row = inflater.inflate(R.layout.chooser_vibe_row, sheet, false)
            row.findViewById<ImageView>(android.R.id.icon).setImageDrawable(
                VibeAppTileDrawable.create(pkg, label, tileSizePx),
            )
            row.findViewById<TextView>(android.R.id.text1).text = label
            sheet.addView(row)
        }
        sheetRoot.addView(
            sheet,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )
        val bmp1 = renderAndSave("01_intentresolver_share_sheet", sheetRoot)
        assertEquals(Color.BLACK, bmp1.getPixel(20, 2700))

        // 2. File preview + target actions dialog
        val dialogRoot = FrameLayout(activity).apply { setBackgroundColor(0xFF000000.toInt()) }
        val fileColumn = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (120 * density).toInt(), 0, (48 * density).toInt())
        }
        val filePreview = inflater.inflate(R.layout.chooser_grid_preview_file, fileColumn, false)
        filePreview.findViewById<TextView>(R.id.content_preview_filename)?.text = "boarding-pass.pdf"
        fileColumn.addView(filePreview)
        val dialog = inflater.inflate(R.layout.chooser_dialog, fileColumn, false)
        dialog.findViewById<TextView>(android.R.id.title)?.text = "Messages"
        dialog.findViewById<ImageView>(android.R.id.icon)?.setImageDrawable(
            VibeAppTileDrawable.create("org.vibeos.messages", "Messages", (24 * density).toInt()),
        )
        val dlgLp = LinearLayout.LayoutParams(
            (280 * density).toInt(),
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = (32 * density).toInt()
        }
        fileColumn.addView(dialog, dlgLp)
        dialogRoot.addView(fileColumn)
        renderAndSave("02_intentresolver_file_and_dialog", dialogRoot)

        // 3. Empty state
        val empty = inflater.inflate(R.layout.resolver_empty_states, null, false)
        empty.setBackgroundColor(Color.BLACK)
        empty.findViewById<View>(android.R.id.empty)?.visibility = View.GONE
        empty.findViewById<TextView>(R.id.resolver_empty_state_title)?.apply {
            visibility = View.VISIBLE
            text = "No apps can share this"
        }
        empty.findViewById<TextView>(R.id.resolver_empty_state_subtitle)?.apply {
            visibility = View.VISIBLE
            text = "Install an app that handles this file type."
        }
        renderAndSave("03_intentresolver_empty_state", empty)
    }
}

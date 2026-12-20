/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.storagemanager

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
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
class StorageManagerV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("rams.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/rams-screenshots"
            return File(base, "v36-aosp-misc/storagemanager").apply { mkdirs() }
        }

    private fun renderFullScreen(name: String, view: View) {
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
    }

    @Test
    fun captureStorageManagerV5Screens() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        activity.setTheme(R.style.StorageManager)
        val inflater = LayoutInflater.from(activity)

        val main = inflater.inflate(R.layout.settings_main_prefs, null)
        main.findViewById<View>(R.id.button_bar).visibility = View.VISIBLE
        main.findViewById<Button>(R.id.skip_button).visibility = View.VISIBLE
        main.findViewById<Button>(R.id.skip_button).text = "Cancel"
        main.findViewById<Button>(R.id.next_button).text = "Free up 1.4 GB"
        renderFullScreen("01_empty_state_and_bar", main)

        val listHost = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        val infoRow = inflater.inflate(R.layout.informational_preference, listHost, false)
        infoRow.findViewById<TextView>(android.R.id.title).text =
            "Items older than 30 days are selected"
        listHost.addView(infoRow)
        for ((title, size) in listOf(
            "Downloads" to "412 MB",
            "Photos & videos" to "864 MB",
            "Apps" to "152 MB"
        )) {
            val row = inflater.inflate(R.layout.deletion_preference, listHost, false)
            row.findViewById<TextView>(android.R.id.title).text = title
            row.findViewById<TextView>(android.R.id.summary).text = size
            listHost.addView(row)
        }
        renderFullScreen("02_deletion_rows", listHost)

        val d = activity.resources.displayMetrics.density
        val root = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.vibe_dialog_bg)
            setPadding((16 * d).toInt(), (24 * d).toInt(), (16 * d).toInt(), (24 * d).toInt())
        }
        card.addView(TextView(activity).apply {
            text = activity.getString(R.string.deletion_helper_clear_dialog_title)
            textSize = 22f
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((24 * d).toInt(), (8 * d).toInt(), (24 * d).toInt(), (8 * d).toInt())
        })
        card.addView(TextView(activity).apply {
            text = "Remove 1.4 GB of selected files to free up space?"
            textSize = 15f
            setTextColor(0xB3F4ECDB.toInt())
            setPadding((24 * d).toInt(), (8 * d).toInt(), (24 * d).toInt(), (16 * d).toInt())
        })
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding((24 * d).toInt(), (12 * d).toInt(), (24 * d).toInt(), (8 * d).toInt())
        }
        bar.addView(Button(activity, null, 0, R.style.VibeDialogButtonSecondary).apply {
            text = activity.getString(android.R.string.cancel)
        })
        bar.addView(Button(activity, null, 0, R.style.VibeDialogButtonPrimary).apply {
            text = activity.getString(R.string.deletion_helper_clear_dialog_remove)
        })
        card.addView(bar)
        root.addView(card, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        renderFullScreen("03_confirm_deletion_dialog", root)
    }
}

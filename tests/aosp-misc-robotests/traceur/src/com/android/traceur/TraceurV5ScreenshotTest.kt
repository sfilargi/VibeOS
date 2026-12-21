/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.traceur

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
class TraceurV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("vibe.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/vibe-screenshots"
            return File(base, "v36-aosp-misc/traceur").apply { mkdirs() }
        }

    @Test
    fun captureTraceurV5ConsentDialog() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        activity.setTheme(R.style.Theme_Traceur_VibeDialog)
        val checkboxView = LayoutInflater.from(activity)
            .inflate(R.layout.consent_dialog_checkbox, null)
        val d = activity.resources.displayMetrics.density
        val root = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.vibe_dialog_bg)
            setPadding((16 * d).toInt(), (24 * d).toInt(), (16 * d).toInt(), (24 * d).toInt())
        }
        card.addView(TextView(activity).apply {
            text = activity.getString(R.string.share_file)
            textSize = 22f
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((24 * d).toInt(), (8 * d).toInt(), (24 * d).toInt(), (8 * d).toInt())
        })
        card.addView(TextView(activity).apply {
            text = activity.getString(R.string.system_trace_sensitive_data)
            textSize = 15f
            setTextColor(0xB3F4ECDB.toInt())
            setPadding((24 * d).toInt(), (8 * d).toInt(), (24 * d).toInt(), (8 * d).toInt())
        })
        card.addView(checkboxView)
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding((24 * d).toInt(), (16 * d).toInt(), (24 * d).toInt(), (8 * d).toInt())
        }
        bar.addView(Button(activity, null, 0, R.style.VibeDialogButtonSecondary).apply {
            text = activity.getString(android.R.string.cancel)
        })
        bar.addView(Button(activity, null, 0, R.style.VibeDialogButtonPrimary).apply {
            text = activity.getString(R.string.share)
        })
        card.addView(bar)
        root.addView(card, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1272, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2800, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1272, 2800)
        val bmp = Bitmap.createBitmap(1272, 2800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        root.draw(canvas)
        val dest = File(outDir, "01_user_consent_dialog.png")
        FileOutputStream(dest).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(dest.length() > 1000L)
    }
}

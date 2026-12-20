/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.wifi.resources

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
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
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class WifiDialogV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("rams.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/rams-screenshots"
            return File(base, "v36-aosp-telephony/wifidialog").apply { mkdirs() }
        }

    @Test
    fun captureWifiP2pDialog() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.wifi_dialog)
        val d = activity.resources.displayMetrics.density
        val inflater = LayoutInflater.from(activity)

        val frame = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.vibe_dialog_bg)
            val p = (24 * d).toInt()
            setPadding(p, p, p, p)
        }
        card.addView(TextView(activity).apply {
            text = "Wi-Fi Direct invitation"
            textSize = 22f
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((16 * d).toInt(), (8 * d).toInt(), (16 * d).toInt(), (12 * d).toInt())
        })
        val p2pView = inflater.inflate(R.layout.wifi_p2p_dialog, card, false)
        val row = inflater.inflate(R.layout.wifi_p2p_dialog_row, card, false)
        row.findViewById<TextView>(R.id.name).text = "From"
        row.findViewById<TextView>(R.id.value).text = "Studio Printer"
        p2pView.findViewById<LinearLayout>(R.id.info).addView(row)
        card.addView(p2pView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        frame.addView(card, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ))

        val wSpec = View.MeasureSpec.makeMeasureSpec(1272, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(2800, View.MeasureSpec.EXACTLY)
        frame.measure(wSpec, hSpec)
        frame.layout(0, 0, 1272, 2800)
        val bmp = Bitmap.createBitmap(1272, 2800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        frame.draw(canvas)
        val dest = File(outDir, "01_wifi_p2p_dialog.png")
        FileOutputStream(dest).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(dest.length() > 1000L)
    }
}

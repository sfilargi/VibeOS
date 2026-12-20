/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.apps.tag

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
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
class TagV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("rams.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/rams-screenshots"
            return File(base, "v36-aosp-telephony/tag").apply { mkdirs() }
        }

    @Test
    fun captureTagViewerScreen() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.TagTheme)
        val d = activity.resources.displayMetrics.density
        val inflater = LayoutInflater.from(activity)

        val root = inflater.inflate(R.layout.tag_viewer, null)
        root.setBackgroundColor(Color.BLACK)
        val list = root.findViewById<LinearLayout>(R.id.list)
        list.setPadding(0, (56 * d).toInt(), 0, 0)
        list.addView(TextView(activity).apply {
            text = "New tag collected"
            textSize = 28f
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((24 * d).toInt(), (12 * d).toInt(), (24 * d).toInt(), (20 * d).toInt())
        })
        val textRec = inflater.inflate(R.layout.tag_text, list, false) as TextView
        textRec.text = "Conference Room B — Wi-Fi guest badge"
        list.addView(textRec)
        list.addView(inflater.inflate(R.layout.tag_divider, list, false))
        val uriRec = inflater.inflate(R.layout.tag_uri, list, false)
        uriRec.findViewById<TextView>(R.id.primary).text = "Open link"
        uriRec.findViewById<TextView>(R.id.secondary).text = "https://vibeos.org/docs"
        list.addView(uriRec)

        val wSpec = View.MeasureSpec.makeMeasureSpec(1272, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(2800, View.MeasureSpec.EXACTLY)
        root.measure(wSpec, hSpec)
        root.layout(0, 0, 1272, 2800)
        val bmp = Bitmap.createBitmap(1272, 2800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        root.draw(canvas)
        val dest = File(outDir, "01_tag_viewer.png")
        FileOutputStream(dest).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(dest.length() > 1000L)
    }
}

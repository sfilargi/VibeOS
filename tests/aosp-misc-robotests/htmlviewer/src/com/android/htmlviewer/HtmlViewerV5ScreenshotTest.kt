/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.htmlviewer

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "w424dp-h933dp-xxhdpi")
class HtmlViewerV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("vibe.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/vibe-screenshots"
            return File(base, "v36-aosp-misc/htmlviewer").apply { mkdirs() }
        }

    @Test
    fun verifyNoticeCssInjectionAndCaptureScreen() {
        val sampleNotice = "<html><head><title>Open source licenses</title></head>" +
            "<body><pre>Apache License, Version 2.0</pre></body></html>"
        val injected = HTMLViewerActivity.injectVibeStylesIntoHtml(
            ByteArrayInputStream(sampleNotice.toByteArray(StandardCharsets.UTF_8))
        ).bufferedReader(StandardCharsets.UTF_8).readText()
        assertTrue(injected.contains("#000000"))
        assertTrue(injected.contains("#F4ECDB"))
        assertTrue(injected.contains("#F26B1F"))
        assertTrue(injected.contains("Apache License, Version 2.0"))

        val plainWrapped = HTMLViewerActivity.wrapPlainTextAsVibeHtml(
            ByteArrayInputStream("Copyright <2026> A & B".toByteArray(StandardCharsets.UTF_8))
        ).bufferedReader(StandardCharsets.UTF_8).readText()
        assertTrue(plainWrapped.contains("&lt;2026&gt; A &amp; B"))
        assertFalse(plainWrapped.contains("<2026>"))

        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        activity.setTheme(R.style.Theme_HTMLViewer_Vibe)
        val view = LayoutInflater.from(activity).inflate(R.layout.main, null)
        view.findViewById<TextView>(R.id.header_title).text = "Open source licenses"
        val wSpec = View.MeasureSpec.makeMeasureSpec(1272, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(2800, View.MeasureSpec.EXACTLY)
        view.measure(wSpec, hSpec)
        view.layout(0, 0, 1272, 2800)
        val bmp = Bitmap.createBitmap(1272, 2800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        view.draw(canvas)
        val dest = File(outDir, "01_html_viewer_licenses.png")
        FileOutputStream(dest).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(dest.length() > 1000L)
    }
}

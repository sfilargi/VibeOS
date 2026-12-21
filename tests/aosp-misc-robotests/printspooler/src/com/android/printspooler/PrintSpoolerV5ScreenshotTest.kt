/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.printspooler

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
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
class PrintSpoolerV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("vibe.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/vibe-screenshots"
            return File(base, "v36-aosp-misc/printspooler").apply { mkdirs() }
        }

    private fun renderAndSave(name: String, view: View) {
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
    fun capturePrintSpoolerV5Screens() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        activity.setTheme(R.style.Theme_PrintActivity)
        val inflater = LayoutInflater.from(activity)

        val printView = inflater.inflate(R.layout.print_activity, null)
        printView.findViewById<TextView>(R.id.copies_count_summary)?.text = "2"
        printView.findViewById<TextView>(R.id.paper_size_summary)?.text = "ISO A4"
        renderAndSave("01_print_activity", printView)

        val errorView = inflater.inflate(R.layout.print_error_fragment, null)
        renderAndSave("02_print_error", errorView)

        val progressView = inflater.inflate(R.layout.print_progress_fragment, null)
        renderAndSave("03_print_progress", progressView)

        activity.setTheme(R.style.Theme_SelectPrinterActivity)
        val selectView = LayoutInflater.from(activity).inflate(R.layout.select_printer_activity, null)
        selectView.findViewById<View>(R.id.empty_print_state)?.visibility = View.VISIBLE
        renderAndSave("04_select_printer_empty", selectView)
    }
}

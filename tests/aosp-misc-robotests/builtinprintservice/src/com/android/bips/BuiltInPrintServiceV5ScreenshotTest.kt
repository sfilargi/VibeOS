/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.bips

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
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
class BuiltInPrintServiceV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("rams.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/rams-screenshots"
            return File(base, "v36-aosp-misc/builtinprintservice").apply { mkdirs() }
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

    private fun wrapDialog(activity: Activity, title: String, body: View, neg: String, pos: String): View {
        val d = activity.resources.displayMetrics.density
        val root = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.vibe_dialog_bg)
            setPadding((16 * d).toInt(), (24 * d).toInt(), (16 * d).toInt(), (24 * d).toInt())
        }
        card.addView(TextView(activity).apply {
            text = title
            textSize = 22f
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((24 * d).toInt(), (8 * d).toInt(), (24 * d).toInt(), (8 * d).toInt())
        })
        card.addView(body)
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding((24 * d).toInt(), (16 * d).toInt(), (24 * d).toInt(), (8 * d).toInt())
        }
        bar.addView(Button(activity, null, 0, R.style.VibeDialogButtonSecondary).apply { text = neg })
        bar.addView(Button(activity, null, 0, R.style.VibeDialogButtonPrimary).apply { text = pos })
        card.addView(bar)
        root.addView(card, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        return root
    }

    @Test
    fun captureBipsV5Screens() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        activity.setTheme(R.style.Theme_Bips_Vibe)
        val inflater = LayoutInflater.from(activity)

        val addView = inflater.inflate(R.layout.manual_printer_add, null)
        addView.findViewById<EditText>(R.id.hostname).setText("192.168.1.42")
        renderFullScreen(
            "01_manual_printer_add",
            wrapDialog(activity, activity.getString(R.string.add_printer_by_ip), addView,
                activity.getString(android.R.string.cancel), activity.getString(R.string.add))
        )

        val info = inflater.inflate(R.layout.printer_information, null)
        info.findViewById<ImageView>(R.id.printerIcon).setImageResource(R.drawable.ic_printer)
        info.findViewById<TextView>(R.id.printerName).text = "Brother HL-L2390DW"
        info.findViewById<View>(R.id.progressBarPrinterStatus).visibility = View.GONE
        info.findViewById<TextView>(R.id.printerStatus).text = "Ready"
        info.findViewById<TextView>(R.id.mediaReady).text = "ISO A4 · Plain paper"
        val host = FrameLayout(activity)
        host.setBackgroundColor(Color.BLACK)
        host.addView(info, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        renderFullScreen("02_printer_information", host)
    }
}

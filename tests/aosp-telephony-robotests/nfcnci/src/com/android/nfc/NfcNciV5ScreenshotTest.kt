/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.nfc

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
class NfcNciV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("rams.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/rams-screenshots"
            return File(base, "v36-aosp-telephony/nfcnci").apply { mkdirs() }
        }

    @Test
    fun captureNfcTapAgainAndChooser() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.TapAgainDayNight)
        val root = LayoutInflater.from(activity).inflate(R.layout.tapagain, null)
        root.setBackgroundColor(Color.BLACK)

        val wSpec = View.MeasureSpec.makeMeasureSpec(1272, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(2800, View.MeasureSpec.EXACTLY)
        root.measure(wSpec, hSpec)
        root.layout(0, 0, 1272, 2800)
        val bmp = Bitmap.createBitmap(1272, 2800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        root.draw(canvas)
        val dest = File(outDir, "01_nfc_tap_again.png")
        FileOutputStream(dest).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(dest.length() > 1000L)

        // Also capture the card emulation chooser item inside dark sheet
        val sheetAct = Robolectric.buildActivity(Activity::class.java).setup().get()
        sheetAct.setTheme(R.style.BottomSheetDialogStyle)
        val sheet = LinearLayout(sheetAct).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.nfc_background_outline)
            val d = sheetAct.resources.displayMetrics.density
            setPadding((16 * d).toInt(), (32 * d).toInt(), (16 * d).toInt(), (32 * d).toInt())
        }
        sheet.addView(TextView(sheetAct).apply {
            text = "Complete action using"
            textSize = 22f
            setTextColor(0xFFF4ECDB.toInt())
            gravity = android.view.Gravity.CENTER_HORIZONTAL
        })
        listOf("Transit Card", "Office Access").forEach { label ->
            val item = LayoutInflater.from(sheetAct).inflate(R.layout.cardemu_item, sheet, false)
            item.findViewById<TextView>(R.id.applabel).text = label
            sheet.addView(item)
        }
        sheet.measure(wSpec, hSpec)
        sheet.layout(0, 0, 1272, 2800)
        val bmp2 = Bitmap.createBitmap(1272, 2800, Bitmap.Config.ARGB_8888)
        val c2 = Canvas(bmp2)
        c2.drawColor(Color.BLACK)
        sheet.draw(c2)
        val dest2 = File(outDir, "02_nfc_app_chooser.png")
        FileOutputStream(dest2).use { bmp2.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(dest2.length() > 1000L)
    }
}

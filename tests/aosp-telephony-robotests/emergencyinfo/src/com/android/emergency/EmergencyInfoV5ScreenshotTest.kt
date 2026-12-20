/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.emergency

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class EmergencyInfoV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("rams.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/rams-screenshots"
            return File(base, "v36-aosp-telephony/emergencyinfo").apply { mkdirs() }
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
    fun captureEmergencyInfoAndSosAction() {
        // 1. View Emergency Info screen
        val viewAct = Robolectric.buildActivity(Activity::class.java).setup().get()
        viewAct.setTheme(R.style.AppThemeEmergency)
        assertEquals(0xFF000000.toInt(), viewAct.getColor(R.color.emergency_primary))
        assertEquals(0xFFF26B1F.toInt(), viewAct.getColor(R.color.emergency_accent))
        assertEquals(0xFFF4ECDB.toInt(), viewAct.getColor(R.color.emergency_owner_text_color))

        val viewRoot = LayoutInflater.from(viewAct)
            .inflate(R.layout.view_activity_layout, null)
        viewRoot.setBackgroundColor(Color.BLACK)
        viewRoot.findViewById<TextView>(R.id.personal_card_large).text = "Alex Rivera"
        viewRoot.findViewById<ImageView>(R.id.personal_card_icon)
            .setImageResource(R.drawable.ic_account_circle_filled_24dp)
        renderAndSave("01_view_emergency_info", viewRoot)

        // 2. Emergency SOS countdown / cancel slider screen
        val sosAct = Robolectric.buildActivity(Activity::class.java).setup().get()
        sosAct.setTheme(R.style.AppThemeEmergencyAction)
        val sosRoot = LayoutInflater.from(sosAct)
            .inflate(R.layout.emergency_action_fragment, null)
        sosRoot.findViewById<TextView>(R.id.subtitle)?.text =
            "Preparing a call to 112"
        assertNotNull(sosRoot.findViewById(R.id.btn_cancel))
        renderAndSave("02_emergency_sos_action", sosRoot)
    }
}

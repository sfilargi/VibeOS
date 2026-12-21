/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.simappdialog

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.Button
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class SimAppDialogV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("vibe.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/vibe-screenshots"
            return File(base, "v36-aosp-telephony/simappdialog").apply { mkdirs() }
        }

    @Test
    fun captureAndVerifySimAppDialog() {
        val intent = Intent().putExtra(
            InstallCarrierAppActivity.BUNDLE_KEY_CARRIER_NAME,
            "Carrier Connect"
        )
        val controller = Robolectric.buildActivity(InstallCarrierAppActivity::class.java, intent).setup()
        val activity = controller.get()
        val root = activity.findViewById<View>(R.id.setup_wizard_layout)

        val wSpec = View.MeasureSpec.makeMeasureSpec(1272, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(2800, View.MeasureSpec.EXACTLY)
        root.measure(wSpec, hSpec)
        root.layout(0, 0, 1272, 2800)
        val bmp = Bitmap.createBitmap(1272, 2800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        root.draw(canvas)
        val dest = File(outDir, "01_sim_app_dialog.png")
        FileOutputStream(dest).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(dest.length() > 1000L)

        // Verify defer behavior
        activity.findViewById<Button>(R.id.skip_button).performClick()
        assertEquals(InstallCarrierAppActivity.DEFER_RESULT, Shadows.shadowOf(activity).resultCode)
        assertTrue(activity.isFinishing)

        // Verify download behavior
        val dlActivity = Robolectric.buildActivity(InstallCarrierAppActivity::class.java, intent)
            .setup().get()
        dlActivity.findViewById<Button>(R.id.download_button).performClick()
        assertEquals(InstallCarrierAppActivity.DOWNLOAD_RESULT, Shadows.shadowOf(dlActivity).resultCode)
        assertTrue(dlActivity.isFinishing)
    }
}

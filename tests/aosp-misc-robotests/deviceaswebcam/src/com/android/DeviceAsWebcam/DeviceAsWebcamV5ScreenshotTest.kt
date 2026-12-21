/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.DeviceAsWebcam

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import com.android.deviceaswebcam.DeviceAsWebcamReceiver
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@Implements(DeviceAsWebcamReceiver::class)
class ShadowDeviceAsWebcamReceiver {
    companion object {
        @JvmStatic
        @Implementation
        fun __staticInitializer__() {
            // Skip native libjni_deviceAsWebcam load during host Robolectric UI rendering.
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [37],
    qualifiers = "w424dp-h933dp-xxhdpi",
    shadows = [ShadowDeviceAsWebcamReceiver::class],
)
class DeviceAsWebcamV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("vibe.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/vibe-screenshots"
            return File(base, "v36-aosp-misc/deviceaswebcam").apply { mkdirs() }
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
    fun captureDeviceAsWebcamV5Screens() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        activity.setTheme(R.style.ActivityTheme)
        val inflater = LayoutInflater.from(activity)

        val preview = inflater.inflate(R.layout.preview_layout, null)
        renderAndSave("01_webcam_preview", preview)

        val picker = inflater.inflate(R.layout.camera_picker_dialog, null)
        val container = picker.findViewById<FrameLayout>(R.id.selector_container_view)
        container.removeAllViews()
        val list = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        val header = inflater.inflate(R.layout.list_item_header, list, false)
        header.findViewById<TextView>(R.id.text_view).text = "Back camera"
        list.addView(header)
        for ((name, checked) in listOf("Wide (1x)" to true, "Ultrawide (0.6x)" to false)) {
            val item = inflater.inflate(R.layout.list_item_camera, list, false)
            item.findViewById<TextView>(R.id.text_view).text = name
            item.findViewById<RadioButton>(R.id.radio_button).isChecked = checked
            list.addView(item)
        }
        container.addView(list)
        renderAndSave("02_camera_picker", picker)
    }
}

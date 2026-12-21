/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.bluetooth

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
class BluetoothV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("vibe.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/vibe-screenshots"
            return File(base, "v36-aosp-telephony/bluetooth").apply { mkdirs() }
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
    fun captureBluetoothOppDialogAndHistory() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.dialog)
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
            text = "Incoming file"
            textSize = 22f
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((20 * d).toInt(), (8 * d).toInt(), (20 * d).toInt(), (8 * d).toInt())
        })
        val incoming = inflater.inflate(R.layout.incoming_dialog, card, false)
        incoming.findViewById<TextView>(R.id.from_content).text = "Workstation"
        incoming.findViewById<TextView>(R.id.filename_content).text = "photo_2026.jpg"
        incoming.findViewById<TextView>(R.id.size_content).text = "4.2 MB"
        card.addView(incoming)
        frame.addView(card, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ))
        renderAndSave("01_bt_incoming_file_dialog", frame)

        val histAct = Robolectric.buildActivity(Activity::class.java).setup().get()
        histAct.setTheme(R.style.BluetoothTransferHistoryTheme)
        val histRoot = LinearLayout(histAct).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(0, (56 * d).toInt(), 0, 0)
        }
        histRoot.addView(TextView(histAct).apply {
            text = "Bluetooth received"
            textSize = 28f
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((24 * d).toInt(), (12 * d).toInt(), (24 * d).toInt(), (20 * d).toInt())
        })
        val item = LayoutInflater.from(histAct)
            .inflate(R.layout.bluetooth_transfer_item, histRoot, false)
        item.findViewById<TextView>(R.id.transfer_title).text = "photo_2026.jpg"
        item.findViewById<TextView>(R.id.targetdevice).text = "Workstation"
        item.findViewById<TextView>(R.id.complete_text).apply {
            visibility = View.VISIBLE
            text = "4.2 MB"
        }
        histRoot.addView(item)
        renderAndSave("02_bt_transfer_history", histRoot)
    }
}

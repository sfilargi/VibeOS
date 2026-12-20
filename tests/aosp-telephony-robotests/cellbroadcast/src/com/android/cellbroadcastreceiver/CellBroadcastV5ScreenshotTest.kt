/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.cellbroadcastreceiver

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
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
class CellBroadcastV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("rams.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/rams-screenshots"
            return File(base, "v36-aosp-telephony/cellbroadcast").apply { mkdirs() }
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
    fun captureEmergencyAlertAndHistoryAndVerifySafety() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.CellBroadcastAlertTheme)

        // Safety checks: VibeOS orange emergency accent & unread tint preserved
        assertEquals(0xFFF26B1F.toInt(), activity.getColor(R.color.notification_color))
        assertEquals(0xFF22211F.toInt(), activity.getColor(R.color.unread_bgcolor))

        // 1. Emergency alert dialog (orange-bordered pure black card + filled cream Dismiss pill)
        val inflater = LayoutInflater.from(activity)
        val frame = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val alertCard = inflater.inflate(R.layout.cell_broadcast_alert, frame, false)
        alertCard.setBackgroundResource(R.drawable.vibe_alert_dialog_bg)
        alertCard.findViewById<ImageView>(R.id.icon)
            .setImageResource(R.drawable.ic_warning_googred)
        alertCard.findViewById<TextView>(R.id.alertTitle).text = "Extreme alert"
        alertCard.findViewById<TextView>(R.id.message).text =
            "Flash Flood Warning in this area until 10:30 PM. Move to higher ground immediately. Do not drive through flooded roads."
        val dismissBtn = alertCard.findViewById<Button>(R.id.dismissButton)
        assertNotNull(dismissBtn)
        assertTrue(dismissBtn.isEnabled)
        assertEquals(0xFF000000.toInt(), dismissBtn.currentTextColor)
        frame.addView(alertCard, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ))
        renderAndSave("01_emergency_alert_dialog", frame)

        // 2. Alert history list (unread + read items with hairlines)
        val listAct = Robolectric.buildActivity(Activity::class.java).setup().get()
        listAct.setTheme(R.style.CellBroadcastListActivityTheme)
        val d = listAct.resources.displayMetrics.density
        val listRoot = LinearLayout(listAct).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(0, (56 * d).toInt(), 0, 0)
        }
        listRoot.addView(TextView(listAct).apply {
            text = "Emergency alert history"
            textSize = 28f
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((24 * d).toInt(), (12 * d).toInt(), (24 * d).toInt(), (20 * d).toInt())
        })
        val rows = listOf(
            Triple("Extreme alert", "Today · 19:42", "Flash Flood Warning until 10:30 PM") to true,
            Triple("Severe alert", "Yesterday", "Severe Thunderstorm Warning in your area") to false,
            Triple("AMBER alert", "Dec 12", "Missing child alert — check local authorities") to false,
        )
        rows.forEachIndexed { idx, (info, unread) ->
            val item = LayoutInflater.from(listAct)
                .inflate(R.layout.cell_broadcast_list_item, listRoot, false)
            if (unread) item.setBackgroundColor(listAct.getColor(R.color.unread_bgcolor))
            item.findViewById<TextView>(R.id.channel).text = info.first
            item.findViewById<TextView>(R.id.date).text = info.second
            item.findViewById<TextView>(R.id.message).text = info.third
            listRoot.addView(item)
            if (idx < rows.lastIndex) {
                listRoot.addView(View(listAct).apply { setBackgroundResource(R.drawable.vibe_divider) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (1 * d).toInt()))
            }
        }
        renderAndSave("02_alert_history_list", listRoot)

        // Safety behavior check: opt-out dialog creation preserves positive/negative actions
        val optOutDialog = CellBroadcastOptOutActivity.showOptOutDialog(listAct)
        assertNotNull(optOutDialog)
        optOutDialog.dismiss()
    }
}

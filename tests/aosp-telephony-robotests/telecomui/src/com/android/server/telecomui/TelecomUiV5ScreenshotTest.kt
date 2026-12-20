/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.server.telecomui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class TelecomUiV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("rams.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/rams-screenshots"
            return File(base, "v36-aosp-telephony/telecomui").apply { mkdirs() }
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
    fun captureCallForwardingAndBlockedNumbers() {
        val appCtx = ApplicationProvider.getApplicationContext<Context>()
        val themed = ContextThemeWrapper(appCtx, R.style.Theme_Telecom_BlockedNumbers)
        assertEquals(0xFF000000.toInt(), themed.getColor(R.color.background_color))
        assertEquals(0xFFF4ECDB.toInt(), themed.getColor(R.color.blocked_numbers_primary_text_color))

        val dialogCtx = ContextThemeWrapper(appCtx, R.style.Theme_Telecom_VibeAlertDialog)
        val inflater = LayoutInflater.from(dialogCtx)
        val frame = FrameLayout(dialogCtx).apply { setBackgroundColor(Color.BLACK) }
        val card = FrameLayout(dialogCtx).apply {
            setBackgroundResource(R.drawable.vibe_dialog_bg)
            val d = dialogCtx.resources.displayMetrics.density
            val p = (24 * d).toInt()
            setPadding(p, p, p, p)
        }
        val dialogContent = inflater.inflate(R.layout.call_forwarding_confirmation_dialog, card, false)
        card.addView(dialogContent)
        frame.addView(card, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ))
        renderAndSave("01_call_forwarding_dialog", frame)
    }
}

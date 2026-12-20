/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.companiondevicemanager

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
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
class CompanionDeviceManagerV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("rams.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/rams-screenshots"
            return File(base, "v36-aosp-permissions/companiondevicemanager").apply { mkdirs() }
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
    fun captureCompanionDeviceManagerV5Screens() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        activity.setTheme(R.style.ChooserActivity)
        val inflater = LayoutInflater.from(activity)

        // 1. Device association confirmation
        val assocRoot = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val assoc = inflater.inflate(R.layout.activity_confirmation, assocRoot, false)
        assoc.findViewById<ImageView>(R.id.profile_icon).setImageResource(R.drawable.ic_watch)
        assoc.findViewById<TextView>(R.id.title).text = "Allow Gadgetbridge to manage Pebble Time?"
        assoc.findViewById<TextView>(R.id.summary).apply {
            visibility = View.VISIBLE
            text = "Gadgetbridge will be able to connect and sync notifications with your watch."
        }
        assocRoot.addView(
            assoc,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        renderAndSave("01_cdm_association", assocRoot)

        // 2. Trust pairing responder PIN
        val pinRoot = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val pin = inflater.inflate(R.layout.activity_trust_pairing_responder, pinRoot, false)
        pin.findViewById<TextView>(R.id.title).text = "Confirm pairing code"
        pin.findViewById<TextView>(R.id.pin_code).text = "482 917"
        pinRoot.addView(
            pin,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        renderAndSave("02_cdm_trust_pairing_pin", pinRoot)
    }
}

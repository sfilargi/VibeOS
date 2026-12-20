/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.captiveportallogin

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class CaptivePortalLoginV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("rams.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/rams-screenshots"
            return File(base, "v36-aosp-telephony/captiveportallogin").apply { mkdirs() }
        }

    @Test
    fun captureCaptivePortalChromeAndSslWarning() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.AppTheme)
        assertEquals(0xFF000000.toInt(), activity.getColor(R.color.app_icon_background_color))
        val d = activity.resources.displayMetrics.density
        val inflater = LayoutInflater.from(activity)

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(0, (48 * d).toInt(), 0, 0)
        }
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((24 * d).toInt(), (12 * d).toInt(), (24 * d).toInt(), (12 * d).toInt())
        }
        header.addView(TextView(activity).apply {
            text = "Sign in to Café Wi-Fi"
            textSize = 20f
            setTextColor(0xFFF4ECDB.toInt())
        })
        header.addView(TextView(activity).apply {
            text = "portal.cafe-wifi.local"
            textSize = 13f
            setTextColor(0xB3F4ECDB.toInt())
        })
        root.addView(header)

        val main = inflater.inflate(R.layout.activity_captive_portal_login, root, false)
        main.findViewById<ProgressBar>(R.id.progress_bar).progress = 65
        root.addView(main, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        val sslCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.vibe_dialog_bg)
            val p = (16 * d).toInt()
            setPadding(p, p, p, p)
        }
        val sslView = inflater.inflate(R.layout.ssl_warning, sslCard, false)
        sslView.findViewById<TextView>(R.id.ssl_error_type).text = "SSL_UNTRUSTED"
        sslView.findViewById<TextView>(R.id.title).text = "Café Wi-Fi Sign-in"
        sslView.findViewById<TextView>(R.id.address).text = "https://portal.cafe-wifi.local/login"
        sslView.findViewById<TextView>(R.id.ssl_error_msg).text =
            "This certificate is not from a trusted authority."
        sslCard.addView(sslView)
        root.addView(sslCard)

        val bottomBar = inflater.inflate(R.layout.custom_tab_bottom_toolbar, root, false)
        bottomBar.findViewById<TextView>(R.id.bottom_toolbar_text).text =
            "Use this network as is"
        root.addView(bottomBar)

        val wSpec = View.MeasureSpec.makeMeasureSpec(1272, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(2800, View.MeasureSpec.EXACTLY)
        root.measure(wSpec, hSpec)
        root.layout(0, 0, 1272, 2800)
        val bmp = Bitmap.createBitmap(1272, 2800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        root.draw(canvas)
        val dest = File(outDir, "01_captive_portal_chrome.png")
        FileOutputStream(dest).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(dest.length() > 1000L)
    }
}

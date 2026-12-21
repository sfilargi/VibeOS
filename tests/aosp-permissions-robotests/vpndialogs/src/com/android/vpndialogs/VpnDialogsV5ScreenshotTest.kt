/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.vpndialogs

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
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
@Config(sdk = [37], qualifiers = "w424dp-h933dp-xxhdpi")
class VpnDialogsV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("vibe.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/vibe-screenshots"
            return File(base, "v36-aosp-permissions/vpndialogs").apply { mkdirs() }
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

    private fun wrap(activity: Activity, title: String, body: View, neg: String, pos: String): View {
        val density = activity.resources.displayMetrics.density
        val root = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.vibe_dialog_bg)
            setPadding((16 * density).toInt(), (24 * density).toInt(), (16 * density).toInt(), (24 * density).toInt())
        }
        card.addView(TextView(activity).apply {
            text = title
            textSize = 22f
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((24 * density).toInt(), (8 * density).toInt(), (24 * density).toInt(), (8 * density).toInt())
        })
        card.addView(body)
        val btnBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding((24 * density).toInt(), (16 * density).toInt(), (24 * density).toInt(), (8 * density).toInt())
        }
        btnBar.addView(Button(activity, null, 0, R.style.VibeDialogButtonSecondary).apply { text = neg })
        btnBar.addView(Button(activity, null, 0, R.style.VibeDialogButtonPrimary).apply { text = pos })
        card.addView(btnBar)
        root.addView(
            card,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        return root
    }

    @Test
    fun captureVpnDialogsV5Screens() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        activity.setTheme(R.style.Theme_VpnDialogs_Vibe)
        val inflater = LayoutInflater.from(activity)

        val confirmView = inflater.inflate(R.layout.confirm, null)
        confirmView.findViewById<TextView>(R.id.warning).text =
            "WireGuard wants to set up a VPN connection that allows it to monitor network traffic. Only accept if you trust the source."
        renderAndSave("01_vpn_confirm", wrap(activity, "Connection request", confirmView, "Cancel", "OK"))

        val manageView = inflater.inflate(R.layout.manage, null)
        manageView.findViewById<TextView>(R.id.session).text = "Home WireGuard"
        manageView.findViewById<TextView>(R.id.duration).text = "01:42:18"
        manageView.findViewById<View>(R.id.data_transmitted_row).visibility = View.VISIBLE
        manageView.findViewById<TextView>(R.id.data_transmitted).text = "14.2 MB / 12,410 packets"
        manageView.findViewById<View>(R.id.data_received_row).visibility = View.VISIBLE
        manageView.findViewById<TextView>(R.id.data_received).text = "84.6 MB / 68,205 packets"
        renderAndSave("02_vpn_manage", wrap(activity, "VPN is connected", manageView, "Disconnect", "OK"))
    }
}

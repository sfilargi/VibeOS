/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.keychain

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
import android.widget.RadioButton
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
class KeyChainV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("rams.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/rams-screenshots"
            return File(base, "v36-aosp-permissions/keychain").apply { mkdirs() }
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
    fun captureKeyChainV5Screen() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        activity.setTheme(R.style.VibeAlertDialogTheme)
        val inflater = LayoutInflater.from(activity)
        val density = activity.resources.displayMetrics.density

        val root = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.vibe_dialog_bg)
            setPadding((16 * density).toInt(), (24 * density).toInt(), (16 * density).toInt(), (24 * density).toInt())
        }
        card.addView(TextView(activity).apply {
            text = "Choose certificate"
            textSize = 22f
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((24 * density).toInt(), (8 * density).toInt(), (24 * density).toInt(), (10 * density).toInt())
        })
        val header = inflater.inflate(R.layout.cert_chooser_header, card, false) as TextView
        header.text = "Browser has requested a certificate for vpn.example.org."
        card.addView(header)

        listOf(
            Triple("Work VPN client", "CN=alex@example.org, O=Example", true),
            Triple("Personal TLS", "CN=alex.personal, O=Home", false),
        ).forEachIndexed { i, (alias, subj, checked) ->
            val row = inflater.inflate(R.layout.cert_item, card, false)
            row.findViewById<RadioButton>(R.id.cert_item_selected).isChecked = checked
            row.findViewById<TextView>(R.id.cert_item_alias).text = alias
            row.findViewById<TextView>(R.id.cert_item_subject).text = subj
            card.addView(row)
            if (i == 0) {
                card.addView(
                    View(activity).apply { setBackgroundResource(R.drawable.vibe_divider) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (1 * density).toInt())
                )
            }
        }
        val btnBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding((24 * density).toInt(), (20 * density).toInt(), (24 * density).toInt(), (8 * density).toInt())
        }
        btnBar.addView(Button(activity, null, 0, R.style.VibeDialogButtonSecondary).apply { text = "Deny" })
        btnBar.addView(Button(activity, null, 0, R.style.VibeDialogButtonPrimary).apply { text = "Select" })
        card.addView(btnBar)
        root.addView(
            card,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        renderAndSave("01_keychain_cert_chooser", root)
    }
}

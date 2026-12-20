/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.stk

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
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
class StkV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("rams.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/rams-screenshots"
            return File(base, "v36-aosp-telephony/stk").apply { mkdirs() }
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
    fun captureStkMenuAndInput() {
        val menuAct = Robolectric.buildActivity(Activity::class.java).setup().get()
        menuAct.setTheme(R.style.StkTheme)
        val d = menuAct.resources.displayMetrics.density
        val inflater = LayoutInflater.from(menuAct)

        val menuRoot = LinearLayout(menuAct).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(0, (56 * d).toInt(), 0, 0)
        }
        menuRoot.addView(TextView(menuAct).apply {
            text = "SIM Toolkit"
            textSize = 28f
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((24 * d).toInt(), (12 * d).toInt(), (24 * d).toInt(), (20 * d).toInt())
        })
        listOf("Account balance", "Roaming profile", "SIM services", "Customer support").forEachIndexed { idx, label ->
            val row = inflater.inflate(R.layout.stk_menu_item, menuRoot, false)
            row.findViewById<View>(R.id.icon).visibility = View.GONE
            row.findViewById<TextView>(R.id.text).text = label
            menuRoot.addView(row)
            if (idx < 3) {
                menuRoot.addView(View(menuAct).apply { setBackgroundResource(R.drawable.vibe_divider) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (1 * d).toInt()))
            }
        }
        renderAndSave("01_stk_menu", menuRoot)

        val inputAct = Robolectric.buildActivity(Activity::class.java).setup().get()
        inputAct.setTheme(R.style.StkInputTheme)
        val inputRoot = LayoutInflater.from(inputAct).inflate(R.layout.stk_input, null)
        inputRoot.findViewById<TextView>(R.id.prompt).apply {
            visibility = View.VISIBLE
            text = "Enter your 4-digit SIM service PIN"
        }
        inputRoot.findViewById<EditText>(R.id.in_text).setText("4821")
        renderAndSave("02_stk_input", inputRoot)
    }
}

/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.musicfx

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
import android.widget.SeekBar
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
class MusicFXV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("vibe.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/vibe-screenshots"
            return File(base, "v36-aosp-misc/musicfx").apply { mkdirs() }
        }

    private fun renderFullScreen(name: String, view: View) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1272, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2800, View.MeasureSpec.EXACTLY)
        )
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
    fun captureMusicFxV5Screens() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        activity.setTheme(R.style.Theme_MusicFX_Vibe)
        val inflater = LayoutInflater.from(activity)

        val view = inflater.inflate(R.layout.music_main, null)
        view.findViewById<TextView>(R.id.maxLevelText).text = "+15 dB"
        view.findViewById<TextView>(R.id.centerLevelText).text = "0 dB"
        view.findViewById<TextView>(R.id.minLevelText).text = "-15 dB"
        val labels = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")
        val ids = listOf(
            R.id.EQBand0TextView to R.id.EQBand0SeekBar,
            R.id.EQBand1TextView to R.id.EQBand1SeekBar,
            R.id.EQBand2TextView to R.id.EQBand2SeekBar,
            R.id.EQBand3TextView to R.id.EQBand3SeekBar,
            R.id.EQBand4TextView to R.id.EQBand4SeekBar,
        )
        for (i in 5 until 32) {
            val tvId = activity.resources.getIdentifier("EQBand${i}TextView", "id", activity.packageName)
            if (tvId != 0) {
                (view.findViewById<View>(tvId)?.parent as? View)?.visibility = View.GONE
            }
        }
        val levels = listOf(65, 55, 50, 60, 72)
        ids.forEachIndexed { idx, (tvId, sbId) ->
            view.findViewById<TextView>(tvId).apply {
                text = labels[idx]
                setTextColor(0xB3F4ECDB.toInt())
            }
            view.findViewById<SeekBar>(sbId).apply {
                max = 100
                progress = levels[idx]
            }
        }
        view.findViewById<SeekBar>(R.id.bBStrengthSeekBar).apply { max = 100; progress = 60 }
        view.findViewById<SeekBar>(R.id.vIStrengthSeekBar).apply { max = 100; progress = 40 }
        renderFullScreen("01_equalizer_main", view)

        val d = activity.resources.displayMetrics.density
        val root = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.vibe_dialog_bg)
            setPadding((16 * d).toInt(), (24 * d).toInt(), (16 * d).toInt(), (24 * d).toInt())
        }
        card.addView(TextView(activity).apply {
            text = activity.getString(R.string.picker_title)
            textSize = 22f
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((24 * d).toInt(), (8 * d).toInt(), (24 * d).toInt(), (12 * d).toInt())
        })
        card.addView(TextView(activity).apply {
            text = "MusicFX"
            textSize = 17f
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((24 * d).toInt(), (12 * d).toInt(), (24 * d).toInt(), (16 * d).toInt())
        })
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding((24 * d).toInt(), (12 * d).toInt(), (24 * d).toInt(), (8 * d).toInt())
        }
        bar.addView(Button(activity, null, 0, R.style.VibeDialogButtonSecondary).apply {
            text = activity.getString(android.R.string.cancel)
        })
        bar.addView(Button(activity, null, 0, R.style.VibeDialogButtonPrimary).apply {
            text = activity.getString(android.R.string.ok)
        })
        card.addView(bar)
        root.addView(card, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        renderFullScreen("02_picker_dialog", root)
    }
}

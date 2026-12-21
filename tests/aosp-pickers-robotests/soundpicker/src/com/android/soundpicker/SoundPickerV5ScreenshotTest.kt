/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.soundpicker

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.CheckedTextView
import android.widget.FrameLayout
import android.widget.LinearLayout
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
class SoundPickerV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("vibe.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/vibe-screenshots"
            return File(base, "v36-aosp-pickers/soundpicker").apply { mkdirs() }
        }

    private fun renderAndSave(name: String, view: View): Bitmap {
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
        return bmp
    }

    @Test
    fun captureSoundPickerAndOpenWithV5Screens() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.PickerDialogTheme)
        val inflater = LayoutInflater.from(activity)
        val density = activity.resources.displayMetrics.density

        // 1. SoundPicker v5 dialog with custom cream/orange radio rows, hairlines, Add ringtone, pills
        val root = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.soundpicker_dialog_bg)
            setPadding(0, (24 * density).toInt(), 0, (24 * density).toInt())
        }
        val title = TextView(activity).apply {
            text = "Phone ringtone"
            textSize = 24f
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((24 * density).toInt(), (12 * density).toInt(), (24 * density).toInt(), (16 * density).toInt())
        }
        card.addView(title)

        val entries = listOf(
            "Default ringtone" to false,
            "None" to false,
            "Chime" to true,
            "Pulse" to false,
            "Morning bell" to false,
        )
        entries.forEachIndexed { idx, (label, checked) ->
            val row = inflater.inflate(R.layout.soundpicker_static_item, card, false) as CheckedTextView
            row.text = label
            row.isChecked = checked
            card.addView(row)
            if (idx < entries.lastIndex) {
                val div = View(activity).apply {
                    setBackgroundResource(R.drawable.soundpicker_divider)
                }
                card.addView(div, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (1 * density).toInt()))
            }
        }
        val addRow = inflater.inflate(R.layout.add_new_sound_item, card, false)
        addRow.findViewById<TextView>(R.id.add_new_sound_text).text = "Add ringtone"
        card.addView(addRow)

        val btnBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding((24 * density).toInt(), (20 * density).toInt(), (24 * density).toInt(), (8 * density).toInt())
        }
        val cancelBtn = Button(activity).apply {
            text = "Cancel"
            isAllCaps = false
            setBackgroundResource(R.drawable.soundpicker_btn_outlined)
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((20 * density).toInt(), (10 * density).toInt(), (20 * density).toInt(), (10 * density).toInt())
        }
        val okBtn = Button(activity).apply {
            text = "OK"
            isAllCaps = false
            setBackgroundResource(R.drawable.soundpicker_btn_filled)
            setTextColor(0xFF000000.toInt())
            setPadding((24 * density).toInt(), (10 * density).toInt(), (24 * density).toInt(), (10 * density).toInt())
        }
        btnBar.addView(cancelBtn)
        val okLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { marginStart = (12 * density).toInt() }
        btnBar.addView(okBtn, okLp)
        card.addView(btnBar)

        root.addView(
            card,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        val bmp = renderAndSave("01_soundpicker_dialog", root)
        assertEquals(Color.BLACK, bmp.getPixel(4, 4))

        // 2. Framework "Open with" ResolverActivity bottom sheet (resolver_list + resolve_list_item + pills)
        val resolverRoot = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val resolverSheet = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding((24 * density).toInt(), (28 * density).toInt(), (24 * density).toInt(), (40 * density).toInt())
        }
        val rTitle = TextView(activity).apply {
            text = "Open with"
            textSize = 24f
            setTextColor(0xFFF4ECDB.toInt())
            setPadding(0, 0, 0, (16 * density).toInt())
        }
        resolverSheet.addView(rTitle)
        val resolveItemId = activity.resources.getIdentifier("resolve_list_item", "layout", "android")
        listOf("Browser", "Files", "Notes").forEach { appName ->
            val item = inflater.inflate(resolveItemId, resolverSheet, false)
            item.findViewById<TextView>(android.R.id.text1)?.apply {
                text = appName
                setTextColor(0xFFF4ECDB.toInt())
            }
            resolverSheet.addView(item)
        }
        val rButtons = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, (24 * density).toInt(), 0, 0)
        }
        // Note: Robolectric's android-all-16.jar ships stock Android 16 framework-res rather than
        // our rebuilt Android 17 framework-res.apk, so apply our identical v5 pill drawables here.
        val onceBtn = Button(activity).apply {
            text = "Just once"
            isAllCaps = false
            setBackgroundResource(R.drawable.soundpicker_btn_outlined)
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((20 * density).toInt(), (10 * density).toInt(), (20 * density).toInt(), (10 * density).toInt())
        }
        val alwaysBtn = Button(activity).apply {
            text = "Always"
            isAllCaps = false
            setBackgroundResource(R.drawable.soundpicker_btn_filled)
            setTextColor(0xFF000000.toInt())
            setPadding((20 * density).toInt(), (10 * density).toInt(), (20 * density).toInt(), (10 * density).toInt())
        }
        rButtons.addView(onceBtn)
        val alwaysLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { marginStart = (10 * density).toInt() }
        rButtons.addView(alwaysBtn, alwaysLp)
        resolverSheet.addView(rButtons)
        resolverRoot.addView(
            resolverSheet,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )
        val bmp2 = renderAndSave("02_open_with_resolver", resolverRoot)
        assertEquals(Color.BLACK, bmp2.getPixel(4, 4))
    }
}

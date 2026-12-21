/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.documentsui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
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
class DocumentsUIV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("vibe.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/vibe-screenshots"
            return File(base, "v36-aosp-pickers/documentsui").apply { mkdirs() }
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
    fun captureDocumentsUIV5Screens() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        activity.setTheme(R.style.DocumentsThemeM3)
        activity.theme.applyStyle(R.style.DocumentsDefaultThemeM3, true)
        val inflater = LayoutInflater.from(activity)
        val density = activity.resources.displayMetrics.density

        // 1. SAF Open / Pick Document screen (search pill + file list + bottom pick bar)
        val pickRoot = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val col = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * density).toInt(), (48 * density).toInt(), (16 * density).toInt(), (100 * density).toInt())
        }
        val title = TextView(activity).apply {
            text = "Downloads"
            textSize = 28f
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt(), (16 * density).toInt())
        }
        col.addView(title)

        val searchBar = inflater.inflate(R.layout.docked_search_bar, col, false)
        col.addView(searchBar)

        val files = listOf(
            Triple("trip-itinerary.pdf", "412 KB", "Today"),
            Triple("receipt-december.png", "1.4 MB", "Yesterday"),
            Triple("contacts-backup.vcf", "64 KB", "Dec 14"),
            Triple("podcast-notes.txt", "12 KB", "Dec 10"),
        )
        for ((name, size, date) in files) {
            val row = inflater.inflate(R.layout.item_doc_list_m3, col, false)
            row.findViewById<TextView>(android.R.id.title)?.text = name
            row.findViewById<TextView>(R.id.size)?.text = size
            row.findViewById<TextView>(R.id.date)?.text = date
            col.addView(row)
        }
        pickRoot.addView(col)

        val saveBar = inflater.inflate(R.layout.fragment_save_m3, pickRoot, false)
        pickRoot.addView(
            saveBar,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )
        val bmp1 = renderAndSave("01_documentsui_picker_save", pickRoot)
        assertEquals(Color.BLACK, bmp1.getPixel(4, 4))

        // 2. SAF Open Document Tree + Create Directory dialog input
        val treeRoot = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val treeCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((24 * density).toInt(), (64 * density).toInt(), (24 * density).toInt(), (100 * density).toInt())
        }
        val dialogTitle = TextView(activity).apply {
            text = "New folder"
            textSize = 24f
            setTextColor(0xFFF4ECDB.toInt())
            setPadding(0, 0, 0, (16 * density).toInt())
        }
        treeCol.addView(dialogTitle)
        val nameInput = inflater.inflate(R.layout.dialog_file_name_m3, treeCol, false)
        treeCol.addView(nameInput)
        treeRoot.addView(treeCol)

        val pickDirBar = inflater.inflate(R.layout.fragment_pick_directory_m3, treeRoot, false)
        pickDirBar.findViewById<TextView>(android.R.id.button1)?.text = "Use this folder"
        treeRoot.addView(
            pickDirBar,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )
        val bmp2 = renderAndSave("02_documentsui_tree_and_new_folder", treeRoot)
        assertEquals(Color.BLACK, bmp2.getPixel(4, 4))
    }
}

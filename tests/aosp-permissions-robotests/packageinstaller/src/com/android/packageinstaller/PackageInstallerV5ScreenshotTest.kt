/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.packageinstaller

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.graphics.drawable.GradientDrawable
import android.widget.CheckBox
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
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class PackageInstallerV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("rams.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/rams-screenshots"
            return File(base, "v36-aosp-permissions/packageinstaller").apply { mkdirs() }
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

    private fun wrapCard(activity: Activity, title: String, body: View, negLabel: String, posLabel: String): View {
        val density = activity.resources.displayMetrics.density
        val root = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.vibe_dialog_bg)
            setPadding((24 * density).toInt(), (24 * density).toInt(), (24 * density).toInt(), (24 * density).toInt())
        }
        val titleTv = TextView(activity).apply {
            text = title
            setTextAppearance(R.style.TextAppearance_PackageInstaller_Material_Title)
            setPadding(0, (8 * density).toInt(), 0, (16 * density).toInt())
        }
        card.addView(titleTv)
        card.addView(body)
        val btnBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, (24 * density).toInt(), 0, (4 * density).toInt())
        }
        btnBar.addView(android.widget.Button(activity).apply {
            text = negLabel
            isAllCaps = false
            background = GradientDrawable().apply {
                setColor(0xFF000000.toInt())
                setStroke((1.5f * density).toInt(), 0xFFF4ECDB.toInt())
                cornerRadius = 999f
            }
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((20 * density).toInt(), (10 * density).toInt(), (20 * density).toInt(), (10 * density).toInt())
        })
        btnBar.addView(android.widget.Button(activity).apply {
            text = posLabel
            isAllCaps = false
            background = GradientDrawable().apply {
                setColor(0xFFF4ECDB.toInt())
                cornerRadius = 999f
            }
            setTextColor(0xFF000000.toInt())
            setPadding((22 * density).toInt(), (10 * density).toInt(), (22 * density).toInt(), (10 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = (12 * density).toInt() }
        })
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
    fun capturePackageInstallerV5Screens() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        activity.setTheme(R.style.Theme_AlertDialogActivity_Material)
        val inflater = LayoutInflater.from(activity)

        // 1. Install confirmation
        val installView = inflater.inflate(R.layout.install_fragment_material_layout, null)
        installView.findViewById<View>(R.id.three_button_unknown_source_button_group).visibility = View.GONE
        installView.findViewById<View>(R.id.app_snippet).visibility = View.VISIBLE
        installView.findViewById<TextView>(R.id.app_label).text = "Signal"
        installView.findViewById<TextView>(R.id.custom_message).apply {
            visibility = View.VISIBLE
            text = "Do you want to install this app?"
        }
        renderAndSave("01_install_confirm", wrapCard(activity, "Install", installView, "Cancel", "Install"))

        // 2. Installing progress (orange LinearProgressIndicator on cream line track)
        val progView = inflater.inflate(R.layout.install_fragment_material_layout, null)
        progView.findViewById<View>(R.id.three_button_unknown_source_button_group).visibility = View.GONE
        progView.findViewById<View>(R.id.app_snippet).visibility = View.VISIBLE
        progView.findViewById<TextView>(R.id.app_label).text = "Signal"
        progView.findViewById<com.google.android.material.progressindicator.LinearProgressIndicator>(
            R.id.progress_bar
        ).apply {
            visibility = View.VISIBLE
            progress = 64
        }
        renderAndSave("02_installing_progress", wrapCard(activity, "Installing…", progView, "Cancel", "Done"))

        // 3. Uninstall with Keep app data checkbox
        val uninstallView = inflater.inflate(R.layout.uninstall_fragment_layout, null)
        uninstallView.findViewById<View>(R.id.app_snippet).visibility = View.VISIBLE
        uninstallView.findViewById<TextView>(R.id.app_label).text = "Signal"
        uninstallView.findViewById<TextView>(R.id.custom_message).apply {
            visibility = View.VISIBLE
            text = "Do you want to uninstall this app?"
        }
        uninstallView.findViewById<View>(R.id.keep_data_layout).visibility = View.VISIBLE
        uninstallView.findViewById<CheckBox>(R.id.keep_data_checkbox).isChecked = true
        uninstallView.findViewById<TextView>(R.id.keep_data_bytes).text = "Keep 18.4 MB of app data"
        renderAndSave("03_uninstall_keep_data", wrapCard(activity, "Uninstall", uninstallView, "Cancel", "Uninstall"))
    }
}

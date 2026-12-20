/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.permissioncontroller

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.CheckBox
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
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class PermissionControllerV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("rams.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/rams-screenshots"
            return File(base, "v36-aosp-permissions/permissioncontroller").apply { mkdirs() }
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
    fun capturePermissionControllerV5Screens() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        activity.setTheme(R.style.GrantPermissions_FilterTouches)
        val inflater = LayoutInflater.from(activity)

        // 1. Runtime location grant dialog (Precise / Approximate + One-time + Refuse / While using)
        val locView = inflater.inflate(R.layout.grant_permissions_rams, null)
        locView.findViewById<TextView>(R.id.permission_message).text =
            "Maps asks to reach Location."
        locView.findViewById<View>(R.id.permission_location_accuracy).visibility = View.VISIBLE
        locView.findViewById<View>(R.id.permission_location_accuracy_radio_container).visibility =
            View.VISIBLE
        locView.findViewById<RadioButton>(R.id.permission_location_accuracy_radio_fine).isChecked =
            true
        locView.findViewById<View>(R.id.rams_secondary_allow_row).visibility = View.VISIBLE
        locView.findViewById<View>(R.id.permission_allow_one_time_button).visibility = View.VISIBLE
        locView.findViewById<View>(R.id.permission_deny_button).visibility = View.VISIBLE
        locView.findViewById<View>(R.id.permission_allow_foreground_only_button).visibility =
            View.VISIBLE
        renderAndSave("01_grant_location_precision", locView)

        // 2. Runtime notification grant dialog (AOSP wording)
        val notifView = inflater.inflate(R.layout.grant_permissions_rams, null)
        notifView.findViewById<TextView>(R.id.permission_message).text =
            "Allow Mail to send you notifications?"
        notifView.findViewById<View>(R.id.permission_deny_button).visibility = View.VISIBLE
        notifView.findViewById<View>(R.id.permission_allow_button).visibility = View.VISIBLE
        renderAndSave("02_grant_notifications", notifView)

        // 3. Role request dialog in VibeOS v5
        activity.setTheme(R.style.VibeAlertDialogTheme)
        val roleInflater = LayoutInflater.from(activity)
        val roleRoot = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val roleCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.vibe_dialog_bg)
        }
        val titleView = roleInflater.inflate(R.layout.request_role_title, roleCard, false)
        titleView.findViewById<TextView>(R.id.title).text = "Set Browser as your default browser app?"
        roleCard.addView(titleView)
        val item1 = roleInflater.inflate(R.layout.request_role_item, roleCard, false)
        item1.findViewById<TextView>(R.id.title).text = "Browser"
        item1.findViewById<TextView>(R.id.subtitle).text = "Current default"
        roleCard.addView(item1)
        val div = View(activity).apply { setBackgroundResource(R.drawable.vibe_divider) }
        roleCard.addView(div, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 3))
        val item2 = roleInflater.inflate(R.layout.request_role_item, roleCard, false)
        item2.findViewById<TextView>(R.id.title).text = "Firefox"
        item2.findViewById<TextView>(R.id.subtitle).visibility = View.GONE
        roleCard.addView(item2)
        val cb = CheckBox(activity, null, 0, R.style.RequestRoleViewCheckbox).apply {
            text = "Don't ask again"
        }
        roleCard.addView(cb)
        val btnBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(48, 36, 48, 48)
        }
        btnBar.addView(Button(activity, null, 0, R.style.VibeDialogButtonSecondary).apply {
            text = "Cancel"
        })
        btnBar.addView(Button(activity, null, 0, R.style.VibeDialogButtonPrimary).apply {
            text = "Set as default"
        })
        roleCard.addView(btnBar)
        roleRoot.addView(
            roleCard,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        renderAndSave("03_request_role_dialog", roleRoot)

        // 4. Enhanced confirmation dialog in VibeOS v5
        val ecmRoot = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val ecmCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.vibe_dialog_bg)
        }
        val ecmContent = roleInflater.inflate(R.layout.enhanced_confirmation_dialog, ecmCard, false)
        ecmContent.findViewById<TextView>(R.id.enhanced_confirmation_dialog_title).text =
            "Restricted setting"
        ecmContent.findViewById<TextView>(R.id.enhanced_confirmation_dialog_desc).text =
            "For your security, this setting is currently unavailable for sideloaded apps."
        ecmCard.addView(ecmContent)
        val ecmBtns = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(48, 12, 48, 48)
        }
        ecmBtns.addView(Button(activity, null, 0, R.style.VibeDialogButtonPrimary).apply {
            text = "OK"
        })
        ecmCard.addView(ecmBtns)
        ecmRoot.addView(
            ecmCard,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        renderAndSave("04_enhanced_confirmation", ecmRoot)
    }
}

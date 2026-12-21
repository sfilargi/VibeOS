/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.phone

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class TeleServiceV5ScreenshotTest {

    private val outDir: File
        get() {
            val base = System.getProperty("vibe.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/vibe-screenshots"
            return File(base, "v36-aosp-telephony/teleservice").apply { mkdirs() }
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
        assertTrue("Screenshot $name too small", dest.length() > 1000L)
        return bmp
    }

    @Test
    fun captureEmergencyDialerShortcutsUssdAndSimPin() {
        // Verify emergency safety contract and VibeOS v5 colors
        assertEquals("com.android.phone.EmergencyDialer.DIAL", EmergencyDialer.ACTION_DIAL)

        // 1. Emergency Dialer (dialpad view)
        val dialerActivity = Robolectric.buildActivity(Activity::class.java).setup().get()
        dialerActivity.setTheme(R.style.EmergencyDialerTheme)
        val inflater = LayoutInflater.from(dialerActivity)
        val dialerRoot = inflater.inflate(R.layout.emergency_dialer, null)
        dialerRoot.setBackgroundColor(Color.BLACK)
        val dialpadPane = dialerRoot.findViewById<View>(R.id.emergency_dialer)
        dialpadPane.findViewById<TextView>(R.id.emergency_info_name).text = "Alex Rivera"
        dialpadPane.findViewById<TextView>(R.id.emergency_info_hint).text =
            "Emergency information"
        val digits = dialpadPane.findViewById<EditText>(R.id.digits)
        assertNotNull(digits)
        assertEquals(0xFFF4ECDB.toInt(), digits.currentTextColor)
        dialerRoot.measure(
            View.MeasureSpec.makeMeasureSpec(1272, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2800, View.MeasureSpec.EXACTLY)
        )
        dialerRoot.layout(0, 0, 1272, 2800)
        digits.setText("112")
        renderAndSave("01_emergency_dialer", dialerRoot)

        // 2. Emergency Dialer shortcuts view
        val shortcutsRoot = inflater.inflate(R.layout.emergency_dialer, null)
        shortcutsRoot.setBackgroundColor(Color.BLACK)
        shortcutsRoot.findViewById<View>(R.id.emergency_dialer).visibility = View.GONE
        val scPane = shortcutsRoot.findViewById<View>(R.id.emergency_dialer_shortcuts)
        scPane.visibility = View.VISIBLE
        scPane.findViewById<TextView>(R.id.emergency_info_name).text = "Alex Rivera"
        val group = scPane.findViewById<LinearLayout>(R.id.emergency_shortcut_buttons_container)
        val samples = listOf(
            Triple("911", "Police · Fire · Ambulance", R.drawable.ic_local_police_gm2_24px),
            Triple("112", "Emergency", R.drawable.ic_local_hospital_gm2_24px),
            Triple("118", "Fire department", R.drawable.ic_local_fire_department_gm2_24px),
        )
        samples.forEach { (num, desc, icon) ->
            val btn = inflater.inflate(R.layout.emergency_shortcut_button, group, false)
            btn.findViewById<TextView>(R.id.phone_number).text = num
            btn.findViewById<TextView>(R.id.phone_number_description).text = desc
            btn.findViewById<ImageView>(R.id.phone_type_icon).setImageResource(icon)
            group.addView(btn)
        }
        renderAndSave("02_emergency_shortcuts", shortcutsRoot)

        // 3. USSD/MMI dialog + VibeDialogStyler pill chrome verification
        val ussdActivity = Robolectric.buildActivity(Activity::class.java).setup().get()
        ussdActivity.setTheme(R.style.DialerSettingsLight)
        val density = ussdActivity.resources.displayMetrics.density
        val ussdContent = LayoutInflater.from(ussdActivity)
            .inflate(R.layout.dialog_ussd_response, null)
        val input = ussdContent.findViewById<EditText>(R.id.input_field)
        input.hint = "Reply"
        input.setText("1")
        val dlg = AlertDialog.Builder(ussdActivity, R.style.DialerAlertDialogTheme)
            .setTitle("Carrier info")
            .setMessage("1. Check balance\n2. Data usage\n3. Plan options")
            .setView(ussdContent)
            .setPositiveButton(R.string.send_button, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dlg.show()
        VibeDialogStyler.apply(dlg)
        val posBtn = dlg.getButton(AlertDialog.BUTTON_POSITIVE)
        val negBtn = dlg.getButton(AlertDialog.BUTTON_NEGATIVE)
        assertNotNull(posBtn)
        assertNotNull(negBtn)
        assertEquals(0xFF000000.toInt(), posBtn.currentTextColor)
        assertEquals(0xFFF4ECDB.toInt(), negBtn.currentTextColor)

        val ussdFrame = FrameLayout(ussdActivity).apply { setBackgroundColor(Color.BLACK) }
        val ussdCard = LinearLayout(ussdActivity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.vibe_dialog_bg)
            val p = (28 * density).toInt()
            setPadding(p, p, p, p)
        }
        ussdCard.addView(TextView(ussdActivity).apply {
            text = "Carrier info"
            textSize = 22f
            setTextColor(0xFFF4ECDB.toInt())
        })
        ussdCard.addView(TextView(ussdActivity).apply {
            text = "1. Check balance\n2. Data usage\n3. Plan options"
            textSize = 15f
            setTextColor(0xB3F4ECDB.toInt())
            setPadding(0, (12 * density).toInt(), 0, (16 * density).toInt())
        })
        val ussdInputCopy = LayoutInflater.from(ussdActivity)
            .inflate(R.layout.dialog_ussd_response, ussdCard, false)
        ussdInputCopy.findViewById<EditText>(R.id.input_field).setText("1")
        ussdCard.addView(ussdInputCopy)
        val btnBar = LinearLayout(ussdActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, (20 * density).toInt(), 0, 0)
        }
        btnBar.addView(Button(ussdActivity).apply {
            text = "Cancel"
            isAllCaps = false
            setBackgroundResource(R.drawable.vibe_btn_outlined)
            setTextColor(0xFFF4ECDB.toInt())
            setPadding((20 * density).toInt(), 0, (20 * density).toInt(), 0)
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, (44 * density).toInt()
        ).apply { marginEnd = (12 * density).toInt() })
        btnBar.addView(Button(ussdActivity).apply {
            text = "Send"
            isAllCaps = false
            setBackgroundResource(R.drawable.vibe_btn_filled)
            setTextColor(0xFF000000.toInt())
            setPadding((24 * density).toInt(), 0, (24 * density).toInt(), 0)
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, (44 * density).toInt()
        ))
        ussdCard.addView(btnBar)
        ussdFrame.addView(ussdCard, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ))
        renderAndSave("03_ussd_dialog", ussdFrame)

        // 4. SIM PIN screen
        val simPinView = LayoutInflater.from(ussdActivity)
            .inflate(R.layout.enable_sim_pin_screen, null)
        simPinView.setBackgroundColor(Color.BLACK)
        simPinView.findViewById<EditText>(R.id.pin).setText("1234")
        renderAndSave("04_sim_pin_screen", simPinView)

        // Verify notification accent color is VibeOS orange
        assertEquals(0xFFF26B1F.toInt(), ussdActivity.getColor(R.color.dialer_theme_color))
    }
}

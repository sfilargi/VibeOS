/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.permissioncontroller

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue
import com.android.permissioncontroller.permission.utils.Utils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression test for release-36 crash in PermissionController:
 * Settings > Apps > <app> > Permissions calls Utils.applyTint(context, icon,
 * android.R.attr.colorControlNormal) which resolves the theme attribute and passes
 * typedValue.resourceId to context.getColor(). If a theme assigns a literal #hex color
 * to textColorPrimary/colorControlNormal/colorAccent, resourceId is 0 and getColor(0) throws
 * Resources.NotFoundException.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class PermissionControllerThemeTintTest {

    @Test
    fun settingsTheme_applyTintColorControlNormal_doesNotThrow() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        activity.setTheme(R.style.Settings)

        val tinted = Utils.applyTint(
            activity,
            ColorDrawable(0xFFFFFFFF.toInt()),
            android.R.attr.colorControlNormal,
        )
        assertNotNull(tinted)

        for (attr in intArrayOf(
            android.R.attr.textColorPrimary,
            android.R.attr.textColorSecondary,
            android.R.attr.colorAccent,
            android.R.attr.colorBackground,
        )) {
            val tv = TypedValue()
            assertEquals(
                "Attribute 0x${Integer.toHexString(attr)} must resolve in R.style.Settings",
                true,
                activity.theme.resolveAttribute(attr, tv, true),
            )
            assertNotEquals(
                "Attribute 0x${Integer.toHexString(attr)} must resolve to a @color/ resource (non-zero resourceId)",
                0,
                tv.resourceId,
            )
            // Verify context.getColor(resourceId) succeeds without NotFoundException.
            activity.getColor(tv.resourceId)
        }
    }
}

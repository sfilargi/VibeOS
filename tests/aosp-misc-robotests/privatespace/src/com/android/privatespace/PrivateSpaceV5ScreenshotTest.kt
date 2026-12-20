/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.privatespace

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class PrivateSpaceV5ScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: File
        get() {
            val base = System.getProperty("rams.screenshot.outputDir")
                ?: "/src/out/host/linux-x86/rams-screenshots"
            return File(base, "v36-aosp-misc/privatespace").apply { mkdirs() }
        }

    private fun saveCentered(name: String, src: Bitmap) {
        val bmp = Bitmap.createBitmap(1272, 2800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        canvas.drawBitmap(src, (1272 - src.width) / 2f, (2800 - src.height) / 2f, null)
        val dest = File(outDir, "$name.png")
        FileOutputStream(dest).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(dest.length() > 1000L)
    }

    @Test
    fun capturePrivateSpaceV5MoveDialog() {
        composeRule.setContent {
            PrivateSpaceAppTheme {
                val scheme = MaterialTheme.colorScheme
                Box(modifier = Modifier.fillMaxSize().background(ComposeColor.Black)) {
                    ThreeButtonAlertDialog(
                        onDismissRequest = {},
                        title = stringResource(R.string.move_files_dialog_title),
                        message = stringResource(R.string.move_files_dialog_summary),
                        primaryButton = {
                            Button(
                                onClick = {},
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = scheme.primary,
                                    contentColor = scheme.onPrimary,
                                ),
                            ) {
                                Text(stringResource(R.string.move_files_dialog_button_label_move))
                            }
                        },
                        secondaryButton = {
                            OutlinedButton(
                                onClick = {},
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.5.dp, scheme.outline),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = scheme.background,
                                    contentColor = scheme.primary,
                                ),
                            ) {
                                Text(stringResource(R.string.move_files_dialog_button_label_copy))
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = {},
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = scheme.onSurfaceVariant
                                ),
                            ) {
                                Text(stringResource(R.string.move_files_dialog_button_label_cancel))
                            }
                        },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val dialogBmp = composeRule.onNode(isDialog()).captureToImage().asAndroidBitmap()
        saveCentered("01_move_files_dialog", dialogBmp)
    }

    @Test
    fun capturePrivateSpaceV5CheckingProgress() {
        composeRule.setContent {
            PrivateSpaceAppTheme {
                val scheme = MaterialTheme.colorScheme
                Box(modifier = Modifier.fillMaxSize().background(ComposeColor.Black)) {
                    CircularProgressIndicator(
                        color = scheme.secondary,
                        trackColor = scheme.outlineVariant,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val bmp = composeRule.onRoot().captureToImage().asAndroidBitmap()
        saveCentered("02_checking_progress", bmp)
    }
}

/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.photopicker

import android.graphics.Color
import android.provider.MediaStore
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.android.photopicker.core.components.EmptyState
import com.android.photopicker.core.configuration.LocalPhotopickerConfiguration
import com.android.photopicker.core.configuration.PhotopickerConfiguration
import com.android.photopicker.core.configuration.PhotopickerFlags
import com.android.photopicker.core.theme.PhotopickerTheme
import com.android.photopicker.features.navigationbar.NavigationBarButton
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class PhotopickerV5ScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val outDir: File
        get() = File(RamsScreenshotRule.resolveOutputDir(), "v36-aosp-pickers/photopicker").apply {
            mkdirs()
        }

    private val config = PhotopickerConfiguration(
        action = MediaStore.ACTION_PICK_IMAGES,
        sessionId = 1,
        callingPackageLabel = "Messages",
        flags = PhotopickerFlags(
            CLOUD_ALLOWED_PROVIDERS = emptyArray(),
            CLOUD_ENFORCE_PROVIDER_ALLOWLIST = true,
            CLOUD_MEDIA_ENABLED = false,
            PRIVATE_SPACE_ENABLED = false,
            MANAGED_SELECTION_ENABLED = true,
            PICKER_DATESCRUBBER_ENABLED = false,
            PICKER_LOCATION_METADATA_ENABLED = false,
            PICKER_HIGHLIGHT_MEDIA_FEATURE_ENABLED = false,
            OWNED_PHOTOS_ENABLED = false,
            PICKER_THUMBNAIL_PRELOAD_ENABLED = false,
            POLAROID_ENABLED = false,
            IMAGE_EDITING_ENABLED = false,
            MODERN_CLOUD_SETTINGS_ENABLED = false,
            PHOTOPICKER_DESKTOP_ENABLED = false,
            PICKER_OFFLINE_BANNERS_ENABLED = false,
            PICKER_BANNER_REDESIGN_ENABLED = true,
            CMP_IMPROVEMENTS_ENABLED = false,
            PICKER_UI_CUSTOMIZATION_ENABLED = false,
            PICKER_SELECTION_PARAMS_ENABLED = false,
            EMBEDDED_PICKER_V2_ENABLED = false,
            ENABLE_CMP_IMPROVEMENTS_BANNERS_RESET_FOLLOWUP = false,
            ENABLE_SELECTION_PARAMS_FOLLOW_UPS = false,
            ENABLE_PICKER_HEIF_IMAGE_TRANSCODING = false,
        ),
    )

    @Test
    fun capturePhotopickerV5Screens() {
        // 1. Photos tab + privacy card + media grid + floating selection bar
        val bmp1 = screenshotRule.captureScreen("01_photopicker_grid") {
            CompositionLocalProvider(LocalPhotopickerConfiguration provides config) {
                PhotopickerTheme(config = config) {
                Box(
                    Modifier.fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(top = 56.dp, start = 16.dp, end = 16.dp, bottom = 48.dp)
                ) {
                    Column(Modifier.fillMaxSize()) {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            NavigationBarButton(
                                onClick = {},
                                modifier = Modifier.weight(1f),
                                isCurrentRouteSelected = true,
                            ) { Text("Photos") }
                            NavigationBarButton(
                                onClick = {},
                                modifier = Modifier.weight(1f),
                                isCurrentRouteSelected = false,
                            ) { Text("Albums") }
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    "Messages can only access the photos you select",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Your full library stays private.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            "December",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                        repeat(3) { rowIdx ->
                            Row(
                                Modifier.fillMaxWidth().padding(bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                repeat(3) { colIdx ->
                                    val selected = rowIdx == 0 && colIdx < 2
                                    Surface(
                                        modifier = Modifier.weight(1f).aspectRatio(1f),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        border = if (selected) {
                                            BorderStroke(2.dp, MaterialTheme.colorScheme.secondary)
                                        } else {
                                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                        },
                                        shape = RoundedCornerShape(4.dp),
                                    ) {
                                        Box(Modifier.fillMaxSize().padding(8.dp)) {
                                            if (selected) {
                                                Surface(
                                                    modifier = Modifier.size(24.dp).align(Alignment.TopEnd),
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.primary,
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Text(
                                                            "${colIdx + 1}",
                                                            color = MaterialTheme.colorScheme.onPrimary,
                                                            style = MaterialTheme.typography.labelSmall,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
                        shape = CircleShape,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("2 selected", color = MaterialTheme.colorScheme.onSurface)
                            Button(
                                onClick = {},
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) { Text("Add") }
                        }
                    }
                }
            }
            }
        }
        assertEquals(1272, bmp1.width)
        assertEquals(2800, bmp1.height)
        assertEquals(Color.BLACK, bmp1.getPixel(4, 4))
        screenshotRule.savePng(bmp1, File(outDir, "01_photopicker_grid.png"))

        // 2. Empty state
        val bmp2 = screenshotRule.captureScreen("02_photopicker_empty") {
            CompositionLocalProvider(LocalPhotopickerConfiguration provides config) {
                PhotopickerTheme(config = config) {
                    Box(
                        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        EmptyState(
                            icon = Icons.Outlined.PhotoLibrary,
                            title = "No photos yet",
                            body = "Photos and videos you take will appear here.",
                        )
                    }
                }
            }
        }
        assertEquals(Color.BLACK, bmp2.getPixel(4, 4))
        screenshotRule.savePng(bmp2, File(outDir, "02_photopicker_empty.png"))
        assertTrue(File(outDir, "02_photopicker_empty.png").length() > 1000L)
    }
}

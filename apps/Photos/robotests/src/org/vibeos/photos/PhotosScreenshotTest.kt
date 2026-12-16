/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.Rams
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Verifies all 11 RamsPhotos storybook screens against `StorybookScreens` at exact OnePlus 15R
 * (`macan`) 1272 x 2800 px @ 480 dpi resolution via Robolectric Native Graphics (RNG).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class PhotosScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 13)

    private fun millis(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    private fun item(
        id: Long,
        scene: Int,
        flip: Boolean = false,
        takenAtMillis: Long,
        isVideo: Boolean = false,
        sizeBytes: Long = 3_100_000L,
        durationMillis: Long = 0L,
        width: Int = 4000,
        height: Int = 3000,
        lensLabel: String? = "Main lens",
        deletedAtMillis: Long? = null,
    ): MediaItem = MediaItem(
        id = id,
        contentUri = "scene://$scene/${if (flip) 1 else 0}",
        displayName = "IMG_$id",
        mimeType = if (isVideo) "video/mp4" else "image/jpeg",
        isVideo = isVideo,
        takenAtMillis = takenAtMillis,
        sizeBytes = sizeBytes,
        durationMillis = durationMillis,
        width = width,
        height = height,
        lensLabel = lensLabel,
        isTrashed = deletedAtMillis != null,
        deletedAtMillis = deletedAtMillis,
    )

    private val storybookMediaSlot: MediaSlot = { media, _, mod ->
        val parts = media.contentUri.removePrefix("scene://").split("/")
        val scene = parts.getOrNull(0)?.toIntOrNull() ?: 0
        val flip = parts.getOrNull(1) == "1"
        Canvas(mod) { drawStorybookScene(scene, flip) }
    }

    private val todayItems = listOf(
        item(1, 14, false, millis(2026, 12, 13, 20, 9), sizeBytes = 2_800_000L, width = 3000, height = 4000),
        item(2, 4, false, millis(2026, 12, 13, 19, 30)),
        item(3, 2, true, millis(2026, 12, 13, 16, 5)),
        item(4, 7, false, millis(2026, 12, 13, 14, 48)),
        item(5, 1, true, millis(2026, 12, 13, 12, 2)),
    )

    private val yesterdayItems = listOf(
        item(6, 1, false, millis(2026, 12, 12, 18, 12), sizeBytes = 3_100_000L, width = 4000, height = 3000),
        item(7, 10, false, millis(2026, 12, 12, 17, 40), isVideo = true, sizeBytes = 48_000_000L, durationMillis = 42_000L, width = 1920, height = 1080, lensLabel = null),
        item(8, 0, true, millis(2026, 12, 12, 17, 2)),
        item(9, 5, false, millis(2026, 12, 12, 15, 20)),
        item(10, 8, true, millis(2026, 12, 12, 13, 11)),
        item(11, 3, false, millis(2026, 12, 12, 11, 46)),
        item(12, 9, true, millis(2026, 12, 12, 9, 5)),
    )

    private val fridayItems = listOf(
        item(13, 6, false, millis(2026, 12, 11, 21, 14)),
        item(14, 13, false, millis(2026, 12, 11, 19, 50)),
        item(15, 12, true, millis(2026, 12, 11, 8, 3)),
        item(16, 2, false, millis(2026, 12, 11, 7, 55)),
    )

    private val oct10Items = listOf(
        item(21, 8, false, millis(2026, 10, 10, 16, 40)),
        item(22, 1, true, millis(2026, 10, 10, 16, 12)),
        item(23, 5, true, millis(2026, 10, 10, 15, 3)),
        item(24, 0, false, millis(2026, 10, 10, 11, 20)),
        item(25, 13, false, millis(2026, 10, 10, 10, 2)),
    )

    private val oct4Items = listOf(
        item(26, 3, true, millis(2026, 10, 4, 18, 30)),
        item(27, 9, false, millis(2026, 10, 4, 18, 5)),
        item(28, 12, false, millis(2026, 10, 4, 12, 44)),
    )

    private val deletedTodayItems = listOf(
        item(31, 11, false, millis(2026, 12, 13, 12, 31), width = 3000, height = 4000, deletedAtMillis = millis(2026, 12, 13, 20, 14)),
        item(32, 3, false, millis(2026, 12, 10, 11, 0), deletedAtMillis = millis(2026, 12, 13, 19, 0)),
        item(33, 12, false, millis(2026, 12, 10, 9, 0), deletedAtMillis = millis(2026, 12, 13, 18, 0)),
    )

    private val deletedEarlierItems = listOf(
        item(34, 7, true, millis(2026, 12, 8, 14, 0), deletedAtMillis = millis(2026, 12, 9, 17, 0)),
        item(35, 2, false, millis(2026, 12, 6, 13, 0), deletedAtMillis = millis(2026, 12, 9, 16, 0)),
        item(36, 10, false, millis(2026, 12, 6, 10, 0), deletedAtMillis = millis(2026, 12, 9, 15, 0)),
        item(37, 5, false, millis(2026, 12, 2, 12, 0), deletedAtMillis = millis(2026, 12, 9, 14, 0)),
    )

    private val allDeleted = deletedTodayItems + deletedEarlierItems

    @Test
    fun photosGridMatchesStorybookGolden() {
        val groups = PhotosFormatting.groupByDay(todayItems + yesterdayItems + fridayItems, today, zone)
        screenshotRule.assertMatchesReferenceComposable(
            name = "photos-grid",
            expectedContent = StorybookScreens.getValue("photos-grid"),
            actualContent = {
                MockScreen(status = "20:10") {
                    PhotosGridContent(
                        dayGroups = groups,
                        photoCount = 248,
                        videoCount = 6,
                        deletedItems = emptyList(),
                        zone = zone,
                        scrollable = false,
                        mediaSlot = storybookMediaSlot,
                    )
                }
            },
        )
    }

    @Test
    fun photosGridEndMatchesStorybookGolden() {
        val groups = PhotosFormatting.groupByDay(oct10Items + oct4Items, today, zone)
        screenshotRule.assertMatchesReferenceComposable(
            name = "photos-grid-end",
            expectedContent = StorybookScreens.getValue("photos-grid-end"),
            actualContent = {
                MockScreen(status = "20:10") {
                    PhotosGridContent(
                        dayGroups = groups,
                        photoCount = 248,
                        videoCount = 6,
                        deletedItems = allDeleted,
                        zone = zone,
                        mediaSlot = storybookMediaSlot,
                    )
                }
            },
        )
    }

    @Test
    fun photosEmptyMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "photos-empty",
            expectedContent = StorybookScreens.getValue("photos-empty"),
            actualContent = {
                MockScreen(status = "20:10") {
                    PhotosGridContent(
                        dayGroups = emptyList(),
                        photoCount = 0,
                        videoCount = 0,
                        deletedItems = emptyList(),
                        zone = zone,
                        scrollable = false,
                        mediaSlot = storybookMediaSlot,
                    )
                }
            },
        )
    }

    @Test
    fun photosPhotoMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "photos-photo",
            expectedContent = StorybookScreens.getValue("photos-photo"),
            actualContent = {
                MockScreen(status = "20:11") {
                    PhotosDetailContent(
                        item = yesterdayItems[0],
                        today = today,
                        backLabel = "Photos",
                        hasEarlier = true,
                        hasLater = true,
                        zone = zone,
                        mediaSlot = storybookMediaSlot,
                    )
                }
            },
        )
    }

    @Test
    fun photosLatestMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "photos-latest",
            expectedContent = StorybookScreens.getValue("photos-latest"),
            actualContent = {
                MockScreen(status = "20:10") {
                    PhotosDetailContent(
                        item = todayItems[0],
                        today = today,
                        backLabel = "Camera",
                        hasEarlier = true,
                        hasLater = false,
                        zone = zone,
                        mediaSlot = storybookMediaSlot,
                    )
                }
            },
        )
    }

    @Test
    fun photosVideoMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "photos-video",
            expectedContent = StorybookScreens.getValue("photos-video"),
            actualContent = {
                MockScreen(status = "20:12") {
                    PhotosDetailContent(
                        item = yesterdayItems[1],
                        today = today,
                        backLabel = "Photos",
                        hasEarlier = true,
                        hasLater = true,
                        isPlayingVideo = false,
                        zone = zone,
                        mediaSlot = storybookMediaSlot,
                    )
                }
            },
        )
    }

    @Test
    fun photosSelectMatchesStorybookGolden() {
        val groups = PhotosFormatting.groupByDay(todayItems + yesterdayItems + fridayItems, today, zone)
        screenshotRule.assertMatchesReferenceComposable(
            name = "photos-select",
            expectedContent = StorybookScreens.getValue("photos-select"),
            actualContent = {
                MockScreen(status = "20:13") {
                    PhotosSelectContent(
                        dayGroups = groups,
                        selectedIds = setOf(2L, 4L, 8L),
                        zone = zone,
                        scrollable = false,
                        mediaSlot = storybookMediaSlot,
                    )
                }
            },
        )
    }

    @Test
    fun photosShareMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "photos-share",
            expectedContent = StorybookScreens.getValue("photos-share"),
            actualContent = {
                MockScreen(status = "20:11") {
                    PhotosShareContent(
                        items = listOf(yesterdayItems[0]),
                        backLabel = "Photos",
                    )
                }
            },
        )
    }

    @Test
    fun photosDeletedMatchesStorybookGolden() {
        val groups = PhotosFormatting.groupDeletedByDay(allDeleted, today, zone)
        screenshotRule.assertMatchesReferenceComposable(
            name = "photos-deleted",
            expectedContent = StorybookScreens.getValue("photos-deleted"),
            actualContent = {
                MockScreen(status = "20:15") {
                    PhotosDeletedContent(
                        deletedGroups = groups,
                        totalDeletedCount = allDeleted.size,
                        zone = zone,
                        mediaSlot = storybookMediaSlot,
                    )
                }
            },
        )
    }

    @Test
    fun photosDeletedPhotoMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "photos-deleted-photo",
            expectedContent = StorybookScreens.getValue("photos-deleted-photo"),
            actualContent = {
                MockScreen(status = "20:15") {
                    PhotosDeletedDetailContent(
                        item = deletedTodayItems[0],
                        today = today,
                        zone = zone,
                        mediaSlot = storybookMediaSlot,
                    )
                }
            },
        )
    }

    @Test
    fun photosEraseMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "photos-erase",
            expectedContent = StorybookScreens.getValue("photos-erase"),
            actualContent = {
                MockScreen(status = "20:15") {
                    PhotosEraseContent(deletedItems = allDeleted)
                }
            },
        )
    }

    /* Test-only vector scenes matching `RamsStorybookCatalog`'s Photos.kt for exact golden comparison. */

    private fun tone(t: Float): Color = lerp(Rams.Paper, Rams.Ink, t)

    private fun DrawScope.drawStorybookScene(scene: Int, flip: Boolean) = clipRect {
        scale(if (flip) -1f else 1f, 1f) {
            val w = size.width
            val h = size.height
            val m = minOf(w, h)
            when (scene % 15) {
                0 -> {
                    drawRect(tone(0.14f))
                    drawCircle(tone(0.04f), m * 0.10f, Offset(w * 0.72f, h * 0.26f))
                    drawOval(tone(0.42f), Offset(-w * 0.35f, h * 0.58f), Size(w * 1.2f, h * 0.8f))
                    drawOval(tone(0.58f), Offset(w * 0.35f, h * 0.70f), Size(w * 1.0f, h * 0.7f))
                }
                1 -> {
                    drawRect(tone(0.16f))
                    drawRect(tone(0.44f), Offset(0f, h * 0.52f), Size(w, h * 0.48f))
                    drawRect(tone(0.56f), Offset(0f, h * 0.70f), Size(w, h * 0.12f))
                    drawRect(tone(0.26f), Offset(0f, h * 0.82f), Size(w, h * 0.18f))
                    val boat = Path().apply {
                        moveTo(w * 0.28f, h * 0.52f); lineTo(w * 0.34f, h * 0.38f); lineTo(w * 0.34f, h * 0.52f); close()
                    }
                    drawPath(boat, tone(0.72f))
                }
                2 -> {
                    drawRect(tone(0.24f))
                    drawOval(tone(0.66f), Offset(w * 0.16f, h * 0.68f), Size(w * 0.68f, h * 0.6f))
                    drawRect(tone(0.44f), Offset(w * 0.44f, h * 0.52f), Size(w * 0.12f, h * 0.2f))
                    drawCircle(tone(0.80f), m * 0.20f, Offset(w * 0.5f, h * 0.38f))
                    drawCircle(tone(0.44f), m * 0.17f, Offset(w * 0.5f, h * 0.42f))
                }
                3 -> {
                    drawRect(tone(0.12f))
                    drawRect(tone(0.36f), Offset(w * 0.12f, h * 0.22f), Size(w * 0.76f, h * 0.78f))
                    for (r in 0..2) for (c in 0..2) {
                        drawRect(tone(0.70f), Offset(w * (0.2f + c * 0.22f), h * (0.30f + r * 0.18f)), Size(w * 0.14f, h * 0.11f))
                    }
                    drawRect(tone(0.80f), Offset(w * 0.42f, h * 0.84f), Size(w * 0.16f, h * 0.16f))
                }
                4 -> {
                    drawRect(tone(0.30f))
                    drawRect(tone(0.18f), Offset(0f, h * 0.62f), Size(w, h * 0.38f))
                    drawOval(tone(0.06f), Offset(w * 0.18f, h * 0.70f), Size(w * 0.5f, h * 0.14f))
                    drawRect(tone(0.62f), Offset(w * 0.34f, h * 0.48f), Size(w * 0.18f, h * 0.26f))
                    drawCircle(tone(0.62f), m * 0.06f, Offset(w * 0.55f, h * 0.58f), style = Stroke(m * 0.025f))
                }
                5 -> {
                    drawRect(tone(0.10f))
                    drawRect(tone(0.38f), Offset(0f, h * 0.72f), Size(w, h * 0.28f))
                    drawRect(tone(0.70f), Offset(w * 0.47f, h * 0.45f), Size(w * 0.06f, h * 0.3f))
                    drawCircle(tone(0.56f), m * 0.24f, Offset(w * 0.5f, h * 0.40f))
                }
                6 -> {
                    drawRect(tone(0.76f))
                    drawRect(tone(0.20f), Offset(w * 0.28f, h * 0.14f), Size(w * 0.46f, h * 0.48f))
                    drawRect(tone(0.76f), Offset(w * 0.50f, h * 0.14f), Size(w * 0.02f, h * 0.48f))
                    drawRect(tone(0.76f), Offset(w * 0.28f, h * 0.36f), Size(w * 0.46f, h * 0.02f))
                    drawRect(tone(0.60f), Offset(0f, h * 0.80f), Size(w, h * 0.2f))
                }
                7 -> {
                    drawRect(tone(0.12f))
                    drawPath(Path().apply { moveTo(0f, 0f); lineTo(w * 0.38f, h * 0.36f); lineTo(w * 0.38f, h * 0.66f); lineTo(0f, h); close() }, tone(0.46f))
                    drawPath(Path().apply { moveTo(w, h * 0.1f); lineTo(w * 0.60f, h * 0.40f); lineTo(w * 0.60f, h * 0.66f); lineTo(w, h); close() }, tone(0.32f))
                    drawPath(Path().apply { moveTo(w * 0.38f, h * 0.66f); lineTo(w * 0.60f, h * 0.66f); lineTo(w, h); lineTo(0f, h); close() }, tone(0.64f))
                }
                8 -> {
                    drawRect(tone(0.08f))
                    drawPath(Path().apply { moveTo(-w * 0.1f, h); lineTo(w * 0.36f, h * 0.30f); lineTo(w * 0.82f, h); close() }, tone(0.50f))
                    drawPath(Path().apply { moveTo(w * 0.30f, h); lineTo(w * 0.72f, h * 0.44f); lineTo(w * 1.1f, h); close() }, tone(0.66f))
                    drawPath(Path().apply { moveTo(w * 0.29f, h * 0.41f); lineTo(w * 0.36f, h * 0.30f); lineTo(w * 0.43f, h * 0.41f); close() }, tone(0.02f))
                }
                9 -> {
                    drawRect(tone(0.82f))
                    drawCircle(tone(0.10f), m * 0.08f, Offset(w * 0.24f, h * 0.24f))
                    listOf(0f to 0.58f, 0.22f to 0.46f, 0.42f to 0.62f, 0.62f to 0.40f, 0.82f to 0.54f).forEach { (x, top) ->
                        drawRect(tone(0.92f), Offset(w * x, h * top), Size(w * 0.2f, h * (1f - top)))
                        drawRect(tone(0.40f), Offset(w * (x + 0.06f), h * (top + 0.1f)), Size(w * 0.04f, h * 0.04f))
                    }
                }
                10 -> {
                    drawRect(tone(0.20f))
                    drawRect(tone(0.34f), Offset(0f, h * 0.78f), Size(w, h * 0.22f))
                    val wheel = Stroke(m * 0.03f)
                    drawCircle(tone(0.78f), m * 0.16f, Offset(w * 0.30f, h * 0.66f), style = wheel)
                    drawCircle(tone(0.78f), m * 0.16f, Offset(w * 0.70f, h * 0.66f), style = wheel)
                    drawPath(Path().apply { moveTo(w * 0.30f, h * 0.66f); lineTo(w * 0.46f, h * 0.44f); lineTo(w * 0.62f, h * 0.44f); lineTo(w * 0.70f, h * 0.66f); moveTo(w * 0.46f, h * 0.44f); lineTo(w * 0.52f, h * 0.66f); lineTo(w * 0.62f, h * 0.44f) }, tone(0.78f), style = wheel)
                }
                11 -> {
                    drawRect(tone(0.48f))
                    drawRect(tone(0.04f), Offset(w * 0.18f, h * 0.12f), Size(w * 0.64f, h * 0.78f))
                    for (i in 0..6) drawRect(tone(0.40f), Offset(w * 0.26f, h * (0.22f + i * 0.09f)), Size(w * (if (i % 3 == 2) 0.30f else 0.48f), h * 0.018f))
                }
                12 -> {
                    drawRect(tone(0.16f))
                    drawRect(tone(0.50f), Offset(w * 0.40f, h * 0.58f), Size(w * 0.20f, h * 0.34f))
                    drawRect(tone(0.30f), Offset(0f, h * 0.92f), Size(w, h * 0.08f))
                    listOf(0.32f to 0.36f, 0.50f to 0.28f, 0.66f to 0.38f, 0.44f to 0.46f).forEachIndexed { i, (x, y) ->
                        drawCircle(tone(if (i % 2 == 0) 0.62f else 0.38f), m * 0.09f, Offset(w * x, h * y))
                    }
                }
                13 -> {
                    drawRect(tone(0.12f))
                    drawRect(tone(0.40f), Offset(0f, h * 0.62f), Size(w, h * 0.38f))
                    drawArc(tone(0.70f), 180f, 180f, false, Offset(w * 0.1f, h * 0.36f), Size(w * 0.8f, h * 0.5f), style = Stroke(m * 0.05f))
                    drawRect(tone(0.70f), Offset(0f, h * 0.58f), Size(w, h * 0.04f))
                }
                else -> {
                    drawRect(tone(0.30f))
                    drawRect(tone(0.10f), Offset(w * 0.08f, h * 0.10f), Size(w * 0.40f, h * 0.42f))
                    drawRect(tone(0.30f), Offset(w * 0.275f, h * 0.10f), Size(w * 0.025f, h * 0.42f))
                    drawRect(tone(0.48f), Offset(0f, h * 0.70f), Size(w, h * 0.30f))
                    drawRect(tone(0.14f), Offset(w * 0.50f, h * 0.555f), Size(w * 0.40f, h * 0.145f))
                    drawCircle(tone(0.55f), w * 0.04f, Offset(w * 0.81f, h * 0.63f))
                    drawRect(tone(0.72f), Offset(w * 0.18f, h * 0.62f), Size(w * 0.11f, h * 0.08f))
                }
            }
        }
    }
}

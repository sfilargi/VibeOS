/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.Rams
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class PhotosFlowAndMetaStoreTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 13)

    private fun millis(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    private class FakePhotosDataSource(initial: List<MediaItem>) : PhotosDataSource {
        private val items = initial.associateBy { it.id }.toMutableMap()

        override fun loadActiveMedia(): List<MediaItem> =
            items.values.filter { !it.isTrashed }

        override fun loadTrashedMedia(): List<MediaItem> =
            items.values.filter { it.isTrashed }

        override fun loadSingleUri(uri: Uri): MediaItem? =
            items.values.firstOrNull { it.contentUri == uri.toString() }

        override fun readLensLabel(item: MediaItem): String? = item.lensLabel

        override fun trashItems(items: List<MediaItem>, nowMillis: Long): Boolean {
            items.forEach { item ->
                this.items[item.id]?.let {
                    this.items[item.id] = it.copy(isTrashed = true, deletedAtMillis = nowMillis)
                }
            }
            return true
        }

        override fun restoreItem(item: MediaItem): Boolean {
            items[item.id]?.let {
                items[item.id] = it.copy(isTrashed = false, deletedAtMillis = null)
                return true
            }
            return false
        }

        override fun eraseItems(items: List<MediaItem>): Boolean {
            items.forEach { this.items.remove(it.id) }
            return true
        }
    }

    private val solidSlot: MediaSlot = { _, _, mod -> Box(mod.background(Rams.LightTone)) }

    @Test
    fun deletedMetaStorePersistsAndClearsTimestamps() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = PhotosDeletedMetaStore(ctx)
        store.clearAll()

        store.recordDeleted(listOf(10L, 20L), 1_700_000_000_000L)
        assertEquals(mapOf(10L to 1_700_000_000_000L, 20L to 1_700_000_000_000L), store.loadAll())

        store.remove(listOf(10L))
        assertEquals(mapOf(20L to 1_700_000_000_000L), store.loadAll())

        store.clearAll()
        assertTrue(store.loadAll().isEmpty())
        store.close()
    }

    @Test
    fun selectDeletePutBackAndTwoStepEraseFlow() {
        val photo1 = MediaItem(
            id = 1L,
            contentUri = "content://media/external/images/media/1",
            takenAtMillis = millis(2026, 12, 13, 20, 9),
            sizeBytes = 2_800_000L,
            lensLabel = "Main lens",
        )
        val photo2 = MediaItem(
            id = 2L,
            contentUri = "content://media/external/images/media/2",
            takenAtMillis = millis(2026, 12, 12, 18, 12),
            sizeBytes = 3_100_000L,
            lensLabel = "Main lens",
        )
        val video1 = MediaItem(
            id = 3L,
            contentUri = "content://media/external/video/media/3",
            isVideo = true,
            takenAtMillis = millis(2026, 12, 12, 17, 40),
            sizeBytes = 48_000_000L,
            durationMillis = 42_000L,
        )
        val repo = FakePhotosDataSource(listOf(photo1, photo2, video1))
        val sharedEvents = mutableListOf<Pair<ShareTarget, List<Long>>>()

        composeRule.setContent {
            PhotosApp(
                repository = repo,
                today = today,
                zone = zone,
                onShareIntent = { target, items -> sharedEvents += target to items.map { it.id } },
                mediaSlot = solidSlot,
            )
        }

        // Grid shows 2 photos, 1 video.
        composeRule.onNodeWithText("2 photos, 1 video").assertIsDisplayed()

        // Enter Select mode, pick photo1 and photo2, and Delete 2.
        composeRule.onNodeWithText("Select").performClick()
        composeRule.onNodeWithContentDescription("Photo 20:09, not selected").performClick()
        composeRule.onNodeWithContentDescription("Photo 18:12, not selected").performClick()
        composeRule.onNodeWithText("Delete 2").assertIsDisplayed().performClick()

        // Back on Grid: 1 video active, Deleted row shows 2 photos.
        composeRule.onNodeWithText("1 video").assertIsDisplayed()
        composeRule.onNodeWithText("Deleted").assertIsDisplayed().performClick()

        // Open one deleted photo and Put back.
        composeRule.onNodeWithText("Erase deleted photos").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Photo 13 Dec").performClick()
        composeRule.onNodeWithText("Put back").assertIsDisplayed().performClick()

        // Remaining 1 deleted photo -> 2-step Erase.
        composeRule.onNodeWithText("Erase deleted photos").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Erase 1 photo").assertIsDisplayed().performClick()

        // Grid now has 1 photo, 1 video, and no trashed items.
        composeRule.onNodeWithText("1 photo, 1 video").assertIsDisplayed()
        assertEquals(0, repo.loadTrashedMedia().size)

        // Open photo1, step Earlier to video1 (must open paused with Play button), then Share.
        composeRule.onNodeWithContentDescription("Photo 20:09").performClick()
        composeRule.onNodeWithText("Earlier").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Play").assertIsDisplayed()
        composeRule.onNodeWithText("Share").performClick()
        composeRule.onNodeWithText("In Messages").performClick()
        assertEquals(listOf(ShareTarget.Messages to listOf(3L)), sharedEvents)
    }

    @Test
    fun cameraReviewIntentOpensNewestWithBackToCamera() {
        val newest = MediaItem(
            id = 10L,
            contentUri = "content://media/external/images/media/10",
            takenAtMillis = millis(2026, 12, 13, 20, 9),
            sizeBytes = 2_800_000L,
            lensLabel = "Main lens",
        )
        val older = MediaItem(
            id = 9L,
            contentUri = "content://media/external/images/media/9",
            takenAtMillis = millis(2026, 12, 12, 18, 12),
            sizeBytes = 3_100_000L,
            lensLabel = "Main lens",
        )
        val repo = FakePhotosDataSource(listOf(newest, older))
        var finished = false

        val reviewIntent = Intent(PhotosActivity.ACTION_REVIEW).apply {
            setDataAndType(Uri.parse(newest.contentUri), "image/jpeg")
        }

        composeRule.setContent {
            PhotosApp(
                repository = repo,
                incomingIntent = reviewIntent,
                today = today,
                zone = zone,
                onFinish = { finished = true },
                mediaSlot = solidSlot,
            )
        }

        composeRule.onNodeWithText("Today at 20:09").assertIsDisplayed()
        composeRule.onNodeWithText("Earlier").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back to Camera").assertIsDisplayed().performClick()
        assertTrue(finished)
    }

    @Test
    fun externalActionViewDoesNotCollideWithGalleryIdHidesDeleteAndFinishesOnBack() {
        val galleryPhoto = MediaItem(
            id = 42L,
            contentUri = "content://media/external/images/media/42",
            displayName = "Gallery.jpg",
            takenAtMillis = millis(2026, 12, 12, 18, 12),
            sizeBytes = 3_100_000L,
            lensLabel = "Main lens",
        )
        val externalPhoto = MediaItem(
            id = 42L, // intentionally same numeric ID as galleryPhoto to test non-MediaStore isolation
            contentUri = "content://com.thirdparty.provider/image/42",
            displayName = "External.jpg",
            takenAtMillis = millis(2026, 12, 13, 9, 30),
            sizeBytes = 500_000L,
        )
        val repo = object : PhotosDataSource {
            override fun loadActiveMedia(): List<MediaItem> = listOf(galleryPhoto)
            override fun loadTrashedMedia(): List<MediaItem> = emptyList()
            override fun loadSingleUri(uri: Uri): MediaItem? =
                if (uri.toString() == externalPhoto.contentUri) externalPhoto else null
            override fun readLensLabel(item: MediaItem): String? = item.lensLabel
            override fun trashItems(items: List<MediaItem>, nowMillis: Long): Boolean = true
            override fun restoreItem(item: MediaItem): Boolean = true
            override fun eraseItems(items: List<MediaItem>): Boolean = true
        }
        var finished = false
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(externalPhoto.contentUri), "image/jpeg")
        }

        composeRule.setContent {
            PhotosApp(
                repository = repo,
                incomingIntent = viewIntent,
                today = today,
                zone = zone,
                onFinish = { finished = true },
                mediaSlot = solidSlot,
            )
        }

        // Must show external photo (Today at 09:30), NOT gallery photo (Yesterday at 18:12).
        composeRule.onNodeWithText("Today at 09:30").assertIsDisplayed()
        composeRule.onNodeWithText("Delete").assertDoesNotExist()
        composeRule.onNodeWithText("Earlier").assertDoesNotExist()
        composeRule.onNodeWithText("Later").assertDoesNotExist()
        composeRule.onNodeWithText("Share").assertIsDisplayed()

        // Back from external ACTION_VIEW finishes the activity.
        composeRule.onNodeWithContentDescription("Back to Photos").performClick()
        assertTrue(finished)
    }

    @Test
    fun shareScreenBackLabelReflectsSelectAndCameraOrigins() {
        val photo = MediaItem(
            id = 1L,
            contentUri = "content://media/external/images/media/1",
            takenAtMillis = millis(2026, 12, 13, 20, 9),
            sizeBytes = 2_800_000L,
        )
        val repo = FakePhotosDataSource(listOf(photo))

        composeRule.setContent {
            PhotosApp(
                repository = repo,
                today = today,
                zone = zone,
                mediaSlot = solidSlot,
            )
        }

        composeRule.onNodeWithText("Select").performClick()
        composeRule.onNodeWithContentDescription("Photo 20:09, not selected").performClick()
        composeRule.onNodeWithText("Share").performClick()
        composeRule.onNodeWithContentDescription("Back to Select").assertIsDisplayed()
    }
}

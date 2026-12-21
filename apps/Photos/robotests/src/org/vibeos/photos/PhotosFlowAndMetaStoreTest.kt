/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ApplicationProvider
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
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
        private var resume: VideoResumeState? = null

        override fun loadActiveMedia(): List<MediaItem> =
            items.values.filter { !it.isTrashed }

        override fun loadTrashedMedia(): List<MediaItem> =
            items.values.filter { it.isTrashed }

        override fun loadSingleUri(uri: Uri): MediaItem? =
            items.values.firstOrNull { it.contentUri == uri.toString() }

        override fun readLensLabel(item: MediaItem): String? = item.lensLabel

        override fun setFavorite(item: MediaItem, favorite: Boolean): Boolean {
            items[item.id]?.let {
                items[item.id] = it.copy(isFavorite = favorite)
                return true
            }
            return false
        }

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

        override fun loadLatestVideoResume(validIds: Set<Long>): VideoResumeState? =
            resume?.takeIf { it.itemId in validIds }

        override fun saveVideoResume(itemId: Long, positionSeconds: Int, durationSeconds: Int) {
            resume = if (positionSeconds > 0 && positionSeconds < durationSeconds) {
                VideoResumeState(itemId, positionSeconds, durationSeconds)
            } else {
                null
            }
        }
    }

    private val solidSlot: MediaSlot = { _, _, mod ->
        Box(mod.background(VibeTheme.colors.content.copy(alpha = VibeAlpha.Artwork)))
    }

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
    fun selectDeletePutBackTwoStepEraseAndVideoPlayerShareFlow() {
        val photo1 = MediaItem(
            id = 1L,
            contentUri = "content://media/external/images/media/1",
            displayName = "Photo 1",
            takenAtMillis = millis(2026, 12, 13, 20, 9),
            sizeBytes = 2_800_000L,
            lensLabel = "Main lens",
            bucketId = "cam",
            bucketName = "Camera",
        )
        val photo2 = MediaItem(
            id = 2L,
            contentUri = "content://media/external/images/media/2",
            displayName = "Photo 2",
            takenAtMillis = millis(2026, 12, 12, 18, 12),
            sizeBytes = 3_100_000L,
            lensLabel = "Main lens",
            bucketId = "cam",
            bucketName = "Camera",
        )
        val video1 = MediaItem(
            id = 3L,
            contentUri = "content://media/external/video/media/3",
            displayName = "Walkthrough.mp4",
            isVideo = true,
            takenAtMillis = millis(2026, 12, 12, 17, 40),
            sizeBytes = 48_000_000L,
            durationMillis = 42_000L,
            width = 1920,
            height = 1080,
            bucketId = "cam",
            bucketName = "Camera",
        )
        val repo = FakePhotosDataSource(listOf(photo1, photo2, video1))
        val sharedEvents = mutableListOf<Pair<ShareTarget, List<Long>>>()

        composeRule.setContent {
            PhotosApp(
                repository = repo,
                today = today,
                zone = zone,
                useRealVideoView = false,
                onShareIntent = { target, items -> sharedEvents += target to items.map { it.id } },
                mediaSlot = solidSlot,
            )
        }

        // Long-press Photo 1 to enter Select mode, select Photo 2 as well, then Delete 2.
        composeRule.waitUntil(3_000L) {
            composeRule.onAllNodesWithContentDescription("Photo 1").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Photo 1").performTouchInput { longClick() }
        composeRule.onNodeWithText("1 selected").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Photo 18:12, not selected").performClick()
        composeRule.onNodeWithText("Delete 2").assertIsDisplayed().performClick()
        composeRule.waitUntil(3_000L) {
            repo.loadTrashedMedia().size == 2 &&
                composeRule.onAllNodesWithText("Albums").fetchSemanticsNodes().isNotEmpty()
        }

        // Switch to Albums tab -> Trash -> Put back one item -> 2-step Erase the remaining one.
        composeRule.onNodeWithText("Albums").performClick()
        composeRule.onNodeWithText("Trash").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Erase deleted photos").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Photo 13 Dec").performClick()
        composeRule.onNodeWithText("Put back").assertIsDisplayed().performClick()
        composeRule.waitUntil(3_000L) {
            repo.loadTrashedMedia().size == 1 &&
                composeRule.onAllNodesWithText("Erase deleted photos").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("Erase deleted photos").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Erase 1 photo").assertIsDisplayed().performClick()
        composeRule.waitUntil(3_000L) {
            repo.loadTrashedMedia().isEmpty() &&
                composeRule.onAllNodesWithText("Videos").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(0, repo.loadTrashedMedia().size)

        // Open Videos album -> VideoLibrary -> VideoPlayer -> Speed cycle & Share.
        composeRule.onNodeWithText("Videos").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Walkthrough").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Now playing").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Play").assertIsDisplayed()
        composeRule.onNodeWithText("1080p").assertIsDisplayed()
        composeRule.onNodeWithText("Speed").performClick()
        composeRule.onNodeWithText("1.25×").assertIsDisplayed()
        composeRule.onNodeWithText("Share").performClick()
        composeRule.onNodeWithText("In Messages").performClick()
        assertEquals(listOf(ShareTarget.Messages to listOf(3L)), sharedEvents)
    }

    @Test
    fun photoViewFavoriteTogglesMediaStoreFlag() {
        val photo = MediaItem(
            id = 5L,
            contentUri = "content://media/external/images/media/5",
            displayName = "Cafe.jpg",
            takenAtMillis = millis(2026, 12, 13, 13, 2),
            sizeBytes = 2_000_000L,
            bucketId = "cam",
            bucketName = "Camera",
        )
        val repo = FakePhotosDataSource(listOf(photo))

        composeRule.setContent {
            PhotosApp(
                repository = repo,
                today = today,
                zone = zone,
                useRealVideoView = false,
                mediaSlot = solidSlot,
            )
        }

        composeRule.waitUntil(3_000L) {
            composeRule.onAllNodesWithContentDescription("Cafe.jpg").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Cafe.jpg").performClick()
        composeRule.onNodeWithContentDescription("Favorite").performClick()
        composeRule.waitUntil(3_000L) {
            repo.loadActiveMedia().first().isFavorite &&
                composeRule.onAllNodesWithContentDescription("Remove favorite").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(repo.loadActiveMedia().first().isFavorite)
        composeRule.onNodeWithContentDescription("Remove favorite").assertIsDisplayed()
    }

    @Test
    fun cameraReviewIntentOpensNewestWithBackToCamera() {
        val newest = MediaItem(
            id = 10L,
            contentUri = "content://media/external/images/media/10",
            displayName = "IMG_10.jpg",
            takenAtMillis = millis(2026, 12, 13, 20, 9),
            sizeBytes = 2_800_000L,
            lensLabel = "Main lens",
        )
        val older = MediaItem(
            id = 9L,
            contentUri = "content://media/external/images/media/9",
            displayName = "IMG_9.jpg",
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
                useRealVideoView = false,
                onFinish = { finished = true },
                mediaSlot = solidSlot,
            )
        }

        composeRule.waitUntil(3_000L) {
            composeRule.onAllNodesWithText("Sunday, December 13 · 8:09 PM · Main lens").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Sunday, December 13 · 8:09 PM · Main lens").assertIsDisplayed()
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
            id = 42L,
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
                useRealVideoView = false,
                onFinish = { finished = true },
                mediaSlot = solidSlot,
            )
        }

        composeRule.waitUntil(3_000L) {
            composeRule.onAllNodesWithText("Sunday, December 13 · 9:30 AM · 500 KB").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Sunday, December 13 · 9:30 AM · 500 KB").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Delete").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Share").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Back to Photos").performClick()
        assertTrue(finished)
    }

    @Test
    fun photoViewSupportsPinchDoubleTapPanBlocksDismissWhileZoomedAndResetsOnPhotoChange() {
        val photo1 = MediaItem(
            id = 101L,
            contentUri = "content://media/external/images/media/101",
            displayName = "IMG_101.jpg",
            takenAtMillis = millis(2026, 12, 13, 20, 9),
            width = 4000,
            height = 3000,
            sizeBytes = 3_200_000L,
            lensLabel = "Main lens",
        )
        val photo2 = MediaItem(
            id = 102L,
            contentUri = "content://media/external/images/media/102",
            displayName = "IMG_102.jpg",
            takenAtMillis = millis(2026, 12, 12, 18, 12),
            width = 4000,
            height = 3000,
            sizeBytes = 2_900_000L,
            lensLabel = "Main lens",
        )
        var activeItem by mutableStateOf(photo1)
        var latestTransform = PhotoZoomMath.ZoomTransform()
        var earlierCount = 0
        var laterCount = 0
        var dismissCount = 0

        composeRule.setContent {
            VibeTheme {
                PhotoViewScreen(
                    item = activeItem,
                    caption = PhotosFormatting.formatPhotoViewCaption(activeItem, today, zone),
                    hasEarlier = true,
                    hasLater = true,
                    onBack = { dismissCount++ },
                    onEarlier = {
                        earlierCount++
                        activeItem = photo2
                    },
                    onLater = {
                        laterCount++
                        activeItem = photo1
                    },
                    onTransformChanged = { latestTransform = it },
                    mediaSlot = solidSlot,
                )
            }
        }

        val viewport = composeRule.onNodeWithTag("photo_zoom_viewport")
        viewport.assertIsDisplayed()

        viewport.performTouchInput {
            val c = center
            pinch(
                start0 = Offset(c.x - 60f, c.y),
                end0 = Offset(c.x - 180f, c.y),
                start1 = Offset(c.x + 60f, c.y),
                end1 = Offset(c.x + 180f, c.y),
            )
        }
        composeRule.waitForIdle()
        assertTrue("Expected pinch to zoom in, got ${latestTransform.scale}", latestTransform.scale > 1.8f)

        val beforeDismiss = dismissCount
        viewport.performTouchInput {
            swipeDown(startY = top + 60f, endY = bottom - 40f, durationMillis = 150)
        }
        composeRule.waitForIdle()
        assertEquals("Dismiss must be disabled while zoomed", beforeDismiss, dismissCount)
        assertTrue("Should remain zoomed after vertical pan", latestTransform.isZoomed)

        viewport.performTouchInput { doubleClick(center) }
        composeRule.waitForIdle()
        assertEquals(1f, latestTransform.scale, 0.05f)
        assertFalse(latestTransform.isZoomed)

        viewport.performTouchInput { doubleClick(Offset(width * 0.75f, height * 0.25f)) }
        composeRule.waitForIdle()
        assertEquals(PhotoZoomMath.DOUBLE_TAP_SCALE, latestTransform.scale, 0.1f)
        assertTrue("Off-center right tap must shift image left", latestTransform.offsetX < -20f)

        composeRule.runOnIdle { activeItem = photo2 }
        composeRule.waitForIdle()
        assertEquals(1f, latestTransform.scale, 0.01f)
        assertEquals(0f, latestTransform.offsetX, 0.01f)
        assertEquals(0f, latestTransform.offsetY, 0.01f)

        viewport.performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertEquals(1, earlierCount)

        viewport.performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertEquals(1, laterCount)

        viewport.performTouchInput { swipeDown(startY = top + 30f, endY = bottom - 20f) }
        composeRule.waitForIdle()
        assertEquals(1, dismissCount)
    }

    @Test
    fun videoPlayerIsUnaffectedByPhotoZoomContainer() {
        val video = MediaItem(
            id = 201L,
            contentUri = "content://media/external/video/media/201",
            displayName = "Clip.mp4",
            isVideo = true,
            takenAtMillis = millis(2026, 12, 12, 17, 40),
            sizeBytes = 48_000_000L,
            durationMillis = 42_000L,
            width = 1920,
            height = 1080,
        )
        composeRule.setContent {
            VibeTheme {
                VideoPlayerScreen(
                    item = video,
                    useRealVideoView = false,
                    mediaSlot = solidSlot,
                )
            }
        }
        composeRule.onNodeWithTag("photo_zoom_viewport").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Play").assertIsDisplayed()
    }

    @Test
    fun legacyPhotosResumePrefsAndMetaDb_migrateOnceAndIdempotently() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

        // 1. Photos video resume SharedPreferences migration.
        ctx.getSharedPreferences(MediaStorePhotosRepository.PREFS_VIDEO_RESUME, android.content.Context.MODE_PRIVATE)
            .edit().clear().commit()
        ctx.getSharedPreferences(MediaStorePhotosRepository.LEGACY_PREFS_VIDEO_RESUME, android.content.Context.MODE_PRIVATE)
            .edit()
            .putLong("item_id", 99L)
            .putInt("position_sec", 42)
            .putInt("duration_sec", 120)
            .commit()
        val repo = MediaStorePhotosRepository(ctx)
        val resume = repo.loadLatestVideoResume(setOf(99L))!!
        assertEquals(99L, resume.itemId)
        assertEquals(42, resume.positionSeconds)
        assertTrue(
            ctx.getSharedPreferences(MediaStorePhotosRepository.LEGACY_PREFS_VIDEO_RESUME, android.content.Context.MODE_PRIVATE)
                .all.isEmpty(),
        )
        assertEquals(42, MediaStorePhotosRepository(ctx).loadLatestVideoResume(setOf(99L))!!.positionSeconds)

        // 2. PhotosDeletedMetaStore SQLite DB migration.
        ctx.deleteDatabase(PhotosDeletedMetaStore.DB_NAME)
        val legacyFile = ctx.getDatabasePath(PhotosDeletedMetaStore.LEGACY_DB_NAME)
        legacyFile.parentFile?.mkdirs()
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(legacyFile, null).use { db ->
            db.execSQL("CREATE TABLE deleted_meta (media_id INTEGER PRIMARY KEY, deleted_at_millis INTEGER NOT NULL)")
            db.execSQL("INSERT INTO deleted_meta (media_id, deleted_at_millis) VALUES (7, 1700000000000)")
            db.version = 1
        }
        PhotosDeletedMetaStore(ctx).use { store ->
            assertEquals(1700000000000L, store.loadAll()[7L])
        }
        assertFalse(legacyFile.exists())
        assertTrue(ctx.getDatabasePath(PhotosDeletedMetaStore.DB_NAME).exists())
    }
}

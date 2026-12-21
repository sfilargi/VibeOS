/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.net.InetAddress
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
class ListenRepositoryTest {

    private lateinit var repo: ListenRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        repo = ListenRepository(ListenDatabaseHelper(context, name = null))
    }

    @After
    fun tearDown() {
        repo.close()
    }

    @Test
    fun mergesEpisodesPreservingPositionSeenAndSoftDeleteState() {
        val feedId = repo.upsertFeed("https://cityarchive.example/feed", "City Archive")
        repo.mergeFeedEpisodes(
            feedId = feedId,
            feedTitle = "City Archive",
            episodes = listOf(
                ParsedEpisode("g1", "The buried river", "https://cityarchive.example/1.mp3", 1000L, 3480),
                ParsedEpisode("g2", "Winter canals", "https://cityarchive.example/2.mp3", 2000L, 2400),
            ),
        )

        val active = repo.listActiveEpisodes()
        assertEquals(2, active.size)
        assertEquals("Winter canals", active[0].title)
        assertTrue(active[0].isNew)

        val ep1 = active.first { it.guid == "g1" }
        repo.markEpisodeSeen(ep1.id)
        repo.updateEpisodePosition(ep1.id, 1860)
        repo.softDeleteEpisode(active.first { it.guid == "g2" }.id, deletedAtMillis = 5000L)

        // Re-fetching the same feed must not wipe position, read status, or soft-delete.
        repo.mergeFeedEpisodes(
            feedId = feedId,
            feedTitle = "City Archive",
            episodes = listOf(
                ParsedEpisode("g1", "The buried river", "https://cityarchive.example/1.mp3", 1000L, 3480),
                ParsedEpisode("g2", "Winter canals", "https://cityarchive.example/2.mp3", 2000L, 2400),
                ParsedEpisode("g3", "New bridge", "https://cityarchive.example/3.mp3", 3000L, 1800),
            ),
        )

        val afterMerge = repo.listActiveEpisodes()
        assertEquals(2, afterMerge.size)
        assertEquals(listOf("New bridge", "The buried river"), afterMerge.map { it.title })
        val mergedEp1 = afterMerge.first { it.guid == "g1" }
        assertFalse(mergedEp1.isNew)
        assertEquals(1860, mergedEp1.positionSeconds)
        assertEquals(1, repo.listDeletedEpisodes().size)
    }

    @Test
    fun albumPlayOnAndSoftDeletePutBackAndErase() {
        val album = Album(
            id = "/sdcard/Music/Field Notes",
            title = "Field Notes",
            artist = "Lena Hartmann Trio",
            year = 2019,
            playOn = true,
        )
        repo.setAlbumPlayOn(album, false)
        val (active1, deleted1) = repo.applyAlbumPrefs(listOf(album))
        assertEquals(1, active1.size)
        assertFalse(active1[0].playOn)
        assertTrue(deleted1.isEmpty())

        // 1-step soft Delete
        repo.softDeleteAlbum(active1[0], deletedAtMillis = 9000L)
        val (active2, deleted2) = repo.applyAlbumPrefs(listOf(album))
        assertTrue(active2.isEmpty())
        assertEquals(1, deleted2.size)

        // Put back restores it with Play on preference preserved
        repo.restoreAlbum(album.id)
        val (active3, deleted3) = repo.applyAlbumPrefs(listOf(album))
        assertEquals(1, active3.size)
        assertFalse(active3[0].playOn)
        assertTrue(deleted3.isEmpty())

        // 2-step permanent Erase
        repo.softDeleteAlbum(active3[0], deletedAtMillis = 9500L)
        assertEquals(1, repo.listAllDeletedItems(listOf(album)).size)
        val erased = repo.eraseAllDeleted()
        assertEquals(1, erased)
        assertTrue(repo.listAllDeletedItems().isEmpty())
    }

    @Test
    fun eraseLooseRootAlbumDeletesOnlyItsTracksAndPreservesSiblingAlbums() {
        val musicRoot = Files.createTempDirectory("vibe_listen_music").toFile()
        try {
            val looseTrack = File(musicRoot, "loose.mp3").apply { writeText("audio") }
            val siblingDir = File(musicRoot, "OtherAlbum").apply { mkdirs() }
            val siblingTrack = File(siblingDir, "01.mp3").apply { writeText("keep") }

            val looseAlbum = Album(
                id = musicRoot.absolutePath,
                title = "Music",
                artist = "Unknown",
                folderPath = musicRoot.absolutePath,
                tracks = listOf(
                    Track("t1", musicRoot.absolutePath, "Loose", 1, 60, looseTrack.absolutePath),
                ),
            )
            repo.softDeleteAlbum(looseAlbum, deletedAtMillis = 10_000L)

            val result = repo.eraseAllDeletedDetailed(listOf(looseAlbum), musicRoot = musicRoot)
            assertEquals(1, result.erasedCount)
            assertEquals(0, result.remainingAlbums)
            assertFalse("Loose track should be deleted", looseTrack.exists())
            assertTrue("Music root must never be deleted", musicRoot.isDirectory)
            assertTrue("Sibling album directory must remain intact", siblingDir.isDirectory)
            assertTrue("Sibling album track must remain intact", siblingTrack.isFile)
        } finally {
            musicRoot.deleteRecursively()
        }
    }

    @Test
    fun sanitizeFileNameAndSsrfAddressChecksBlockTraversalAndPrivateIps() {
        assertEquals("podcast", PodcastFetcher.sanitizeFileName(".."))
        assertEquals("podcast", PodcastFetcher.sanitizeFileName("."))
        assertFalse(PodcastFetcher.sanitizeFileName("../etc/passwd").contains(".."))
        assertFalse(PodcastFetcher.sanitizeFileName("foo/../../bar").contains("/"))

        assertFalse(PodcastFetcher.isAllowedPublicAddress(InetAddress.getByName("127.0.0.1")))
        assertFalse(PodcastFetcher.isAllowedPublicAddress(InetAddress.getByName("10.0.0.1")))
        assertFalse(PodcastFetcher.isAllowedPublicAddress(InetAddress.getByName("192.168.1.1")))
        assertFalse(PodcastFetcher.isAllowedPublicAddress(InetAddress.getByName("169.254.169.254")))
        assertFalse(PodcastFetcher.isAllowedPublicAddress(InetAddress.getByName("100.64.0.1")))
        assertFalse(PodcastFetcher.isAllowedPublicAddress(InetAddress.getByName("::1")))
        assertFalse(PodcastFetcher.isAllowedPublicAddress(InetAddress.getByName("fc00::1")))
        assertTrue(PodcastFetcher.isAllowedPublicAddress(InetAddress.getByName("93.184.216.34")))
    }

    @Test
    fun legacyListenDbAndChannel_migrateOnceAndIdempotently() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()

        // 1. ListenDatabaseHelper SQLite DB migration.
        ctx.deleteDatabase(ListenDatabaseHelper.DATABASE_NAME)
        val legacyFile = ctx.getDatabasePath(ListenDatabaseHelper.LEGACY_DATABASE_NAME)
        legacyFile.parentFile?.mkdirs()
        ListenDatabaseHelper(ctx, ListenDatabaseHelper.LEGACY_DATABASE_NAME).use { it.writableDatabase }
        assertTrue(legacyFile.exists())
        ListenDatabaseHelper(ctx).use { it.readableDatabase }
        assertFalse(legacyFile.exists())
        assertTrue(ctx.getDatabasePath(ListenDatabaseHelper.DATABASE_NAME).exists())

        // 2. ListenPlaybackService notification channel migration.
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java)!!
        nm.deleteNotificationChannel(ListenPlaybackService.CHANNEL_ID)
        nm.createNotificationChannel(
            android.app.NotificationChannel(
                ListenPlaybackService.LEGACY_CHANNEL_ID,
                "Playback",
                android.app.NotificationManager.IMPORTANCE_MIN,
            ),
        )
        ListenPlaybackService.ensureNotificationChannel(ctx)
        assertNull(nm.getNotificationChannel(ListenPlaybackService.LEGACY_CHANNEL_ID))
        assertEquals(
            android.app.NotificationManager.IMPORTANCE_MIN,
            nm.getNotificationChannel(ListenPlaybackService.CHANNEL_ID)!!.importance,
        )
        ListenPlaybackService.ensureNotificationChannel(ctx)
        assertNull(nm.getNotificationChannel(ListenPlaybackService.LEGACY_CHANNEL_ID))
    }
}

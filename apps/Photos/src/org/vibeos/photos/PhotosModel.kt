/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

/**
 * A single photo or video in MediaStore (or opened via VIEW / REVIEW).
 * Pure JVM data model with zero Android dependencies so formatting and grouping logic
 * can be unit-tested on the host.
 */
data class MediaItem(
    val id: Long,
    val contentUri: String,
    val displayName: String = "",
    val mimeType: String = "image/jpeg",
    val isVideo: Boolean = false,
    val takenAtMillis: Long,
    val sizeBytes: Long = 0L,
    val durationMillis: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val lensLabel: String? = null,
    val isTrashed: Boolean = false,
    val deletedAtMillis: Long? = null,
) {
    /** Display aspect ratio (width / height), falling back to 4:3 when dimensions are absent. */
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) {
            (width.toFloat() / height.toFloat()).coerceIn(0.4f, 2.5f)
        } else {
            4f / 3f
        }
}

/** A day section in the Photos grid or Deleted grid. */
data class DayGroup(
    val label: String,
    val items: List<MediaItem>,
)

/** Fixed share destinations (no ranked targets, no suggested people). */
enum class ShareTarget(
    val title: String,
    val subtitle: String,
    val targetPackage: String,
) {
    Messages(
        title = "In Messages",
        subtitle = "To a person, in a new message",
        targetPackage = "org.vibeos.messages",
    ),
    Mail(
        title = "In Mail",
        subtitle = "As an attachment to a new mail",
        targetPackage = "org.vibeos.mail",
    ),
    Files(
        title = "In Files",
        subtitle = "A copy in a folder you choose",
        targetPackage = "org.vibeos.files",
    ),
}

/** Navigation screens inside RamsPhotos. */
sealed interface PhotosRoute {
    data object Grid : PhotosRoute
    data object Select : PhotosRoute
    data class Detail(
        val itemId: Long,
        val fromCamera: Boolean = false,
        val externalItem: MediaItem? = null,
    ) : PhotosRoute
    data class Share(
        val itemIds: List<Long>,
        val returnToDetailId: Long? = null,
        val returnFromCamera: Boolean = false,
        val externalItem: MediaItem? = null,
    ) : PhotosRoute
    data object Deleted : PhotosRoute
    data class DeletedDetail(val itemId: Long) : PhotosRoute
    data object Erase : PhotosRoute
}

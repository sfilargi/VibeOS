/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

/**
 * Internal ContentProvider serving:
 *  - `content://org.vibeos.messages.mmsfile/pdu/<name>` -> `cacheDir/mms/<name>` (ephemeral MmsService PDUs)
 *  - `content://org.vibeos.messages.mmsfile/outbox/<name>` -> `filesDir/mms_outbox/<name>` (persisted offline outgoing MMS PDUs)
 *  - `content://org.vibeos.messages.mmsfile/attachment/<name>` -> `filesDir/mms_attachments/<name>`
 *    (for viewing received MMS images/files in RamsPhotos or RamsFiles with URI grant).
 */
class MmsFileProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        val file = resolveFile(uri) ?: return null
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(cols, 1)
        val row = Array<Any?>(cols.size) { i ->
            when (cols[i]) {
                OpenableColumns.DISPLAY_NAME -> file.name
                OpenableColumns.SIZE -> file.length()
                else -> null
            }
        }
        cursor.addRow(row)
        return cursor
    }

    override fun getType(uri: Uri): String {
        val name = uri.lastPathSegment?.lowercase() ?: return "application/octet-stream"
        return when {
            name.endsWith(".pdu") -> "application/vnd.wap.mms-message"
            name.endsWith(".jpg") || name.endsWith(".jpeg") -> "image/jpeg"
            name.endsWith(".png") -> "image/png"
            name.endsWith(".gif") -> "image/gif"
            name.endsWith(".webp") -> "image/webp"
            name.endsWith(".mp4") -> "video/mp4"
            name.endsWith(".3gp") -> "video/3gpp"
            name.endsWith(".pdf") -> "application/pdf"
            name.endsWith(".txt") -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val file = resolveFile(uri) ?: throw FileNotFoundException("Invalid MMS file URI: $uri")
        val parent = file.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val pfdMode = ParcelFileDescriptor.parseMode(mode)
        return ParcelFileDescriptor.open(file, pfdMode)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        val file = resolveFile(uri) ?: return 0
        return if (file.delete()) 1 else 0
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private fun resolveFile(uri: Uri): File? {
        val ctx = context ?: return null
        val segments = uri.pathSegments
        if (segments.size != 2) return null
        val kind = segments[0]
        val name = segments[1]
        if (name.isBlank() || name.contains('/') || name.contains('\\') || name == "." || name == "..") {
            return null
        }
        val baseDir = when (kind) {
            PATH_PDU -> pduDir(ctx)
            PATH_OUTBOX -> outboxDir(ctx)
            PATH_ATTACHMENT -> attachmentDir(ctx)
            else -> return null
        }
        val candidate = File(baseDir, name).canonicalFile
        val canonicalBase = baseDir.canonicalFile
        if (candidate.parentFile != canonicalBase) return null
        return candidate
    }

    companion object {
        const val AUTHORITY = "org.vibeos.messages.mmsfile"
        const val PATH_PDU = "pdu"
        const val PATH_OUTBOX = "outbox"
        const val PATH_ATTACHMENT = "attachment"

        fun pduDir(context: Context): File = File(context.cacheDir, "mms").apply { mkdirs() }
        fun outboxDir(context: Context): File = File(context.filesDir, "mms_outbox").apply { mkdirs() }
        fun attachmentDir(context: Context): File = File(context.filesDir, "mms_attachments").apply { mkdirs() }
        fun deletedPartsDir(context: Context): File = File(context.filesDir, "deleted_mms_parts").apply { mkdirs() }

        fun pduUri(fileName: String): Uri =
            Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(PATH_PDU).appendPath(fileName).build()

        fun outboxUri(fileName: String): Uri =
            Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(PATH_OUTBOX).appendPath(fileName).build()

        fun attachmentUri(fileName: String): Uri =
            Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(PATH_ATTACHMENT).appendPath(fileName).build()

        /**
         * Creates an empty JPEG scratch file in [attachmentDir] and returns its `content://` URI
         * for `MediaStore.ACTION_IMAGE_CAPTURE` (`MediaStore.EXTRA_OUTPUT`), following AOSP
         * Messaging's `MediaScratchFileProvider.buildMediaScratchSpaceUri`
         * (`packages/apps/Messaging/src/com/android/messaging/datamodel/MediaScratchFileProvider.java:68-75`).
         */
        fun createCameraCaptureUri(context: Context): Uri {
            val fileName = "camera_${System.currentTimeMillis()}_${UUID.randomUUID()}.jpg"
            val file = File(attachmentDir(context), fileName)
            if (!file.exists()) {
                file.createNewFile()
            }
            return attachmentUri(fileName)
        }
    }
}

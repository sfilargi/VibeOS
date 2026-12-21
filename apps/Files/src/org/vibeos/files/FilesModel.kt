/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.files

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Pure-Kotlin data models, sorting, validation, MIME/viewer classification, and British-English
 * formatting for VibeFiles. Holds zero Android or Compose imports so `./vos test` executes this
 * production logic directly on the host JVM.
 */

/** Built-in viewer kinds that VibeFiles renders directly ("Opens in Files"). */
enum class InternalViewerKind {
    Pdf,
    Image,
    Text,
}

/** How a file can be opened on this phone. */
sealed class OpenCapability {
    data class Internal(val kind: InternalViewerKind) : OpenCapability()
    data class External(val appLabel: String) : OpenCapability()
    data object None : OpenCapability()

    val canOpen: Boolean
        get() = this !is None

    val stateDescription: String
        get() = when (this) {
            is Internal -> "Opens in Files"
            is External -> "Opens in $appLabel"
            is None -> "No app on this phone opens it"
        }
}

/** A visible folder or file under external storage (`/storage/emulated/0`). */
data class FileEntry(
    val relativePath: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val parentRelativePath: String = FilesFormatting.parentPathOf(relativePath),
    val folderCount: Int = 0,
    val fileCount: Int = 0,
    val appNote: String? = null,
    val originInfo: String? = null,
) {
    /** Display name of the containing folder ("Files" for top-level entries). */
    val parentDisplayName: String
        get() = FilesFormatting.displayNameOfFolder(parentRelativePath)
}

/** A soft-deleted file or folder stored in `.VibeDeleted/` until Put back or 2-step Erase. */
data class DeletedEntry(
    val id: String,
    val name: String,
    val isDirectory: Boolean,
    val originalRelativePath: String,
    val originalParentPath: String,
    val sizeBytes: Long,
    val deletedAtMs: Long,
    val trashFileName: String,
    val originInfo: String? = null,
    val descendantOrigins: Map<String, String> = emptyMap(),
) {
    val originalParentDisplayName: String
        get() = FilesFormatting.displayNameOfFolder(originalParentPath)
}

/** Flat folder destination entry shown on the Move and Copy pages. */
data class FolderDestination(
    val relativePath: String,
    val name: String,
    val locationLabel: String,
    val isCurrentLocation: Boolean,
)

/** Available and total bytes on external storage. */
data class StorageSummary(
    val freeBytes: Long,
    val totalBytes: Long,
)

/** Validation result for a new folder or rename input. */
sealed class NameValidation {
    data object Valid : NameValidation()
    data object Empty : NameValidation()
    data class Invalid(val message: String) : NameValidation()
}

/** Top-level categories shown on the v5 FilesHome screen. */
enum class FileCategory(val title: String) {
    Downloads("Downloads"),
    Images("Images"),
    Videos("Videos"),
    Audio("Audio"),
    Documents("Documents"),
    Apps("Apps"),
}

/** Sort order cycled by the FilesBrowse `Sort: <Order>` pill button. */
enum class FilesSortOrder(val label: String) {
    Date("Date"),
    Name("Name"),
    Size("Size"),
    ;

    fun next(): FilesSortOrder = when (this) {
        Date -> Name
        Name -> Size
        Size -> Date
    }
}

/** Visual glyph kind for a file or folder row, mapped to `VibeIcons` in the UI layer. */
enum class FileIconKind {
    Folder,
    Image,
    Video,
    Audio,
    Archive,
    Document,
    App,
}

/** Aggregate byte size and file count for one [FileCategory] tile on FilesHome. */
data class CategorySummary(
    val category: FileCategory,
    val sizeBytes: Long,
    val itemCount: Int,
)

/** Real filesystem overview rendered on FilesHome: 6 categories plus recent files. */
data class HomeOverview(
    val categories: List<CategorySummary>,
    val recentFiles: List<FileEntry>,
)

object FilesFormatting {
    const val ROOT_TITLE = "Files"
    const val TRASH_DIR_NAME = ".VibeDeleted"
    // Legacy r36 trash folder name migrated once to TRASH_DIR_NAME on first repository access.
    const val LEGACY_TRASH_DIR_NAME = ".RamsDeleted"

    private val MONTHS = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
    )

    private val TEXT_EXTENSIONS = setOf(
        "txt", "md", "markdown", "csv", "tsv", "json", "xml", "log",
        "yaml", "yml", "ini", "conf", "cfg", "properties",
        "kt", "java", "py", "sh", "c", "h", "cpp", "rs", "go", "js", "ts", "css", "html", "htm",
    )

    private val IMAGE_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "dng", "avif",
    )

    private val VIDEO_EXTENSIONS = setOf(
        "mp4", "m4v", "webm", "mkv", "mov", "avi", "3gp", "ts",
    )

    private val AUDIO_EXTENSIONS = setOf(
        "mp3", "ogg", "opus", "flac", "wav", "m4a", "aac", "wma", "amr",
    )

    private val ARCHIVE_EXTENSIONS = setOf(
        "zip", "tar", "gz", "tgz", "bz2", "xz", "7z", "rar",
    )

    private val DOCUMENT_EXTENSIONS = TEXT_EXTENSIONS + setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf", "epub",
    )

    private val APP_EXTENSIONS = setOf("apk", "apkm", "apks", "xapk")

    /** Normalizes a relative path (no leading/trailing slashes; empty string means root). */
    fun normalizeRelativePath(path: String): String =
        path.replace('\\', '/')
            .trim('/')
            .split('/')
            .filter { it.isNotEmpty() && it != "." }
            .joinToString("/")

    /** Parent relative path of [relativePath] (empty string for top-level items or root). */
    fun parentPathOf(relativePath: String): String {
        val norm = normalizeRelativePath(relativePath)
        val slash = norm.lastIndexOf('/')
        return if (slash < 0) "" else norm.substring(0, slash)
    }

    /** Display title for a folder path ("Files" for root, leaf name otherwise). */
    fun displayNameOfFolder(relativePath: String): String {
        val norm = normalizeRelativePath(relativePath)
        if (norm.isEmpty()) return ROOT_TITLE
        val slash = norm.lastIndexOf('/')
        return if (slash < 0) norm else norm.substring(slash + 1)
    }

    /** Formats a count with US/UK comma thousands separators (e.g. `1,206`). */
    fun formatNumber(count: Int): String = String.format(Locale.US, "%,d", count)

    /** Formats a count with singular/plural noun (e.g. `1 file`, `1,206 files`). */
    fun formatCount(count: Int, singular: String, plural: String): String =
        "${formatNumber(count)} ${if (count == 1) singular else plural}"

    /**
     * Formats a byte count into tabular VibeOS strings matching `mockup/apps/Files.kt`:
     * `"4 KB"`, `"86 KB"`, `"1.1 MB"`, `"2.4 MB"`, `"24 MB"`, `"3.8 GB"`, `"11.4 GB"`, `"87 GB"`.
     */
    fun formatSize(bytes: Long): String {
        val safe = max(0L, bytes)
        if (safe < 1_000L) return "$safe B"
        if (safe < 1_000_000L) {
            val kb = max(1L, (safe / 1_000.0).roundToLong())
            return if (kb >= 1_000L) "1.0 MB" else "$kb KB"
        }
        if (safe < 1_000_000_000L) {
            val mb = safe / 1_000_000.0
            if (mb >= 999.5) return "1.0 GB"
            return if (mb < 10.0) {
                String.format(Locale.US, "%.1f MB", mb)
            } else {
                "${mb.roundToLong()} MB"
            }
        }
        val gb = safe / 1_000_000_000.0
        return if (gb < 20.0) {
            val roundedTenth = (gb * 10.0).roundToLong()
            if (roundedTenth % 10L == 0L && gb >= 10.0) {
                "${roundedTenth / 10L} GB"
            } else {
                String.format(Locale.US, "%.1f GB", roundedTenth / 10.0)
            }
        } else {
            "${gb.roundToLong()} GB"
        }
    }

    /** Footer free-space summary on the top Files screen (e.g. `"87 GB free of 128 GB"`). */
    fun formatStorageFree(summary: StorageSummary): String {
        val freeText = formatWholeStorageSize(summary.freeBytes)
        val totalText = formatWholeStorageSize(summary.totalBytes)
        return "$freeText free of $totalText"
    }

    /** v5 FilesHome storage usage line (e.g. `"64 GB used of 128 GB"`). */
    fun formatStorageUsed(summary: StorageSummary): String {
        val usedBytes = (summary.totalBytes - summary.freeBytes).coerceAtLeast(0L)
        return "${formatWholeStorageSize(usedBytes)} used of ${formatWholeStorageSize(summary.totalBytes)}"
    }

    /** Used fraction in `0f..1f` for the FilesHome storage bar. */
    fun storageUsedFraction(summary: StorageSummary): Float {
        if (summary.totalBytes <= 0L) return 0f
        val usedBytes = (summary.totalBytes - summary.freeBytes).coerceAtLeast(0L)
        return (usedBytes.toFloat() / summary.totalBytes.toFloat()).coerceIn(0f, 1f)
    }

    /** Category tile size label (`"1.4 GB"`, `"14 GB"`, `"9 GB"`, `"3 GB"`, `"0 B"`). */
    fun formatCategorySize(bytes: Long): String {
        val safe = max(0L, bytes)
        if (safe >= 1_000_000_000L) {
            val gb = safe / 1_000_000_000.0
            val roundedTenth = (gb * 10.0).roundToLong()
            if (roundedTenth % 10L == 0L) {
                return "${roundedTenth / 10L} GB"
            }
            if (gb < 20.0) {
                return String.format(Locale.US, "%.1f GB", roundedTenth / 10.0)
            }
            return "${gb.roundToLong()} GB"
        }
        return formatSize(safe)
    }

    /** FilesBrowse top summary line (e.g. `"12 items · 1.4 GB"`). */
    fun formatBrowseSummary(itemCount: Int, totalBytes: Long): String =
        "${formatCount(itemCount, "item", "items")} · ${formatSize(totalBytes)}"

    /** Short v5 row date (`"Today"`, `"Mon"`..`"Sun"` within 6 days, or `"Dec 10"`). */
    fun formatShortDate(
        epochMs: Long,
        nowMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val dt = Instant.ofEpochMilli(epochMs).atZone(zoneId)
        val now = Instant.ofEpochMilli(nowMs).atZone(zoneId)
        val date = dt.toLocalDate()
        val today = now.toLocalDate()
        val daysAgo = ChronoUnit.DAYS.between(date, today)
        return when {
            daysAgo == 0L -> "Today"
            daysAgo in 1L..6L -> when (date.dayOfWeek) {
                DayOfWeek.MONDAY -> "Mon"
                DayOfWeek.TUESDAY -> "Tue"
                DayOfWeek.WEDNESDAY -> "Wed"
                DayOfWeek.THURSDAY -> "Thu"
                DayOfWeek.FRIDAY -> "Fri"
                DayOfWeek.SATURDAY -> "Sat"
                DayOfWeek.SUNDAY -> "Sun"
            }
            else -> "${MONTHS[dt.monthValue - 1]} ${dt.dayOfMonth}"
        }
    }

    /** FilesHome recent-file subtitle (`"Downloads · 240 KB · Today"`). */
    fun formatRecentSubtitle(
        entry: FileEntry,
        nowMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val folder = if (entry.parentRelativePath.isEmpty()) ROOT_TITLE else entry.parentDisplayName
        return "$folder · ${formatSize(entry.sizeBytes)} · ${formatShortDate(entry.lastModifiedMs, nowMs, zoneId)}"
    }

    /** FilesBrowse row subtitle (`"240 KB · Today"` for files; counts/size for folders). */
    fun formatBrowseSubtitle(
        entry: FileEntry,
        nowMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        if (entry.isDirectory) {
            val counts = formatFolderCounts(entry.folderCount, entry.fileCount)
            return when {
                entry.sizeBytes > 0L -> "$counts · ${formatSize(entry.sizeBytes)}"
                !entry.appNote.isNullOrBlank() -> "$counts · ${entry.appNote}"
                else -> counts
            }
        }
        return "${formatSize(entry.sizeBytes)} · ${formatShortDate(entry.lastModifiedMs, nowMs, zoneId)}"
    }

    /** Classifies a file into its primary non-Downloads category, or null if uncategorised. */
    fun classifyFileCategory(fileName: String): FileCategory? = when (extensionOf(fileName)) {
        in IMAGE_EXTENSIONS -> FileCategory.Images
        in VIDEO_EXTENSIONS -> FileCategory.Videos
        in AUDIO_EXTENSIONS -> FileCategory.Audio
        in APP_EXTENSIONS -> FileCategory.Apps
        in DOCUMENT_EXTENSIONS -> FileCategory.Documents
        else -> null
    }

    /** Maps a [FileEntry] to its visual [FileIconKind]. */
    fun iconKindFor(entry: FileEntry): FileIconKind {
        if (entry.isDirectory) return FileIconKind.Folder
        return iconKindForName(entry.name)
    }

    /** Maps a filename to its visual [FileIconKind]. */
    fun iconKindForName(fileName: String): FileIconKind = when (extensionOf(fileName)) {
        in IMAGE_EXTENSIONS -> FileIconKind.Image
        in VIDEO_EXTENSIONS -> FileIconKind.Video
        in AUDIO_EXTENSIONS -> FileIconKind.Audio
        in ARCHIVE_EXTENSIONS -> FileIconKind.Archive
        in APP_EXTENSIONS -> FileIconKind.App
        else -> FileIconKind.Document
    }

    /** Sorts browse entries with directories first, then ordered by [sortOrder]. */
    fun sortBrowseEntries(entries: List<FileEntry>, sortOrder: FilesSortOrder): List<FileEntry> {
        val nameOrder = Comparator<FileEntry> { a, b ->
            val ci = a.name.compareTo(b.name, ignoreCase = true)
            if (ci != 0) ci else a.name.compareTo(b.name)
        }
        val comparator = when (sortOrder) {
            FilesSortOrder.Date -> Comparator<FileEntry> { a, b ->
                val dirCmp = b.isDirectory.compareTo(a.isDirectory)
                if (dirCmp != 0) return@Comparator dirCmp
                val timeCmp = b.lastModifiedMs.compareTo(a.lastModifiedMs)
                if (timeCmp != 0) timeCmp else nameOrder.compare(a, b)
            }
            FilesSortOrder.Name -> Comparator<FileEntry> { a, b ->
                val dirCmp = b.isDirectory.compareTo(a.isDirectory)
                if (dirCmp != 0) dirCmp else nameOrder.compare(a, b)
            }
            FilesSortOrder.Size -> Comparator<FileEntry> { a, b ->
                val dirCmp = b.isDirectory.compareTo(a.isDirectory)
                if (dirCmp != 0) return@Comparator dirCmp
                val sizeCmp = b.sizeBytes.compareTo(a.sizeBytes)
                if (sizeCmp != 0) sizeCmp else nameOrder.compare(a, b)
            }
        }
        return entries.sortedWith(comparator)
    }

    private fun formatWholeStorageSize(bytes: Long): String {
        val safe = max(0L, bytes)
        return if (safe >= 1_000_000_000L) {
            val gb = safe / 1_000_000_000.0
            if (gb >= 10.0) "${gb.roundToLong()} GB" else formatSize(safe)
        } else {
            formatSize(safe)
        }
    }

    /** Folder contents count summary (`"No files"`, `"2 folders, 5 files"`, `"14 files"`). */
    fun formatFolderCounts(folders: Int, files: Int): String = when {
        folders <= 0 && files <= 0 -> "No files"
        folders > 0 && files > 0 ->
            "${formatCount(folders, "folder", "folders")}, ${formatCount(files, "file", "files")}"
        folders > 0 -> formatCount(folders, "folder", "folders")
        else -> formatCount(files, "file", "files")
    }

    /** Folder list subtitle joining contents count with optional app-usage note. */
    fun formatFolderSubtitle(folders: Int, files: Int, appNote: String?): String {
        val counts = formatFolderCounts(folders, files)
        return if (appNote.isNullOrBlank()) counts else "$counts  ·  $appNote"
    }

    /** Well-known top-level folder app-usage note (shown on top Files list). */
    fun wellKnownAppNote(relativePath: String): String? {
        val norm = normalizeRelativePath(relativePath)
        if (norm.contains('/')) return null
        return when (norm) {
            "Downloads", "Download" -> "Browser saves here"
            "Mail" -> "Mail keeps attachments here"
            "Music" -> "Listen plays these"
            "Photos", "DCIM", "Pictures" -> "Photos shows these"
            "Podcasts" -> "Listen plays these"
            else -> null
        }
    }

    /** Folder fact-row kind label on a file's detail page. */
    fun folderFactKind(parentRelativePath: String): String {
        val norm = normalizeRelativePath(parentRelativePath)
        return when (norm) {
            "Mail" -> "Folder, where Mail keeps attachments"
            "Downloads", "Download" -> "Folder, where Browser saves files"
            "Music" -> "Folder, where Listen plays music"
            "Photos", "DCIM", "Pictures" -> "Folder, where Photos shows pictures"
            "Podcasts" -> "Folder, where Listen plays podcasts"
            else -> "Folder"
        }
    }

    /** Formats a file modification timestamp (`"Today at 19:52"`, `"Yesterday at 18:20"`, `"3 Nov"`). */
    fun formatTimestamp(
        epochMs: Long,
        nowMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        shortYesterday: Boolean = false,
    ): String {
        val dt = Instant.ofEpochMilli(epochMs).atZone(zoneId)
        val now = Instant.ofEpochMilli(nowMs).atZone(zoneId)
        val hhmm = String.format(Locale.US, "%02d:%02d", dt.hour, dt.minute)
        val date = dt.toLocalDate()
        val today = now.toLocalDate()
        return when {
            date.isEqual(today) -> "Today at $hhmm"
            date.isEqual(today.minusDays(1)) -> if (shortYesterday) "Yesterday" else "Yesterday at $hhmm"
            else -> "${dt.dayOfMonth} ${MONTHS[dt.monthValue - 1]}"
        }
    }

    /** Formats the deletion timestamp for a deleted file's head line. */
    fun formatDeletedHeadLine(
        deletedAtMs: Long,
        nowMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val dt = Instant.ofEpochMilli(deletedAtMs).atZone(zoneId)
        val now = Instant.ofEpochMilli(nowMs).atZone(zoneId)
        val hhmm = String.format(Locale.US, "%02d:%02d", dt.hour, dt.minute)
        val date = dt.toLocalDate()
        val today = now.toLocalDate()
        val whenText = when {
            date.isEqual(today) -> "today at $hhmm"
            date.isEqual(today.minusDays(1)) -> "yesterday at $hhmm"
            else -> "on ${dt.dayOfMonth} ${MONTHS[dt.monthValue - 1]} at $hhmm"
        }
        return "Deleted $whenText. Kept here until erased."
    }

    /** Subtitle for a row in the Deleted list (`"Today at 20:14, from Downloads"`). */
    fun formatDeletedRowSubtitle(
        entry: DeletedEntry,
        nowMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val whenText = formatTimestamp(entry.deletedAtMs, nowMs, zoneId, shortYesterday = true)
        return "$whenText, from ${entry.originalParentDisplayName}"
    }

    /** Subtitle on the root `Deleted` PageRow (`"4 files, 2.6 MB, kept until you erase them"`). */
    fun formatDeletedPageRowSubtitle(count: Int, totalBytes: Long): String {
        val countText = formatCount(count, "file", "files")
        return "$countText, ${formatSize(totalBytes)}, kept until you erase them"
    }

    /** Subtitle on the `Erase deleted files` PageRow (`"All 4, 2.6 MB, for good"`). */
    fun formatErasePageRowSubtitle(count: Int, totalBytes: Long): String {
        val prefix = if (count == 1) "1 file" else "All ${formatNumber(count)}"
        return "$prefix, ${formatSize(totalBytes)}, for good"
    }

    /** Plain-English body copy on the step-2 Erase confirmation screen. */
    fun formatEraseBody(count: Int, totalBytes: Long): String {
        val subject = if (count == 1) {
            "The file in Deleted, ${formatSize(totalBytes)}, is"
        } else {
            "The ${formatNumber(count)} files in Deleted, ${formatSize(totalBytes)}, are"
        }
        return "$subject erased from this phone. It cannot be undone. " +
            "Copies you shared stay where you sent them."
    }

    /** Filled red main button label on the step-2 Erase screen (`"Erase 4 files"`). */
    fun formatEraseButtonLabel(count: Int): String =
        if (count == 1) "Erase 1 file" else "Erase ${formatNumber(count)} files"

    /** Summary line on the Move / Copy page (`"3 files, 6.1 MB, now in Documents."`). */
    fun formatMoveCopySummary(
        items: List<FileEntry>,
        currentFolderName: String,
    ): String {
        val totalBytes = items.sumOf { it.sizeBytes }
        val countWord = if (items.all { !it.isDirectory }) {
            formatCount(items.size, "file", "files")
        } else if (items.all { it.isDirectory }) {
            formatCount(items.size, "folder", "folders")
        } else {
            formatCount(items.size, "item", "items")
        }
        return "$countWord, ${formatSize(totalBytes)}, now in $currentFolderName."
    }

    /** Summary line when saving shared files into a chosen folder (`ACTION_SEND` / `SEND_MULTIPLE`). */
    fun formatSaveSharedSummary(count: Int, totalBytes: Long): String {
        val countWord = formatCount(count, "file", "files")
        val copyWord = if (count == 1) "a copy" else "copies"
        return if (totalBytes > 0L) {
            "$countWord, ${formatSize(totalBytes)}. Choose a folder for $copyWord."
        } else {
            "$countWord. Choose a folder for $copyWord."
        }
    }

    /** Computes aspect-preserving PDF render dimensions bounded by [maxWidth] x [maxHeight]. */
    fun computePdfRenderSize(
        pageWidth: Int,
        pageHeight: Int,
        maxWidth: Int = 1128,
        maxHeight: Int = 2400,
    ): Pair<Int, Int> {
        val w = pageWidth.coerceAtLeast(1).toFloat()
        val h = pageHeight.coerceAtLeast(1).toFloat()
        val scale = minOf(maxWidth.toFloat() / w, maxHeight.toFloat() / h)
        val targetW = (w * scale).roundToLong().toInt().coerceIn(1, maxWidth)
        val targetH = (h * scale).roundToLong().toInt().coerceIn(1, maxHeight)
        return targetW to targetH
    }

    /** Summary line on the Share page (`"A copy of Icon sheet v4.pdf, 2.4 MB. The file stays here."`). */
    fun formatShareSummary(items: List<FileEntry>): String {
        if (items.size == 1) {
            val item = items.first()
            return "A copy of ${item.name}, ${formatSize(item.sizeBytes)}. The file stays here."
        }
        val totalBytes = items.sumOf { it.sizeBytes }
        return "A copy of ${formatCount(items.size, "file", "files")}, ${formatSize(totalBytes)}. " +
            "The files stay here."
    }

    /** Summary line on a file's state head (`"2.4 MB  ·  Opens in Files"`). */
    fun formatFileHeadState(sizeBytes: Long, capability: OpenCapability): String =
        "${formatSize(sizeBytes)}  ·  ${capability.stateDescription}"

    /** "Rename this folder" row subtitle (`"Now called Documents, in Files"`). */
    fun formatRenameFolderSubtitle(folderName: String, parentName: String): String =
        "Now called $folderName, in $parentName"

    /** Sorts entries into `(folders, files)`, each ordered A–Z by name as written. */
    fun sortEntries(entries: List<FileEntry>): Pair<List<FileEntry>, List<FileEntry>> {
        val nameOrder = Comparator<FileEntry> { a, b ->
            val ci = a.name.compareTo(b.name, ignoreCase = true)
            if (ci != 0) ci else a.name.compareTo(b.name)
        }
        val folders = entries.filter { it.isDirectory }.sortedWith(nameOrder)
        val files = entries.filterNot { it.isDirectory }.sortedWith(nameOrder)
        return folders to files
    }

    /** Filters entries by case-insensitive search, putting prefix matches before substring matches. */
    fun filterSearch(entries: List<FileEntry>, query: String): List<FileEntry> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return entries
        val prefix = mutableListOf<FileEntry>()
        val contains = mutableListOf<FileEntry>()
        for (entry in entries) {
            val lower = entry.name.lowercase(Locale.ROOT)
            if (lower.startsWith(q)) {
                prefix.add(entry)
            } else if (lower.contains(q)) {
                contains.add(entry)
            }
        }
        return prefix + contains
    }

    /** Validates a proposed folder or file name against filesystem rules and existing siblings. */
    fun validateEntryName(
        rawName: String,
        existingNames: Set<String>,
        currentName: String? = null,
    ): NameValidation {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return NameValidation.Empty
        if (trimmed == "." || trimmed == "..") {
            return NameValidation.Invalid("That name cannot be used.")
        }
        if (trimmed.startsWith('.')) {
            return NameValidation.Invalid("Names cannot start with a full stop.")
        }
        if (trimmed.any { it == '/' || it == '\\' || it == '\u0000' }) {
            return NameValidation.Invalid("Names cannot contain slashes.")
        }
        if (currentName != null && trimmed == currentName) {
            return NameValidation.Valid
        }
        val collides = existingNames.any { existing ->
            existing.equals(trimmed, ignoreCase = true) &&
                (currentName == null || !existing.equals(currentName, ignoreCase = true))
        }
        if (collides) {
            return NameValidation.Invalid("Something called “$trimmed” is already here.")
        }
        return NameValidation.Valid
    }

    /** Extension (lowercased, without leading dot) of [fileName], or empty string if none. */
    fun extensionOf(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        if (dot <= 0 || dot == fileName.lastIndex) return ""
        return fileName.substring(dot + 1).lowercase(Locale.ROOT)
    }

    /** Infers MIME type from extension without depending on Android's MimeTypeMap. */
    fun inferMimeType(fileName: String): String = when (extensionOf(fileName)) {
        "pdf" -> "application/pdf"
        "txt", "log" -> "text/plain"
        "md", "markdown" -> "text/markdown"
        "csv" -> "text/csv"
        "json" -> "application/json"
        "xml" -> "application/xml"
        "html", "htm" -> "text/html"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "bmp" -> "image/bmp"
        "mp3" -> "audio/mpeg"
        "ogg", "opus" -> "audio/ogg"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "m4a" -> "audio/mp4"
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "zip" -> "application/zip"
        "apk" -> "application/vnd.android.package-archive"
        "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
        "odt" -> "application/vnd.oasis.opendocument.text"
        "odp" -> "application/vnd.oasis.opendocument.presentation"
        else -> "application/octet-stream"
    }

    /** Returns the built-in viewer kind if VibeFiles renders this file internally, else null. */
    fun detectInternalViewer(fileName: String, mimeType: String? = null): InternalViewerKind? {
        val ext = extensionOf(fileName)
        val mime = mimeType?.lowercase(Locale.ROOT)
        return when {
            ext == "pdf" || mime == "application/pdf" -> InternalViewerKind.Pdf
            ext in IMAGE_EXTENSIONS || (mime != null && mime.startsWith("image/")) ->
                InternalViewerKind.Image
            ext in TEXT_EXTENSIONS || (mime != null && mime.startsWith("text/")) ||
                mime == "application/json" || mime == "application/xml" ->
                InternalViewerKind.Text
            else -> null
        }
    }

    /**
     * Builds the flat destination folder list shown on Move/Copy pages:
     * depth-first A–Z across all visible folders, excluding any folder being moved and its
     * descendants, and marking [currentParentPath] as unselectable ("Where they are now").
     */
    fun buildFlatFolderDestinations(
        allFolderPaths: List<String>,
        currentParentPath: String,
        movingFolderPaths: Set<String>,
        pluralItems: Boolean,
        includeRoot: Boolean = currentParentPath.isNotEmpty(),
        markCurrentLocation: Boolean = true,
    ): List<FolderDestination> {
        val normCurrent = normalizeRelativePath(currentParentPath)
        val normMoving = movingFolderPaths.map { normalizeRelativePath(it) }.toSet()
        val filtered = allFolderPaths
            .map { normalizeRelativePath(it) }
            .filter { it.isNotEmpty() }
            .distinct()
            .filterNot { candidate ->
                normMoving.any { moved ->
                    candidate == moved || candidate.startsWith("$moved/")
                }
            }

        // Group children by parent path and traverse depth-first A–Z so children sit right beneath
        // their parent (matching FilesMoveMockup: Documents -> Receipts, Studio -> Downloads ...).
        val byParent = filtered.groupBy { parentPathOf(it) }
        val ordered = mutableListOf<String>()
        fun visit(parent: String) {
            val children = byParent[parent].orEmpty().sortedWith { a, b ->
                val na = displayNameOfFolder(a)
                val nb = displayNameOfFolder(b)
                val ci = na.compareTo(nb, ignoreCase = true)
                if (ci != 0) ci else na.compareTo(nb)
            }
            for (child in children) {
                ordered.add(child)
                visit(child)
            }
        }
        visit("")

        val result = mutableListOf<FolderDestination>()
        if (includeRoot) {
            val isHere = markCurrentLocation && normCurrent.isEmpty()
            result.add(
                FolderDestination(
                    relativePath = "",
                    name = ROOT_TITLE,
                    locationLabel = if (isHere) {
                        if (pluralItems) "Where they are now" else "Where it is now"
                    } else {
                        "Top of Files"
                    },
                    isCurrentLocation = isHere,
                ),
            )
        }
        for (path in ordered) {
            val isHere = markCurrentLocation && path == normCurrent
            val parent = parentPathOf(path)
            val location = if (isHere) {
                if (pluralItems) "Where they are now" else "Where it is now"
            } else {
                "In ${displayNameOfFolder(parent)}"
            }
            result.add(
                FolderDestination(
                    relativePath = path,
                    name = displayNameOfFolder(path),
                    locationLabel = location,
                    isCurrentLocation = isHere,
                ),
            )
        }
        return result
    }
}

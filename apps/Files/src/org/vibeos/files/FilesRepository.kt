/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.files

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.Locale
import java.util.UUID

/**
 * Real filesystem repository operating directly over [rootDir] (production: `/storage/emulated/0`,
 * host tests: temporary directory). Implements browsing, recursive search, New folder, Rename,
 * Move, Copy, `.VibeDeleted/` 1-step soft Delete with JSON origin metadata, Put back, and 2-step
 * permanent Erase.
 *
 * When [metaDir] is supplied (production: app-private `context.filesDir`), `index.json` and
 * `origins.json` are stored outside shared external storage so other apps cannot tamper with
 * trash or origin metadata; any legacy metadata in `.VibeDeleted/` is migrated once safely.
 *
 * Holds zero Android framework imports so `./vos test` exercises the exact real file & trash logic.
 */
class FilesRepository(
    val rootDir: File,
    private val metaDir: File? = null,
) {
    private val canonicalRoot: File by lazy { rootDir.canonicalFile }
    private val trashRoot: File get() = File(rootDir, FilesFormatting.TRASH_DIR_NAME)
    private val legacyTrashRoot: File get() = File(rootDir, FilesFormatting.LEGACY_TRASH_DIR_NAME)
    private val trashItemsDir: File get() = File(trashRoot, "items")
    private val metadataRoot: File get() = metaDir ?: trashRoot
    private val trashIndexFile: File get() = File(metadataRoot, "index.json")
    private val originsFile: File get() = File(metadataRoot, "origins.json")
    private val legacyIndexFile: File get() = File(trashRoot, "index.json")
    private val legacyOriginsFile: File get() = File(trashRoot, "origins.json")

    @Volatile
    private var legacyMigrated = false

    @Volatile
    private var legacyTrashDirMigrated = false

    init {
        migrateLegacyTrashDirIfNeeded()
    }

    /**
     * One-time, idempotent migration of the legacy r36 `.RamsDeleted` trash folder to
     * `.VibeDeleted`. Atomically renames when `.VibeDeleted` does not exist yet, or merges
     * missing children and removes `.RamsDeleted` when both exist. No-op when absent.
     */
    internal fun migrateLegacyTrashDirIfNeeded(): Boolean {
        if (legacyTrashDirMigrated) return false
        synchronized(this) {
            if (legacyTrashDirMigrated) return false
            legacyTrashDirMigrated = true
            val oldDir = legacyTrashRoot
            if (!oldDir.isDirectory || isSymlink(oldDir)) return false
            val newDir = trashRoot
            if (!newDir.exists()) {
                if (oldDir.renameTo(newDir)) return true
            }
            if (!newDir.exists() && !newDir.mkdirs()) return false
            mergeLegacyDirContents(oldDir, newDir)
            oldDir.deleteRecursively()
            return true
        }
    }

    private fun mergeLegacyDirContents(src: File, dst: File) {
        for (child in src.listFiles().orEmpty()) {
            if (isSymlink(child)) continue
            val target = File(dst, child.name)
            if (child.isDirectory) {
                if (!target.exists()) {
                    if (!child.renameTo(target)) {
                        target.mkdirs()
                        mergeLegacyDirContents(child, target)
                    }
                } else if (target.isDirectory) {
                    mergeLegacyDirContents(child, target)
                }
            } else if (!target.exists()) {
                if (!child.renameTo(target)) {
                    runCatching {
                        child.copyTo(target, overwrite = false)
                        child.delete()
                    }
                }
            }
        }
    }

    /** Resolves [relativePath] under [rootDir] and rejects any path escaping [rootDir]. */
    fun resolveSafe(relativePath: String): File {
        val rawSegments = relativePath.replace('\\', '/').split('/')
        if (rawSegments.any { it == ".." }) {
            throw SecurityException("Path escapes storage root: $relativePath")
        }
        val norm = FilesFormatting.normalizeRelativePath(relativePath)
        val candidate = if (norm.isEmpty()) rootDir else File(rootDir, norm)
        if (candidate != rootDir && isSymlink(candidate)) {
            throw SecurityException("Symlink rejected: $relativePath")
        }
        val canonical = candidate.canonicalFile
        val rootPath = canonicalRoot.path
        val candPath = canonical.path
        if (candPath != rootPath && !candPath.startsWith("$rootPath${File.separator}")) {
            throw SecurityException("Path escapes storage root: $relativePath")
        }
        return candidate
    }

    /** Converts an absolute [file] inside [rootDir] back to a normalized relative path, or null. */
    fun toRelativePath(file: File): String? {
        if (isSymlink(file)) return null
        val rootPath = canonicalRoot.path
        val candPath = file.canonicalFile.path
        return when {
            candPath == rootPath -> ""
            candPath.startsWith("$rootPath${File.separator}") ->
                FilesFormatting.normalizeRelativePath(candPath.substring(rootPath.length + 1))
            else -> null
        }
    }

    private fun isSymlink(file: File): Boolean = try {
        Files.isSymbolicLink(file.toPath())
    } catch (_: Exception) {
        false
    }

    /** True for hidden/internal entries or symlinks that must not appear or be traversed. */
    private fun isHiddenOrSymlink(file: File): Boolean =
        file.name.startsWith('.') || isSymlink(file)

    /** Lists visible folders and files in [relativePath]. */
    fun listDirectory(
        relativePath: String = "",
        includeFolderSizes: Boolean = true,
    ): List<FileEntry> {
        val dir = resolveSafe(relativePath)
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        val origins = loadOrigins()
        val children = dir.listFiles()?.filterNot { isHiddenOrSymlink(it) }.orEmpty()
        return children.map { child -> buildEntry(child, origins, includeFolderSizes) }
    }

    /** Computes recursive byte size of a folder at [relativePath], skipping hidden entries & symlinks. */
    fun computeFolderSize(relativePath: String): Long {
        val dir = resolveSafe(relativePath)
        if (!dir.exists() || isHiddenOrSymlink(dir)) return 0L
        return computeSizeBytes(dir)
    }

    /** Looks up a single visible file or folder by [relativePath]. */
    fun getEntry(
        relativePath: String,
        includeFolderSize: Boolean = true,
    ): FileEntry? {
        val norm = FilesFormatting.normalizeRelativePath(relativePath)
        if (norm.isEmpty()) return null
        val file = resolveSafe(norm)
        if (!file.exists() || isHiddenOrSymlink(file)) return null
        return buildEntry(file, loadOrigins(), includeFolderSize)
    }

    /**
     * Recursively searches all visible folders and files under [rootDir] without traversing
     * symlinks and without computing recursive folder sizes during search.
     */
    fun search(query: String): List<FileEntry> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val qLower = q.lowercase(Locale.ROOT)
        val origins = loadOrigins()
        val matched = mutableListOf<FileEntry>()
        val visited = HashSet<File>()

        fun walk(dir: File) {
            val canonical = try {
                dir.canonicalFile
            } catch (_: IOException) {
                return
            }
            if (!visited.add(canonical)) return
            val children = dir.listFiles()?.filterNot { isHiddenOrSymlink(it) }.orEmpty()
            for (child in children) {
                if (child.name.lowercase(Locale.ROOT).contains(qLower)) {
                    matched.add(buildEntry(child, origins, includeFolderSize = false))
                }
                if (child.isDirectory) {
                    walk(child)
                }
            }
        }
        if (rootDir.exists() && rootDir.isDirectory) walk(rootDir)
        return FilesFormatting.filterSearch(matched, q)
    }

    /** Lists relative paths of all visible folders under [rootDir], skipping symlinks. */
    fun listAllFolderPaths(): List<String> {
        val paths = mutableListOf<String>()
        val visited = HashSet<File>()
        fun walk(dir: File, prefix: String) {
            val canonical = try {
                dir.canonicalFile
            } catch (_: IOException) {
                return
            }
            if (!visited.add(canonical)) return
            val children = dir.listFiles()?.filter { it.isDirectory && !isHiddenOrSymlink(it) }.orEmpty()
            for (child in children) {
                val rel = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                paths.add(rel)
                walk(child, rel)
            }
        }
        if (rootDir.exists() && rootDir.isDirectory) walk(rootDir, "")
        return paths
    }

    /** Creates a new folder named [name] inside [parentRelativePath]. */
    fun createFolder(parentRelativePath: String, name: String): FileEntry {
        val parent = resolveSafe(parentRelativePath)
        if (!parent.exists()) parent.mkdirs()
        val existing = parent.list()?.toSet().orEmpty()
        val trimmed = name.trim()
        when (val check = FilesFormatting.validateEntryName(trimmed, existing)) {
            NameValidation.Valid -> Unit
            NameValidation.Empty -> throw IllegalArgumentException("Folder name cannot be empty.")
            is NameValidation.Invalid -> throw IllegalArgumentException(check.message)
        }
        val target = File(parent, trimmed)
        if (!target.mkdir()) {
            throw IOException("Could not create folder $trimmed")
        }
        return buildEntry(target, loadOrigins(), includeFolderSize = false)
    }

    /** Renames [relativePath] in place to [newName] and returns the updated [FileEntry]. */
    fun renameEntry(relativePath: String, newName: String): FileEntry {
        val norm = FilesFormatting.normalizeRelativePath(relativePath)
        val source = resolveSafe(norm)
        if (!source.exists()) throw IOException("Item not found: $norm")
        val parent = source.parentFile ?: rootDir
        val existing = parent.list()?.toSet().orEmpty()
        val trimmed = newName.trim()
        when (val check = FilesFormatting.validateEntryName(trimmed, existing, currentName = source.name)) {
            NameValidation.Valid -> Unit
            NameValidation.Empty -> throw IllegalArgumentException("Name cannot be empty.")
            is NameValidation.Invalid -> throw IllegalArgumentException(check.message)
        }
        if (trimmed == source.name) return buildEntry(source, loadOrigins(), includeFolderSize = false)
        val dest = File(parent, trimmed)
        val caseOnlyRename = trimmed.equals(source.name, ignoreCase = true)
        if (caseOnlyRename) {
            // Android external storage FUSE is case-insensitive; rename via a unique temp sibling.
            val temp = File(parent, ".rename-${UUID.randomUUID()}.tmp")
            if (!source.renameTo(temp)) {
                throw IOException("Could not rename ${source.name} to $trimmed")
            }
            if (!temp.renameTo(dest)) {
                temp.renameTo(source)
                throw IOException("Could not rename ${source.name} to $trimmed")
            }
        } else if (!source.renameTo(dest)) {
            throw IOException("Could not rename ${source.name} to $trimmed")
        }
        val newRel = toRelativePath(dest) ?: trimmed
        remapOriginPrefix(norm, newRel)
        return buildEntry(dest, loadOrigins(), includeFolderSize = false)
    }

    /** Moves [relativePaths] into [targetFolderRelativePath], preserving origin metadata. */
    fun moveEntries(relativePaths: List<String>, targetFolderRelativePath: String): List<FileEntry> {
        val targetDir = resolveSafe(targetFolderRelativePath)
        if (!targetDir.exists()) targetDir.mkdirs()
        if (!targetDir.isDirectory) throw IllegalArgumentException("Target is not a folder.")
        val targetNorm = FilesFormatting.normalizeRelativePath(targetFolderRelativePath)
        val moved = mutableListOf<FileEntry>()
        for (raw in relativePaths) {
            val norm = FilesFormatting.normalizeRelativePath(raw)
            val source = resolveSafe(norm)
            if (!source.exists() || isHiddenOrSymlink(source)) continue
            if (source.isDirectory && (targetNorm == norm || targetNorm.startsWith("$norm/"))) {
                throw IllegalArgumentException("Cannot move a folder into itself.")
            }
            if (FilesFormatting.parentPathOf(norm) == targetNorm) {
                moved.add(buildEntry(source, loadOrigins(), includeFolderSize = false))
                continue
            }
            val dest = uniqueChildFile(targetDir, source.name)
            moveFileOrDirectory(source, dest)
            val newRel = toRelativePath(dest) ?: dest.name
            remapOriginPrefix(norm, newRel)
            moved.add(buildEntry(dest, loadOrigins(), includeFolderSize = false))
        }
        return moved
    }

    /** Copies [relativePaths] into [targetFolderRelativePath], disambiguating colliding names. */
    fun copyEntries(relativePaths: List<String>, targetFolderRelativePath: String): List<FileEntry> {
        val targetDir = resolveSafe(targetFolderRelativePath)
        if (!targetDir.exists()) targetDir.mkdirs()
        if (!targetDir.isDirectory) throw IllegalArgumentException("Target is not a folder.")
        val targetNorm = FilesFormatting.normalizeRelativePath(targetFolderRelativePath)
        val copied = mutableListOf<FileEntry>()
        val origins = loadOrigins()
        for (raw in relativePaths) {
            val norm = FilesFormatting.normalizeRelativePath(raw)
            val source = resolveSafe(norm)
            if (!source.exists() || isHiddenOrSymlink(source)) continue
            if (source.isDirectory && (targetNorm == norm || targetNorm.startsWith("$norm/"))) {
                throw IllegalArgumentException("Cannot copy a folder into itself.")
            }
            val dest = uniqueChildFile(targetDir, source.name)
            copyFileOrDirectory(source, dest)
            val newRel = toRelativePath(dest) ?: dest.name
            copyOriginPrefix(origins, norm, newRel)
            copied.add(buildEntry(dest, loadOrigins(), includeFolderSize = false))
        }
        return copied
    }

    /**
     * 1-step reversible Delete: moves each entry in [relativePaths] into `.VibeDeleted/items/<id>/`
     * and records its metadata incrementally so a mid-batch error never orphans moved files.
     * Never auto-emptied.
     */
    fun deleteEntries(
        relativePaths: List<String>,
        nowMs: Long = System.currentTimeMillis(),
    ): List<DeletedEntry> {
        ensureTrashDirs()
        val origins = loadOrigins().toMutableMap()
        var originsDirty = false
        val currentIndex = readDeletedIndex().toMutableList()
        val added = mutableListOf<DeletedEntry>()
        try {
            for (raw in relativePaths) {
                val norm = FilesFormatting.normalizeRelativePath(raw)
                if (norm.isEmpty()) continue
                val source = resolveSafe(norm)
                if (!source.exists() || isHiddenOrSymlink(source)) continue
                val sizeBytes = computeSizeBytes(source)
                val id = UUID.randomUUID().toString()
                val slotDir = File(trashItemsDir, id)
                if (!slotDir.mkdirs() && !slotDir.isDirectory) {
                    throw IOException("Could not create trash slot for ${source.name}")
                }
                val trashTarget = File(slotDir, source.name)
                try {
                    moveFileOrDirectory(source, trashTarget)
                } catch (e: Throwable) {
                    slotDir.deleteRecursively()
                    throw e
                }
                val directOrigin = origins.remove(norm)
                if (directOrigin != null) originsDirty = true
                val descendants = LinkedHashMap<String, String>()
                if (trashTarget.isDirectory) {
                    val prefix = "$norm/"
                    val matchingKeys = origins.keys.filter { it.startsWith(prefix) }
                    for (key in matchingKeys) {
                        val value = origins.remove(key) ?: continue
                        descendants[key.substring(prefix.length)] = value
                        originsDirty = true
                    }
                }
                val entry = DeletedEntry(
                    id = id,
                    name = source.name,
                    isDirectory = trashTarget.isDirectory,
                    originalRelativePath = norm,
                    originalParentPath = FilesFormatting.parentPathOf(norm),
                    sizeBytes = sizeBytes,
                    deletedAtMs = nowMs,
                    trashFileName = source.name,
                    originInfo = directOrigin,
                    descendantOrigins = descendants,
                )
                currentIndex.add(0, entry)
                added.add(entry)
                // Persist incrementally so a crash or subsequent I/O failure cannot orphan this entry.
                writeDeletedIndex(currentIndex)
            }
        } finally {
            if (originsDirty) {
                writeOrigins(origins)
            }
        }
        return added
    }

    /** Lists all valid items in `.VibeDeleted/`, newest-deleted first. */
    fun listDeleted(): List<DeletedEntry> =
        readDeletedIndex()
            .filter { entry ->
                val resolved = resolveTrashSlotAndFile(entry) ?: return@filter false
                resolved.second.exists()
            }
            .sortedByDescending { it.deletedAtMs }

    /** Looks up a single deleted entry by [id]. */
    fun getDeleted(id: String): DeletedEntry? =
        listDeleted().firstOrNull { it.id == id }

    /**
     * Restores a deleted item from `.VibeDeleted/` back to its original folder (recreating missing
     * parent folders and disambiguating if a new item with the same name now exists).
     */
    fun putBack(deletedId: String): FileEntry? {
        val currentIndex = readDeletedIndex().toMutableList()
        val idx = currentIndex.indexOfFirst { it.id == deletedId }
        if (idx < 0) return null
        val entry = currentIndex[idx]
        val resolved = resolveTrashSlotAndFile(entry)
        if (resolved == null) {
            currentIndex.removeAt(idx)
            writeDeletedIndex(currentIndex)
            return null
        }
        val (slotDir, trashFile) = resolved
        if (!trashFile.exists()) {
            currentIndex.removeAt(idx)
            writeDeletedIndex(currentIndex)
            return null
        }
        val parentDir = resolveSafe(entry.originalParentPath)
        if (!parentDir.exists()) parentDir.mkdirs()
        val restored = uniqueChildFile(parentDir, entry.name)
        val canonicalParent = parentDir.canonicalFile
        if (restored.canonicalFile.parentFile != canonicalParent) {
            throw SecurityException("Invalid restored path for ${entry.name}")
        }
        moveFileOrDirectory(trashFile, restored)
        slotDir.deleteRecursively()
        currentIndex.removeAt(idx)
        writeDeletedIndex(currentIndex)
        val restoredRel = toRelativePath(restored) ?: restored.name
        if (entry.originInfo != null || entry.descendantOrigins.isNotEmpty()) {
            val origins = loadOrigins().toMutableMap()
            if (entry.originInfo != null) {
                origins[restoredRel] = entry.originInfo
            }
            for ((subRel, origin) in entry.descendantOrigins) {
                val normSub = FilesFormatting.normalizeRelativePath(subRel)
                if (normSub.isNotEmpty()) {
                    origins["$restoredRel/$normSub"] = origin
                }
            }
            writeOrigins(origins)
        }
        return buildEntry(restored, loadOrigins(), includeFolderSize = false)
    }

    /**
     * 2-step permanent Erase: removes every file and folder in `.VibeDeleted/` for good and retains
     * any entry whose deletion failed so files are never silently orphaned. Returns erased count.
     */
    fun eraseAllDeleted(): Int {
        val entries = readDeletedIndex()
        val remaining = mutableListOf<DeletedEntry>()
        val retainedSlotIds = HashSet<String>()
        var erasedCount = 0

        for (entry in entries) {
            val resolved = resolveTrashSlotAndFile(entry)
            if (resolved == null) {
                continue
            }
            val (slotDir, trashFile) = resolved
            val existed = trashFile.exists()
            val deletedOk = !slotDir.exists() || slotDir.deleteRecursively()
            if (!deletedOk && slotDir.exists()) {
                remaining.add(entry)
                retainedSlotIds.add(entry.id)
            } else if (existed) {
                erasedCount++
            }
        }

        // Remove any unindexed orphan slot directories inside trashItemsDir.
        if (trashItemsDir.isDirectory) {
            val canonicalItems = trashItemsDir.canonicalFile
            trashItemsDir.listFiles()?.forEach { child ->
                if (child.name !in retainedSlotIds &&
                    !isSymlink(child) &&
                    child.canonicalFile.parentFile == canonicalItems
                ) {
                    child.deleteRecursively()
                }
            }
        }

        writeDeletedIndex(remaining)
        return erasedCount
    }

    /** Records optional `"Came from"` origin metadata for [relativePath]. */
    fun setOriginInfo(relativePath: String, originInfo: String) {
        val norm = FilesFormatting.normalizeRelativePath(relativePath)
        if (norm.isEmpty() || originInfo.isBlank()) return
        ensureTrashDirs()
        val origins = loadOrigins().toMutableMap()
        origins[norm] = originInfo
        writeOrigins(origins)
    }

    /** Reads up to [maxBytes] of a UTF-8 text file for the built-in Files viewer. */
    fun readTextContent(relativePath: String, maxBytes: Int = 256 * 1024): Pair<String, Boolean> {
        val file = resolveSafe(relativePath)
        if (!file.exists() || !file.isFile) return "" to false
        val total = file.length()
        val truncated = total > maxBytes
        val bytes = file.inputStream().use { input ->
            val buf = ByteArray(minOf(total, maxBytes.toLong()).toInt())
            var read = 0
            while (read < buf.size) {
                val n = input.read(buf, read, buf.size - read)
                if (n <= 0) break
                read += n
            }
            if (read == buf.size) buf else buf.copyOf(read)
        }
        return String(bytes, Charsets.UTF_8) to truncated
    }

    /** Resolves the Downloads folder relative path (`"Downloads"` or AOSP `"Download"`). */
    fun resolveDownloadsFolder(): String = when {
        resolveSafe("Downloads").isDirectory -> "Downloads"
        resolveSafe("Download").isDirectory -> "Download"
        else -> "Downloads"
    }

    /**
     * Scans visible files under [rootDir] in a single cycle-safe pass to compute real category
     * byte totals (Downloads, Images, Videos, Audio, Documents, Apps) and the [recentLimit]
     * most recently modified files for FilesHome.
     */
    fun scanHomeOverview(recentLimit: Int = 5): HomeOverview {
        val origins = loadOrigins()
        val sizes = LongArray(FileCategory.entries.size)
        val counts = IntArray(FileCategory.entries.size)
        val allFiles = mutableListOf<FileEntry>()
        val visited = HashSet<File>()
        val downloadsDirName = resolveDownloadsFolder()

        fun walk(dir: File, relPrefix: String, insideDownloads: Boolean) {
            val canonical = try {
                dir.canonicalFile
            } catch (_: IOException) {
                return
            }
            if (!visited.add(canonical)) return
            val children = dir.listFiles()?.filterNot { isHiddenOrSymlink(it) }.orEmpty()
            for (child in children) {
                val childRel = if (relPrefix.isEmpty()) child.name else "$relPrefix/${child.name}"
                if (child.isDirectory) {
                    val inDl = insideDownloads || (relPrefix.isEmpty() && child.name == downloadsDirName)
                    walk(child, childRel, inDl)
                } else {
                    val len = child.length()
                    if (insideDownloads) {
                        val dlIdx = FileCategory.Downloads.ordinal
                        sizes[dlIdx] += len
                        counts[dlIdx] += 1
                    }
                    val cat = FilesFormatting.classifyFileCategory(child.name)
                    if (cat != null) {
                        val cIdx = cat.ordinal
                        sizes[cIdx] += len
                        counts[cIdx] += 1
                    }
                    allFiles.add(
                        FileEntry(
                            relativePath = childRel,
                            name = child.name,
                            isDirectory = false,
                            sizeBytes = len,
                            lastModifiedMs = child.lastModified(),
                            parentRelativePath = relPrefix,
                            originInfo = origins[childRel],
                        ),
                    )
                }
            }
        }

        if (rootDir.exists() && rootDir.isDirectory) {
            walk(rootDir, "", insideDownloads = false)
        }

        val summaries = FileCategory.entries.map { cat ->
            CategorySummary(
                category = cat,
                sizeBytes = sizes[cat.ordinal],
                itemCount = counts[cat.ordinal],
            )
        }
        val recent = allFiles
            .sortedWith(
                compareByDescending<FileEntry> { it.lastModifiedMs }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
            )
            .take(recentLimit)
        return HomeOverview(categories = summaries, recentFiles = recent)
    }

    /** Lists all visible files belonging to [category] under [rootDir]. */
    fun listCategoryFiles(category: FileCategory): List<FileEntry> {
        if (category == FileCategory.Downloads) {
            val dlPath = resolveDownloadsFolder()
            return if (resolveSafe(dlPath).isDirectory) {
                listDirectory(dlPath, includeFolderSizes = false)
            } else {
                emptyList()
            }
        }
        val origins = loadOrigins()
        val matched = mutableListOf<FileEntry>()
        val visited = HashSet<File>()

        fun walk(dir: File, relPrefix: String) {
            val canonical = try {
                dir.canonicalFile
            } catch (_: IOException) {
                return
            }
            if (!visited.add(canonical)) return
            val children = dir.listFiles()?.filterNot { isHiddenOrSymlink(it) }.orEmpty()
            for (child in children) {
                val childRel = if (relPrefix.isEmpty()) child.name else "$relPrefix/${child.name}"
                if (child.isDirectory) {
                    walk(child, childRel)
                } else if (FilesFormatting.classifyFileCategory(child.name) == category) {
                    matched.add(
                        FileEntry(
                            relativePath = childRel,
                            name = child.name,
                            isDirectory = false,
                            sizeBytes = child.length(),
                            lastModifiedMs = child.lastModified(),
                            parentRelativePath = relPrefix,
                            originInfo = origins[childRel],
                        ),
                    )
                }
            }
        }

        if (rootDir.exists() && rootDir.isDirectory) {
            walk(rootDir, "")
        }
        return matched
    }

    /** Reads free and total bytes on [rootDir]. */
    fun storageSummary(): StorageSummary {
        val target = if (rootDir.exists()) rootDir else rootDir.parentFile ?: File("/")
        return StorageSummary(
            freeBytes = target.usableSpace,
            totalBytes = target.totalSpace,
        )
    }

    private fun buildEntry(
        file: File,
        origins: Map<String, String>,
        includeFolderSize: Boolean,
    ): FileEntry {
        val rel = toRelativePath(file) ?: file.name
        val isDir = file.isDirectory
        val directChildren = if (isDir) {
            file.listFiles()?.filterNot { isHiddenOrSymlink(it) }.orEmpty()
        } else {
            emptyList()
        }
        val directFolders = directChildren.count { it.isDirectory }
        val directFiles = directChildren.count { !it.isDirectory }
        val sizeBytes = when {
            !isDir -> file.length()
            includeFolderSize -> computeSizeBytes(file)
            else -> 0L
        }
        return FileEntry(
            relativePath = rel,
            name = file.name,
            isDirectory = isDir,
            sizeBytes = sizeBytes,
            lastModifiedMs = file.lastModified(),
            parentRelativePath = FilesFormatting.parentPathOf(rel),
            folderCount = directFolders,
            fileCount = directFiles,
            appNote = if (isDir) FilesFormatting.wellKnownAppNote(rel) else null,
            originInfo = origins[rel],
        )
    }

    private fun computeSizeBytes(file: File): Long {
        if (!file.exists() || isSymlink(file)) return 0L
        if (!file.isDirectory) return file.length()
        var total = 0L
        val visited = HashSet<File>()
        val stack = ArrayDeque<File>()
        stack.add(file)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            val canonical = try {
                current.canonicalFile
            } catch (_: IOException) {
                continue
            }
            if (!visited.add(canonical)) continue
            val children = current.listFiles() ?: continue
            for (child in children) {
                if (isHiddenOrSymlink(child)) continue
                if (child.isDirectory) {
                    stack.add(child)
                } else {
                    total += child.length()
                }
            }
        }
        return total
    }

    private fun ensureTrashDirs() {
        if (!trashRoot.exists()) trashRoot.mkdirs()
        if (!trashItemsDir.exists()) trashItemsDir.mkdirs()
        if (!metadataRoot.exists()) metadataRoot.mkdirs()
        val nomedia = File(trashRoot, ".nomedia")
        if (!nomedia.exists()) {
            try {
                nomedia.createNewFile()
            } catch (_: IOException) {
            }
        }
    }

    private fun isSafeTrashId(id: String): Boolean =
        id.isNotEmpty() && id.length <= 64 && id.all { it.isLetterOrDigit() || it == '-' || it == '_' }

    private fun isSafeSingleName(name: String): Boolean =
        name.isNotEmpty() &&
            name != "." &&
            name != ".." &&
            !name.contains('/') &&
            !name.contains('\\') &&
            !name.contains('\u0000')

    /**
     * Validates a [DeletedEntry]'s slot and payload paths against traversal and symlinks,
     * returning `(slotDir, trashFile)` only when both are strictly contained inside [trashItemsDir].
     */
    private fun resolveTrashSlotAndFile(entry: DeletedEntry): Pair<File, File>? {
        if (!isSafeTrashId(entry.id) ||
            !isSafeSingleName(entry.trashFileName) ||
            !isSafeSingleName(entry.name)
        ) {
            return null
        }
        val itemsRootCanonical = try {
            trashItemsDir.canonicalFile
        } catch (_: IOException) {
            return null
        }
        val slotDir = File(trashItemsDir, entry.id)
        if (isSymlink(slotDir)) return null
        val slotCanonical = try {
            slotDir.canonicalFile
        } catch (_: IOException) {
            return null
        }
        if (slotCanonical.parentFile != itemsRootCanonical) return null

        val trashFile = File(slotDir, entry.trashFileName)
        if (isSymlink(trashFile)) return null
        val fileCanonical = try {
            trashFile.canonicalFile
        } catch (_: IOException) {
            return null
        }
        if (fileCanonical.parentFile != slotCanonical) return null
        return slotDir to trashFile
    }

    private fun uniqueChildFile(dir: File, desiredName: String): File {
        val first = File(dir, desiredName)
        if (!first.exists()) return first
        val dot = desiredName.lastIndexOf('.')
        val (stem, ext) = if (dot > 0 && dot < desiredName.lastIndex) {
            desiredName.substring(0, dot) to desiredName.substring(dot)
        } else {
            desiredName to ""
        }
        var n = 2
        while (true) {
            val candidate = File(dir, "$stem ($n)$ext")
            if (!candidate.exists()) return candidate
            n++
        }
    }

    private fun moveFileOrDirectory(source: File, dest: File) {
        if (source.renameTo(dest)) return
        copyFileOrDirectory(source, dest)
        if (!source.deleteRecursively()) {
            throw IOException("Copied ${source.name} but could not remove original.")
        }
    }

    private fun copyFileOrDirectory(source: File, dest: File) {
        if (isSymlink(source)) {
            throw SecurityException("Cannot copy symbolic link: ${source.name}")
        }
        try {
            copyRecursive(source, dest, HashSet())
        } catch (e: Throwable) {
            dest.deleteRecursively()
            throw e
        }
    }

    private fun copyRecursive(source: File, dest: File, visited: MutableSet<File>) {
        if (isSymlink(source)) return
        if (source.isDirectory) {
            val canonical = source.canonicalFile
            if (!visited.add(canonical)) return
            if (!dest.exists() && !dest.mkdirs()) {
                throw IOException("Could not create directory ${dest.name}")
            }
            val children = source.listFiles().orEmpty()
            for (child in children) {
                if (isSymlink(child)) continue
                copyRecursive(child, File(dest, child.name), visited)
            }
            dest.setLastModified(source.lastModified())
        } else {
            source.inputStream().use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            dest.setLastModified(source.lastModified())
        }
    }

    private fun remapOriginPrefix(oldPrefix: String, newPrefix: String) {
        val origins = loadOrigins()
        if (origins.isEmpty()) return
        val updated = LinkedHashMap<String, String>(origins.size)
        var changed = false
        for ((k, v) in origins) {
            when {
                k == oldPrefix -> {
                    updated[newPrefix] = v
                    changed = true
                }
                k.startsWith("$oldPrefix/") -> {
                    updated[newPrefix + k.substring(oldPrefix.length)] = v
                    changed = true
                }
                else -> updated[k] = v
            }
        }
        if (changed) writeOrigins(updated)
    }

    private fun copyOriginPrefix(
        origins: Map<String, String>,
        oldPrefix: String,
        newPrefix: String,
    ) {
        if (origins.isEmpty()) return
        val additions = LinkedHashMap<String, String>()
        for ((k, v) in origins) {
            when {
                k == oldPrefix -> additions[newPrefix] = v
                k.startsWith("$oldPrefix/") -> additions[newPrefix + k.substring(oldPrefix.length)] = v
            }
        }
        if (additions.isEmpty()) return
        ensureTrashDirs()
        val updated = loadOrigins().toMutableMap()
        updated.putAll(additions)
        writeOrigins(updated)
    }

    private fun migrateLegacyMetadataIfNeeded() {
        if (legacyMigrated || metaDir == null) return
        synchronized(this) {
            if (legacyMigrated) return
            legacyMigrated = true
            if (!trashIndexFile.exists() && legacyIndexFile.isFile && !isSymlink(legacyIndexFile)) {
                try {
                    val parsed = VibeJson.parseDeletedList(legacyIndexFile.readText(Charsets.UTF_8))
                        .filter { resolveTrashSlotAndFile(it) != null }
                    writeDeletedIndex(parsed)
                    legacyIndexFile.delete()
                } catch (_: Exception) {
                }
            }
            if (!originsFile.exists() && legacyOriginsFile.isFile && !isSymlink(legacyOriginsFile)) {
                try {
                    val parsed = VibeJson.parseStringMap(legacyOriginsFile.readText(Charsets.UTF_8))
                        .filter { (k, v) -> k.isNotBlank() && v.isNotBlank() }
                        .mapValues { (_, v) -> v.take(512) }
                    writeOrigins(parsed)
                    legacyOriginsFile.delete()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun readDeletedIndex(): List<DeletedEntry> {
        migrateLegacyMetadataIfNeeded()
        if (!trashIndexFile.exists()) return emptyList()
        return try {
            VibeJson.parseDeletedList(trashIndexFile.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            // Preserve the corrupt file for diagnostics and salvage slots still on disk.
            try {
                val backup = File(metadataRoot, "index.json.corrupt")
                if (!backup.exists()) {
                    trashIndexFile.copyTo(backup, overwrite = false)
                }
            } catch (_: Exception) {
            }
            salvageOrphanTrashSlots()
        }
    }

    private fun salvageOrphanTrashSlots(): List<DeletedEntry> {
        if (!trashItemsDir.isDirectory) return emptyList()
        val canonicalItems = try {
            trashItemsDir.canonicalFile
        } catch (_: IOException) {
            return emptyList()
        }
        val salvaged = mutableListOf<DeletedEntry>()
        val slots = trashItemsDir.listFiles().orEmpty()
        for (slot in slots) {
            if (!slot.isDirectory || !isSafeTrashId(slot.name) || isSymlink(slot)) continue
            if (slot.canonicalFile.parentFile != canonicalItems) continue
            val payload = slot.listFiles()?.firstOrNull { isSafeSingleName(it.name) && !isSymlink(it) }
                ?: continue
            salvaged.add(
                DeletedEntry(
                    id = slot.name,
                    name = payload.name,
                    isDirectory = payload.isDirectory,
                    originalRelativePath = payload.name,
                    originalParentPath = "",
                    sizeBytes = computeSizeBytes(payload),
                    deletedAtMs = payload.lastModified(),
                    trashFileName = payload.name,
                ),
            )
        }
        return salvaged
    }

    private fun writeDeletedIndex(entries: List<DeletedEntry>) {
        ensureTrashDirs()
        val encoded = VibeJson.encodeDeletedList(entries)
        val tmp = File(metadataRoot, "index.json.tmp")
        tmp.writeText(encoded, Charsets.UTF_8)
        if (!tmp.renameTo(trashIndexFile)) {
            trashIndexFile.writeText(encoded, Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun loadOrigins(): Map<String, String> {
        migrateLegacyMetadataIfNeeded()
        if (!originsFile.exists()) return emptyMap()
        return try {
            VibeJson.parseStringMap(originsFile.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun writeOrigins(origins: Map<String, String>) {
        ensureTrashDirs()
        val encoded = VibeJson.encodeStringMap(origins)
        val tmp = File(metadataRoot, "origins.json.tmp")
        tmp.writeText(encoded, Charsets.UTF_8)
        if (!tmp.renameTo(originsFile)) {
            originsFile.writeText(encoded, Charsets.UTF_8)
            tmp.delete()
        }
    }
}

/**
 * Minimal, dependency-free strict JSON encoder/decoder for `index.json` and `origins.json`
 * so [FilesRepository] runs identically on the host JVM and Android without `org.json` stubs.
 */
internal object VibeJson {
    private const val MAX_NESTING_DEPTH = 32

    fun escape(value: String): String = buildString(value.length + 2) {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) {
                    append("\\u%04x".format(ch.code))
                } else {
                    append(ch)
                }
            }
        }
        append('"')
    }

    fun encodeDeletedList(entries: List<DeletedEntry>): String = buildString {
        append("[\n")
        entries.forEachIndexed { idx, e ->
            append("  {")
            append("\"id\":").append(escape(e.id)).append(',')
            append("\"name\":").append(escape(e.name)).append(',')
            append("\"isDirectory\":").append(e.isDirectory).append(',')
            append("\"originalRelativePath\":").append(escape(e.originalRelativePath)).append(',')
            append("\"originalParentPath\":").append(escape(e.originalParentPath)).append(',')
            append("\"sizeBytes\":").append(e.sizeBytes).append(',')
            append("\"deletedAtMs\":").append(e.deletedAtMs).append(',')
            append("\"trashFileName\":").append(escape(e.trashFileName))
            if (e.originInfo != null) {
                append(",\"originInfo\":").append(escape(e.originInfo))
            }
            if (e.descendantOrigins.isNotEmpty()) {
                append(",\"descendantOrigins\":{")
                val desc = e.descendantOrigins.entries.toList()
                desc.forEachIndexed { dIdx, (dk, dv) ->
                    append(escape(dk)).append(':').append(escape(dv))
                    if (dIdx < desc.lastIndex) append(',')
                }
                append('}')
            }
            append('}')
            if (idx < entries.lastIndex) append(',')
            append('\n')
        }
        append(']')
    }

    fun encodeStringMap(map: Map<String, String>): String = buildString {
        append("{\n")
        val entries = map.entries.toList()
        entries.forEachIndexed { idx, (k, v) ->
            append("  ").append(escape(k)).append(':').append(escape(v))
            if (idx < entries.lastIndex) append(',')
            append('\n')
        }
        append('}')
    }

    @Suppress("UNCHECKED_CAST")
    fun parseDeletedList(json: String): List<DeletedEntry> {
        val raw = Parser(json).parseRoot() as? List<*>
            ?: throw IllegalArgumentException("Expected JSON array")
        return raw.mapNotNull { item ->
            val obj = item as? Map<*, *> ?: return@mapNotNull null
            val id = obj["id"] as? String ?: return@mapNotNull null
            val name = obj["name"] as? String ?: return@mapNotNull null
            val isDir = obj["isDirectory"] as? Boolean ?: false
            val origRel = obj["originalRelativePath"] as? String ?: return@mapNotNull null
            val origParent = obj["originalParentPath"] as? String ?: FilesFormatting.parentPathOf(origRel)
            val size = (obj["sizeBytes"] as? Number)?.toLong() ?: 0L
            val deletedAt = (obj["deletedAtMs"] as? Number)?.toLong() ?: 0L
            val trashName = obj["trashFileName"] as? String ?: name
            val origin = obj["originInfo"] as? String
            val rawDescendants = obj["descendantOrigins"] as? Map<*, *>
            val descendants = if (rawDescendants != null) {
                LinkedHashMap<String, String>(rawDescendants.size).apply {
                    for ((k, v) in rawDescendants) {
                        if (k is String && v is String) this[k] = v
                    }
                }
            } else {
                emptyMap()
            }
            DeletedEntry(
                id = id,
                name = name,
                isDirectory = isDir,
                originalRelativePath = origRel,
                originalParentPath = origParent,
                sizeBytes = size,
                deletedAtMs = deletedAt,
                trashFileName = trashName,
                originInfo = origin,
                descendantOrigins = descendants,
            )
        }
    }

    fun parseStringMap(json: String): Map<String, String> {
        val raw = Parser(json).parseRoot() as? Map<*, *>
            ?: throw IllegalArgumentException("Expected JSON object")
        val out = LinkedHashMap<String, String>(raw.size)
        for ((k, v) in raw) {
            if (k is String && v is String) out[k] = v
        }
        return out
    }

    private class Parser(private val src: String) {
        private var pos = 0
        private var depth = 0

        fun parseRoot(): Any? {
            val value = parseValue()
            skipWs()
            if (pos != src.length) {
                throw IllegalArgumentException("Trailing characters at position $pos")
            }
            return value
        }

        private fun parseValue(): Any? {
            skipWs()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected character '${src[pos]}' at $pos")
            }
        }

        private fun parseLiteral(expected: String, value: Any?): Any? {
            if (!src.startsWith(expected, pos)) {
                throw IllegalArgumentException("Expected '$expected' at position $pos")
            }
            pos += expected.length
            return value
        }

        private fun parseObject(): Map<String, Any?> {
            if (++depth > MAX_NESTING_DEPTH) throw IllegalArgumentException("JSON nesting too deep")
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') {
                pos++
                depth--
                return map
            }
            while (pos < src.length) {
                skipWs()
                if (pos >= src.length || src[pos] != '"') {
                    throw IllegalArgumentException("Expected string key at position $pos")
                }
                val key = parseString()
                skipWs()
                if (pos >= src.length || src[pos] != ':') {
                    throw IllegalArgumentException("Expected ':' at position $pos")
                }
                pos++
                val value = parseValue()
                map[key] = value
                skipWs()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else if (pos < src.length && src[pos] == '}') {
                    pos++
                    depth--
                    return map
                } else {
                    throw IllegalArgumentException("Expected ',' or '}' at position $pos")
                }
            }
            throw IllegalArgumentException("Unterminated JSON object")
        }

        private fun parseArray(): List<Any?> {
            if (++depth > MAX_NESTING_DEPTH) throw IllegalArgumentException("JSON nesting too deep")
            pos++ // '['
            val list = mutableListOf<Any?>()
            skipWs()
            if (pos < src.length && src[pos] == ']') {
                pos++
                depth--
                return list
            }
            while (pos < src.length) {
                list.add(parseValue())
                skipWs()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else if (pos < src.length && src[pos] == ']') {
                    pos++
                    depth--
                    return list
                } else {
                    throw IllegalArgumentException("Expected ',' or ']' at position $pos")
                }
            }
            throw IllegalArgumentException("Unterminated JSON array")
        }

        private fun parseString(): String {
            if (pos >= src.length || src[pos] != '"') {
                throw IllegalArgumentException("Expected '\"' at position $pos")
            }
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) {
                                    throw IllegalArgumentException("Incomplete unicode escape at $pos")
                                }
                                val hex = src.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16)
                                    ?: throw IllegalArgumentException("Invalid unicode escape: $hex")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("Invalid escape '\\$esc' at $pos")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun parseNumber(): Long {
            val start = pos
            if (pos < src.length && src[pos] == '-') pos++
            val digitsStart = pos
            while (pos < src.length && src[pos].isDigit()) pos++
            if (pos == digitsStart) {
                throw IllegalArgumentException("Invalid number at position $start")
            }
            return src.substring(start, pos).toLongOrNull()
                ?: throw IllegalArgumentException("Number out of range at position $start")
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }
}

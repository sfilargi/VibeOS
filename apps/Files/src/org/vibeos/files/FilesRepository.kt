/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.files

import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Real filesystem repository operating directly over [rootDir] (production: `/storage/emulated/0`,
 * host tests: temporary directory). Implements browsing, recursive search, New folder, Rename,
 * Move, Copy, `.RamsDeleted/` 1-step soft Delete with JSON origin metadata, Put back, and 2-step
 * permanent Erase.
 *
 * Holds zero Android framework imports so `./vos test` exercises the exact real file & trash logic.
 */
class FilesRepository(
    val rootDir: File,
) {
    private val canonicalRoot: File by lazy { rootDir.canonicalFile }
    private val trashRoot: File get() = File(rootDir, FilesFormatting.TRASH_DIR_NAME)
    private val trashItemsDir: File get() = File(trashRoot, "items")
    private val trashIndexFile: File get() = File(trashRoot, "index.json")
    private val originsFile: File get() = File(trashRoot, "origins.json")

    /** Resolves [relativePath] under [rootDir] and rejects any path escaping [rootDir]. */
    fun resolveSafe(relativePath: String): File {
        val norm = FilesFormatting.normalizeRelativePath(relativePath)
        val candidate = if (norm.isEmpty()) rootDir else File(rootDir, norm)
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
        val rootPath = canonicalRoot.path
        val candPath = file.canonicalFile.path
        return when {
            candPath == rootPath -> ""
            candPath.startsWith("$rootPath${File.separator}") ->
                FilesFormatting.normalizeRelativePath(candPath.substring(rootPath.length + 1))
            else -> null
        }
    }

    /** True for hidden/internal entries that must not appear in the user's folder listing. */
    private fun isHiddenSystemEntry(file: File): Boolean =
        file.name.startsWith('.')

    /** Lists visible folders and files in [relativePath], sorted A–Z within each group. */
    fun listDirectory(relativePath: String = ""): List<FileEntry> {
        val dir = resolveSafe(relativePath)
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        val origins = loadOrigins()
        val children = dir.listFiles()?.filterNot { isHiddenSystemEntry(it) }.orEmpty()
        return children.map { child -> buildEntry(child, origins) }
    }

    /** Looks up a single visible file or folder by [relativePath]. */
    fun getEntry(relativePath: String): FileEntry? {
        val norm = FilesFormatting.normalizeRelativePath(relativePath)
        if (norm.isEmpty()) return null
        val file = resolveSafe(norm)
        if (!file.exists() || isHiddenSystemEntry(file)) return null
        return buildEntry(file, loadOrigins())
    }

    /** Recursively searches all visible folders and files under [rootDir]. */
    fun search(query: String): List<FileEntry> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val origins = loadOrigins()
        val all = mutableListOf<FileEntry>()
        fun walk(dir: File) {
            val children = dir.listFiles()?.filterNot { isHiddenSystemEntry(it) }.orEmpty()
            for (child in children) {
                all.add(buildEntry(child, origins))
                if (child.isDirectory) walk(child)
            }
        }
        if (rootDir.exists() && rootDir.isDirectory) walk(rootDir)
        return FilesFormatting.filterSearch(all, q)
    }

    /** Lists relative paths of all visible folders under [rootDir]. */
    fun listAllFolderPaths(): List<String> {
        val paths = mutableListOf<String>()
        fun walk(dir: File, prefix: String) {
            val children = dir.listFiles()?.filter { it.isDirectory && !isHiddenSystemEntry(it) }.orEmpty()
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
        return buildEntry(target, loadOrigins())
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
        if (trimmed == source.name) return buildEntry(source, loadOrigins())
        val dest = File(parent, trimmed)
        if (!source.renameTo(dest)) {
            throw IOException("Could not rename ${source.name} to $trimmed")
        }
        val newRel = toRelativePath(dest) ?: trimmed
        remapOriginPrefix(norm, newRel)
        return buildEntry(dest, loadOrigins())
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
            if (!source.exists()) continue
            if (source.isDirectory && (targetNorm == norm || targetNorm.startsWith("$norm/"))) {
                throw IllegalArgumentException("Cannot move a folder into itself.")
            }
            if (FilesFormatting.parentPathOf(norm) == targetNorm) {
                moved.add(buildEntry(source, loadOrigins()))
                continue
            }
            val dest = uniqueChildFile(targetDir, source.name)
            moveFileOrDirectory(source, dest)
            val newRel = toRelativePath(dest) ?: dest.name
            remapOriginPrefix(norm, newRel)
            moved.add(buildEntry(dest, loadOrigins()))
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
            if (!source.exists()) continue
            if (source.isDirectory && (targetNorm == norm || targetNorm.startsWith("$norm/"))) {
                throw IllegalArgumentException("Cannot copy a folder into itself.")
            }
            val dest = uniqueChildFile(targetDir, source.name)
            copyFileOrDirectory(source, dest)
            val newRel = toRelativePath(dest) ?: dest.name
            origins[norm]?.let { setOriginInfo(newRel, it) }
            copied.add(buildEntry(dest, loadOrigins()))
        }
        return copied
    }

    /**
     * 1-step reversible Delete: moves each entry in [relativePaths] into `.RamsDeleted/items/<id>/`
     * and appends its metadata record to `.RamsDeleted/index.json`. Never auto-emptied.
     */
    fun deleteEntries(
        relativePaths: List<String>,
        nowMs: Long = System.currentTimeMillis(),
    ): List<DeletedEntry> {
        ensureTrashDirs()
        val origins = loadOrigins()
        val currentIndex = readDeletedIndex().toMutableList()
        val added = mutableListOf<DeletedEntry>()
        for (raw in relativePaths) {
            val norm = FilesFormatting.normalizeRelativePath(raw)
            if (norm.isEmpty()) continue
            val source = resolveSafe(norm)
            if (!source.exists() || isHiddenSystemEntry(source)) continue
            val sizeBytes = computeSizeBytes(source)
            val id = UUID.randomUUID().toString()
            val slotDir = File(trashItemsDir, id)
            slotDir.mkdirs()
            val trashTarget = File(slotDir, source.name)
            moveFileOrDirectory(source, trashTarget)
            val entry = DeletedEntry(
                id = id,
                name = source.name,
                isDirectory = trashTarget.isDirectory,
                originalRelativePath = norm,
                originalParentPath = FilesFormatting.parentPathOf(norm),
                sizeBytes = sizeBytes,
                deletedAtMs = nowMs,
                trashFileName = source.name,
                originInfo = origins[norm],
            )
            currentIndex.add(0, entry)
            added.add(entry)
        }
        if (added.isNotEmpty()) {
            writeDeletedIndex(currentIndex)
        }
        return added
    }

    /** Lists all items in `.RamsDeleted/`, newest-deleted first. */
    fun listDeleted(): List<DeletedEntry> =
        readDeletedIndex()
            .filter { File(File(trashItemsDir, it.id), it.trashFileName).exists() }
            .sortedByDescending { it.deletedAtMs }

    /** Looks up a single deleted entry by [id]. */
    fun getDeleted(id: String): DeletedEntry? =
        listDeleted().firstOrNull { it.id == id }

    /**
     * Restores a deleted item from `.RamsDeleted/` back to its original folder (recreating missing
     * parent folders and disambiguating if a new item with the same name now exists).
     */
    fun putBack(deletedId: String): FileEntry? {
        val currentIndex = readDeletedIndex().toMutableList()
        val idx = currentIndex.indexOfFirst { it.id == deletedId }
        if (idx < 0) return null
        val entry = currentIndex[idx]
        val slotDir = File(trashItemsDir, entry.id)
        val trashFile = File(slotDir, entry.trashFileName)
        if (!trashFile.exists()) {
            currentIndex.removeAt(idx)
            writeDeletedIndex(currentIndex)
            return null
        }
        val parentDir = resolveSafe(entry.originalParentPath)
        if (!parentDir.exists()) parentDir.mkdirs()
        val restored = uniqueChildFile(parentDir, entry.name)
        moveFileOrDirectory(trashFile, restored)
        slotDir.deleteRecursively()
        currentIndex.removeAt(idx)
        writeDeletedIndex(currentIndex)
        val restoredRel = toRelativePath(restored) ?: restored.name
        if (entry.originInfo != null) {
            setOriginInfo(restoredRel, entry.originInfo)
        }
        return buildEntry(restored, loadOrigins())
    }

    /**
     * 2-step permanent Erase: removes every file and folder in `.RamsDeleted/` for good and clears
     * the trash index. Returns the number of erased entries.
     */
    fun eraseAllDeleted(): Int {
        val current = listDeleted()
        if (trashItemsDir.exists()) {
            trashItemsDir.listFiles()?.forEach { it.deleteRecursively() }
        }
        writeDeletedIndex(emptyList())
        return current.size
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

    /** Reads free and total bytes on [rootDir]. */
    fun storageSummary(): StorageSummary {
        val target = if (rootDir.exists()) rootDir else rootDir.parentFile ?: File("/")
        return StorageSummary(
            freeBytes = target.usableSpace,
            totalBytes = target.totalSpace,
        )
    }

    private fun buildEntry(file: File, origins: Map<String, String>): FileEntry {
        val rel = toRelativePath(file) ?: file.name
        val isDir = file.isDirectory
        val directChildren = if (isDir) {
            file.listFiles()?.filterNot { isHiddenSystemEntry(it) }.orEmpty()
        } else {
            emptyList()
        }
        val directFolders = directChildren.count { it.isDirectory }
        val directFiles = directChildren.count { !it.isDirectory }
        val sizeBytes = if (isDir) computeSizeBytes(file) else file.length()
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
        if (!file.exists()) return 0L
        if (!file.isDirectory) return file.length()
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.add(file)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            val children = current.listFiles() ?: continue
            for (child in children) {
                if (isHiddenSystemEntry(child)) continue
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
        if (source.isDirectory) {
            if (!dest.exists() && !dest.mkdirs()) {
                throw IOException("Could not create directory ${dest.name}")
            }
            val children = source.listFiles().orEmpty()
            for (child in children) {
                copyFileOrDirectory(child, File(dest, child.name))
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

    private fun readDeletedIndex(): List<DeletedEntry> {
        if (!trashIndexFile.exists()) return emptyList()
        return try {
            RamsJson.parseDeletedList(trashIndexFile.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeDeletedIndex(entries: List<DeletedEntry>) {
        ensureTrashDirs()
        val tmp = File(trashRoot, "index.json.tmp")
        tmp.writeText(RamsJson.encodeDeletedList(entries), Charsets.UTF_8)
        if (!tmp.renameTo(trashIndexFile)) {
            trashIndexFile.writeText(RamsJson.encodeDeletedList(entries), Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun loadOrigins(): Map<String, String> {
        if (!originsFile.exists()) return emptyMap()
        return try {
            RamsJson.parseStringMap(originsFile.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun writeOrigins(origins: Map<String, String>) {
        ensureTrashDirs()
        val tmp = File(trashRoot, "origins.json.tmp")
        tmp.writeText(RamsJson.encodeStringMap(origins), Charsets.UTF_8)
        if (!tmp.renameTo(originsFile)) {
            originsFile.writeText(RamsJson.encodeStringMap(origins), Charsets.UTF_8)
            tmp.delete()
        }
    }
}

/**
 * Minimal, dependency-free strict JSON encoder/decoder for `.RamsDeleted/index.json` and
 * `origins.json` so [FilesRepository] runs identically on the host JVM and Android without
 * `org.json` stubs.
 */
internal object RamsJson {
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
        val raw = Parser(json).parseValue() as? List<*> ?: return emptyList()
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
            )
        }
    }

    fun parseStringMap(json: String): Map<String, String> {
        val raw = Parser(json).parseValue() as? Map<*, *> ?: return emptyMap()
        val out = LinkedHashMap<String, String>(raw.size)
        for ((k, v) in raw) {
            if (k is String && v is String) out[k] = v
        }
        return out
    }

    private class Parser(private val src: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWs()
            if (pos >= src.length) return null
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> { pos += 4; true }
                'f' -> { pos += 5; false }
                'n' -> { pos += 4; null }
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (pos < src.length) {
                skipWs()
                val key = parseString()
                skipWs()
                if (pos < src.length && src[pos] == ':') pos++
                val value = parseValue()
                map[key] = value
                skipWs()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else if (pos < src.length && src[pos] == '}') {
                    pos++
                    break
                } else {
                    break
                }
            }
            return map
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = mutableListOf<Any?>()
            skipWs()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (pos < src.length) {
                list.add(parseValue())
                skipWs()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else if (pos < src.length && src[pos] == ']') {
                    pos++
                    break
                } else {
                    break
                }
            }
            return list
        }

        private fun parseString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) break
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
                                if (pos + 4 <= src.length) {
                                    val hex = src.substring(pos, pos + 4)
                                    sb.append(hex.toInt(16).toChar())
                                    pos += 4
                                }
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun parseNumber(): Long {
            val start = pos
            if (pos < src.length && src[pos] == '-') pos++
            while (pos < src.length && src[pos].isDigit()) pos++
            return src.substring(start, pos).toLongOrNull() ?: 0L
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }
}

/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.files

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import org.vibeos.rams.design.RamsScreen
import java.io.File

/** Navigation destinations within [RamsFilesApp]. */
sealed class FilesRoute {
    data class Folder(val relativePath: String) : FilesRoute()
    data class FileDetail(
        val relativePath: String,
        val backLabelOverride: String? = null,
        val returnToCallerOnBack: Boolean = false,
    ) : FilesRoute()

    data class Viewer(
        val relativePath: String,
        val viewerKind: InternalViewerKind,
        val backToDetail: FileDetail,
    ) : FilesRoute()

    data class Rename(
        val targetPath: String,
        val isFolder: Boolean,
        val returnRoute: FilesRoute,
    ) : FilesRoute()

    data class NewFolder(
        val parentPath: String,
        val returnRoute: FilesRoute,
    ) : FilesRoute()

    data class Select(val folderPath: String) : FilesRoute()

    data class MoveCopy(
        val isCopy: Boolean,
        val sourcePaths: List<String>,
        val currentFolderPath: String,
        val backLabel: String,
        val returnRoute: FilesRoute,
    ) : FilesRoute()

    data class Share(
        val targetPaths: List<String>,
        val backLabel: String,
        val returnRoute: FilesRoute,
    ) : FilesRoute()

    data object Deleted : FilesRoute()
    data class DeletedDetail(val deletedId: String) : FilesRoute()
    data object Erase : FilesRoute()
}

/**
 * Resolves how [entry] can be opened on this device: internally in Files ("Opens in Files"),
 * via an installed third-party / system app ("Opens in <App>"), or not at all
 * ("No app on this phone opens it").
 */
object FilesOpenResolver {
    private const val FILE_PROVIDER_AUTHORITY = "org.vibeos.files.provider"
    private const val MESSAGES_PACKAGE = "org.vibeos.messages"
    private const val MAIL_PACKAGE = "org.vibeos.mail"

    fun resolveCapability(context: Context, file: File): OpenCapability {
        val mime = FilesFormatting.inferMimeType(file.name)
        val internal = FilesFormatting.detectInternalViewer(file.name, mime)
        if (internal != null) {
            return OpenCapability.Internal(internal)
        }
        val intent = buildViewIntent(context, file, mime)
        val matches = context.packageManager.queryIntentActivities(
            intent,
            PackageManager.MATCH_DEFAULT_ONLY,
        ).filter { it.activityInfo?.packageName != context.packageName }
        val first = matches.firstOrNull() ?: return OpenCapability.None
        val label = first.loadLabel(context.packageManager)?.toString()?.trim()
            .takeUnless { it.isNullOrEmpty() } ?: first.activityInfo.packageName
        return OpenCapability.External(label)
    }

    fun openExternally(context: Context, file: File): Boolean {
        val mime = FilesFormatting.inferMimeType(file.name)
        val intent = buildViewIntent(context, file, mime)
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareToApp(context: Context, files: List<File>, toMail: Boolean): Boolean {
        if (files.isEmpty()) return false
        val uris = ArrayList<Uri>(files.map { uriForFile(context, it) })
        val mime = if (files.size == 1) FilesFormatting.inferMimeType(files.first().name) else "*/*"
        val targetPkg = if (toMail) MAIL_PACKAGE else MESSAGES_PACKAGE
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mime
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
        }.apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            `package` = targetPkg
        }
        val canHandleTargeted = context.packageManager.resolveActivity(
            intent,
            PackageManager.MATCH_DEFAULT_ONLY,
        ) != null
        return try {
            if (canHandleTargeted) {
                context.startActivity(intent)
            } else {
                intent.`package` = null
                context.startActivity(Intent.createChooser(intent, "Share"))
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun uriForFile(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, FILE_PROVIDER_AUTHORITY, file)

    private fun buildViewIntent(context: Context, file: File, mime: String): Intent {
        val uri = try {
            uriForFile(context, file)
        } catch (_: IllegalArgumentException) {
            Uri.fromFile(file)
        }
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}

/**
 * Main RamsFiles activity hosting the full 14-screen RamsOS file manager and built-in PDF/image/text
 * viewer. Supports `MAIN`/`LAUNCHER`/`APP_FILES`, `ACTION_VIEW_DOWNLOADS`, and `ACTION_VIEW` with
 * optional `EXTRA_BACK_LABEL` / `EXTRA_ORIGIN_INFO` (used when opening attachments from Mail).
 */
class FilesActivity : ComponentActivity() {
    companion object {
        const val EXTRA_BACK_LABEL = "org.vibeos.files.EXTRA_BACK_LABEL"
        const val EXTRA_ORIGIN_INFO = "org.vibeos.files.EXTRA_ORIGIN_INFO"
        const val MAIL_PROVIDER_AUTHORITY = "org.vibeos.mail.provider"
        private const val MAX_IMPORT_BYTES = 256L * 1024L * 1024L
        private const val MAX_ORIGIN_INFO_CHARS = 256

        fun importContentUriForView(
            context: Context,
            intent: Intent,
            repository: FilesRepository,
        ): FilesRoute? {
            val uri = intent.data ?: return null
            if (uri.scheme != "content") return null
            val fromMail = uri.authority == MAIL_PROVIDER_AUTHORITY
            val rawName = resolveContentDisplayName(context, uri)
            val safeName = sanitizeImportedFileName(rawName)
            val targetFolderRel = if (fromMail) {
                "Mail"
            } else if (repository.resolveSafe("Downloads").isDirectory) {
                "Downloads"
            } else {
                "Download"
            }
            val targetDir = repository.resolveSafe(targetFolderRel)
            if (!targetDir.exists() && !targetDir.mkdirs()) return null

            val tempFile = File(targetDir, ".import-${System.nanoTime()}.tmp")
            var moved = false
            try {
                val input = context.contentResolver.openInputStream(uri) ?: return null
                var totalBytes = 0L
                input.use { src ->
                    tempFile.outputStream().use { dst ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = src.read(buf)
                            if (n < 0) break
                            totalBytes += n
                            if (totalBytes > MAX_IMPORT_BYTES) return null
                            dst.write(buf, 0, n)
                        }
                    }
                }
                val existing = File(targetDir, safeName)
                val destFile = if (existing.isFile && filesIdentical(existing, tempFile)) {
                    existing
                } else {
                    val unique = chooseUniqueDestination(targetDir, safeName)
                    if (tempFile.renameTo(unique)) {
                        moved = true
                        unique
                    } else {
                        tempFile.copyTo(unique, overwrite = false)
                        unique
                    }
                }
                val rel = repository.toRelativePath(destFile) ?: return null
                if (rel.isEmpty()) return null
                val backLabel = if (fromMail) intent.getStringExtra(EXTRA_BACK_LABEL) else null
                if (fromMail) {
                    val originInfo = intent.getStringExtra(EXTRA_ORIGIN_INFO)
                        ?.trim()
                        ?.take(MAX_ORIGIN_INFO_CHARS)
                    if (!originInfo.isNullOrBlank()) {
                        repository.setOriginInfo(rel, originInfo)
                    }
                }
                return FilesRoute.FileDetail(
                    relativePath = rel,
                    backLabelOverride = backLabel,
                    returnToCallerOnBack = true,
                )
            } catch (_: Exception) {
                return null
            } finally {
                if (!moved && tempFile.exists()) {
                    tempFile.delete()
                }
            }
        }

        private fun resolveContentDisplayName(context: Context, uri: Uri): String {
            try {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { c ->
                    if (c.moveToFirst()) {
                        val name = c.getString(0)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            } catch (_: Exception) {
                // Fall back to URI last path segment.
            }
            return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                ?: "Attachment"
        }

        private fun sanitizeImportedFileName(raw: String): String {
            val cleaned = raw
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .replace(Regex("""[\u0000-\u001F\u007F]"""), "")
                .trim()
                .trimStart('.')
            return if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") {
                "Attachment"
            } else {
                cleaned
            }
        }

        private fun chooseUniqueDestination(dir: File, safeName: String): File {
            var candidate = File(dir, safeName)
            if (!candidate.exists()) return candidate
            val dot = safeName.lastIndexOf('.')
            val stem = if (dot > 0) safeName.substring(0, dot) else safeName
            val ext = if (dot > 0) safeName.substring(dot) else ""
            var idx = 2
            while (candidate.exists() && idx < 1000) {
                candidate = File(dir, "$stem ($idx)$ext")
                idx++
            }
            return candidate
        }

        private fun filesIdentical(a: File, b: File): Boolean {
            if (a.length() != b.length()) return false
            a.inputStream().use { inA ->
                b.inputStream().use { inB ->
                    val bufA = ByteArray(8192)
                    val bufB = ByteArray(8192)
                    while (true) {
                        val nA = inA.read(bufA)
                        val nB = inB.read(bufB)
                        if (nA != nB) return false
                        if (nA < 0) return true
                        for (i in 0 until nA) {
                            if (bufA[i] != bufB[i]) return false
                        }
                    }
                }
            }
        }
    }

    private var activeIntentState = mutableStateOf<Intent?>(null)
    private var resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        activeIntentState.value = intent
        val repository = FilesRepository(Environment.getExternalStorageDirectory())

        setContent {
            val tick = resumeTick.intValue
            val hasAccess = remember(tick) { Environment.isExternalStorageManager() }
            val initialIntent = activeIntentState.value
            val startRoute = remember(initialIntent, hasAccess) {
                if (hasAccess) {
                    resolveInitialRoute(initialIntent, repository)
                } else {
                    FilesRoute.Folder("")
                }
            }

            if (!hasAccess) {
                RamsScreen {
                    FilesPermissionNeededContent(
                        onOpenPermissionSettings = { openAllFilesPermissionSettings() },
                        onClose = { finish() },
                    )
                }
            } else {
                RamsFilesApp(
                    repository = repository,
                    initialRoute = startRoute,
                    capabilityResolver = { file -> FilesOpenResolver.resolveCapability(this, file) },
                    onOpenExternal = { file -> FilesOpenResolver.openExternally(this, file) },
                    onShareFiles = { files, toMail ->
                        FilesOpenResolver.shareToApp(this, files, toMail)
                    },
                    onCloseApp = { finish() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        activeIntentState.value = intent
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue += 1
    }

    private fun openAllFilesPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:$packageName"),
        )
        try {
            startActivity(intent)
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
    }

    private fun resolveInitialRoute(intent: Intent?, repository: FilesRepository): FilesRoute {
        if (intent == null) return FilesRoute.Folder("")
        if (intent.action == DownloadManager.ACTION_VIEW_DOWNLOADS) {
            val downloads = when {
                repository.resolveSafe("Downloads").isDirectory -> "Downloads"
                repository.resolveSafe("Download").isDirectory -> "Download"
                else -> ""
            }
            return FilesRoute.Folder(downloads)
        }
        if (intent.action == Intent.ACTION_VIEW) {
            val uri = intent.data
            if (uri?.scheme == "content") {
                val imported = importContentUriForView(this, intent, repository)
                if (imported != null) return imported
            }
            val path = uri?.path?.takeIf { uri.scheme == "file" }
            if (path != null) {
                val rel = repository.toRelativePath(File(path))
                if (rel != null && rel.isNotEmpty()) {
                    val backLabel = intent.getStringExtra(EXTRA_BACK_LABEL)
                    val originInfo = intent.getStringExtra(EXTRA_ORIGIN_INFO)
                    if (!originInfo.isNullOrBlank()) {
                        repository.setOriginInfo(rel, originInfo)
                    }
                    return FilesRoute.FileDetail(
                        relativePath = rel,
                        backLabelOverride = backLabel,
                        returnToCallerOnBack = backLabel != null,
                    )
                }
            }
        }
        return FilesRoute.Folder("")
    }
}

/**
 * Stateful RamsFiles navigation host. Separated from [FilesActivity] so Robolectric UI flow tests
 * can drive the real repository and every screen end-to-end without external storage permissions.
 */
@Composable
fun RamsFilesApp(
    repository: FilesRepository,
    initialRoute: FilesRoute = FilesRoute.Folder(""),
    nowProvider: () -> Long = { System.currentTimeMillis() },
    capabilityResolver: (File) -> OpenCapability = { file ->
        val internal = FilesFormatting.detectInternalViewer(file.name)
        if (internal != null) OpenCapability.Internal(internal) else OpenCapability.None
    },
    onOpenExternal: (File) -> Unit = {},
    onShareFiles: (List<File>, Boolean) -> Unit = { _, _ -> },
    onCloseApp: () -> Unit = {},
) {
    var route by remember(initialRoute) { mutableStateOf(initialRoute) }
    var searchQuery by remember { mutableStateOf("") }
    var refreshTick by remember { mutableIntStateOf(0) }
    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var draftName by remember { mutableStateOf("") }
    var chosenDestination by remember { mutableStateOf<String?>(null) }

    fun reload() {
        refreshTick += 1
    }

    fun navigateBack() {
        when (val r = route) {
            is FilesRoute.Folder -> {
                if (r.relativePath.isEmpty()) {
                    onCloseApp()
                } else {
                    route = FilesRoute.Folder(FilesFormatting.parentPathOf(r.relativePath))
                }
            }
            is FilesRoute.FileDetail -> {
                if (r.returnToCallerOnBack) {
                    onCloseApp()
                } else {
                    route = FilesRoute.Folder(FilesFormatting.parentPathOf(r.relativePath))
                }
            }
            is FilesRoute.Viewer -> route = r.backToDetail
            is FilesRoute.Rename -> route = r.returnRoute
            is FilesRoute.NewFolder -> route = r.returnRoute
            is FilesRoute.Select -> {
                selectedPaths = emptySet()
                route = FilesRoute.Folder(r.folderPath)
            }
            is FilesRoute.MoveCopy -> {
                chosenDestination = null
                route = r.returnRoute
            }
            is FilesRoute.Share -> route = r.returnRoute
            FilesRoute.Deleted -> route = FilesRoute.Folder("")
            is FilesRoute.DeletedDetail -> route = FilesRoute.Deleted
            FilesRoute.Erase -> route = FilesRoute.Deleted
        }
    }

    BackHandler(enabled = true) { navigateBack() }

    val nowMs = remember(refreshTick, route) { nowProvider() }

    RamsScreen(modifier = Modifier.imePadding()) {
        when (val current = route) {
            is FilesRoute.Folder -> {
                val entries = remember(current.relativePath, refreshTick) {
                    repository.listDirectory(current.relativePath)
                }
                val (folders, files) = remember(entries) { FilesFormatting.sortEntries(entries) }
                if (current.relativePath.isEmpty()) {
                    val searchResults = remember(searchQuery, refreshTick) {
                        if (searchQuery.trim().isEmpty()) emptyList() else repository.search(searchQuery)
                    }
                    val deleted = remember(refreshTick) { repository.listDeleted() }
                    val storage = remember(refreshTick) { repository.storageSummary() }
                    FilesMainContent(
                        folders = folders,
                        files = files,
                        searchQuery = searchQuery,
                        searchResults = searchResults,
                        deletedCount = deleted.size,
                        deletedTotalBytes = deleted.sumOf { it.sizeBytes },
                        storageSummary = storage,
                        nowMs = nowMs,
                        onSearchChange = { searchQuery = it },
                        onOpenFolder = { folder ->
                            searchQuery = ""
                            route = FilesRoute.Folder(folder.relativePath)
                        },
                        onOpenFile = { file ->
                            route = FilesRoute.FileDetail(file.relativePath)
                        },
                        onOpenDeleted = { route = FilesRoute.Deleted },
                        onNewFolder = {
                            draftName = ""
                            route = FilesRoute.NewFolder("", current)
                        },
                        onSelect = {
                            selectedPaths = emptySet()
                            route = FilesRoute.Select("")
                        },
                        onClose = onCloseApp,
                    )
                } else {
                    val folderName = FilesFormatting.displayNameOfFolder(current.relativePath)
                    val parentName = FilesFormatting.displayNameOfFolder(
                        FilesFormatting.parentPathOf(current.relativePath),
                    )
                    FilesFolderContent(
                        folderName = folderName,
                        parentName = parentName,
                        folders = folders,
                        files = files,
                        nowMs = nowMs,
                        onBack = { navigateBack() },
                        onClose = onCloseApp,
                        onOpenFolder = { sub -> route = FilesRoute.Folder(sub.relativePath) },
                        onOpenFile = { file -> route = FilesRoute.FileDetail(file.relativePath) },
                        onRenameFolder = {
                            draftName = folderName
                            route = FilesRoute.Rename(current.relativePath, isFolder = true, returnRoute = current)
                        },
                        onNewFolder = {
                            draftName = ""
                            route = FilesRoute.NewFolder(current.relativePath, current)
                        },
                        onSelect = {
                            selectedPaths = emptySet()
                            route = FilesRoute.Select(current.relativePath)
                        },
                    )
                }
            }

            is FilesRoute.FileDetail -> {
                val entry = remember(current.relativePath, refreshTick) {
                    repository.getEntry(current.relativePath)
                }
                if (entry == null) {
                    LaunchedEffect(current.relativePath) { navigateBack() }
                } else {
                    val file = remember(entry.relativePath) { repository.resolveSafe(entry.relativePath) }
                    val capability = remember(entry.relativePath, entry.lastModifiedMs) {
                        capabilityResolver(file)
                    }
                    val backLabel = current.backLabelOverride ?: entry.parentDisplayName
                    FilesFileContent(
                        entry = entry,
                        backLabel = backLabel,
                        openCapability = capability,
                        nowMs = nowMs,
                        onBack = { navigateBack() },
                        onClose = onCloseApp,
                        onRename = {
                            draftName = entry.name
                            route = FilesRoute.Rename(entry.relativePath, isFolder = false, returnRoute = current)
                        },
                        onShare = {
                            route = FilesRoute.Share(
                                targetPaths = listOf(entry.relativePath),
                                backLabel = entry.name,
                                returnRoute = current,
                            )
                        },
                        onMove = {
                            chosenDestination = null
                            route = FilesRoute.MoveCopy(
                                isCopy = false,
                                sourcePaths = listOf(entry.relativePath),
                                currentFolderPath = entry.parentRelativePath,
                                backLabel = entry.name,
                                returnRoute = current,
                            )
                        },
                        onCopy = {
                            chosenDestination = null
                            route = FilesRoute.MoveCopy(
                                isCopy = true,
                                sourcePaths = listOf(entry.relativePath),
                                currentFolderPath = entry.parentRelativePath,
                                backLabel = entry.name,
                                returnRoute = current,
                            )
                        },
                        onDelete = {
                            repository.deleteEntries(listOf(entry.relativePath), nowProvider())
                            reload()
                            if (current.returnToCallerOnBack) {
                                onCloseApp()
                            } else {
                                route = FilesRoute.Folder(entry.parentRelativePath)
                            }
                        },
                        onOpen = {
                            when (capability) {
                                is OpenCapability.Internal -> {
                                    route = FilesRoute.Viewer(entry.relativePath, capability.kind, current)
                                }
                                is OpenCapability.External -> onOpenExternal(file)
                                OpenCapability.None -> Unit
                            }
                        },
                    )
                }
            }

            is FilesRoute.Viewer -> {
                val file = remember(current.relativePath) { repository.resolveSafe(current.relativePath) }
                FilesViewerContent(
                    file = file,
                    displayName = file.name,
                    viewerKind = current.viewerKind,
                    onBack = { route = current.backToDetail },
                    onClose = onCloseApp,
                )
            }

            is FilesRoute.Rename -> {
                val originalName = FilesFormatting.displayNameOfFolder(current.targetPath)
                val parentPath = FilesFormatting.parentPathOf(current.targetPath)
                val siblingNames = remember(parentPath, refreshTick) {
                    repository.listDirectory(parentPath).map { it.name }.toSet()
                }
                val validation = FilesFormatting.validateEntryName(
                    rawName = draftName,
                    existingNames = siblingNames,
                    currentName = originalName,
                )
                FilesRenameContent(
                    originalName = originalName,
                    draftName = draftName,
                    validation = validation,
                    onDraftChange = { draftName = it },
                    onBack = { route = current.returnRoute },
                    onSave = {
                        val renamed = repository.renameEntry(current.targetPath, draftName)
                        reload()
                        route = if (current.isFolder) {
                            FilesRoute.Folder(renamed.relativePath)
                        } else {
                            val prev = current.returnRoute as? FilesRoute.FileDetail
                            FilesRoute.FileDetail(
                                relativePath = renamed.relativePath,
                                backLabelOverride = prev?.backLabelOverride,
                                returnToCallerOnBack = prev?.returnToCallerOnBack ?: false,
                            )
                        }
                    },
                )
            }

            is FilesRoute.NewFolder -> {
                val parentName = FilesFormatting.displayNameOfFolder(current.parentPath)
                val siblingNames = remember(current.parentPath, refreshTick) {
                    repository.listDirectory(current.parentPath).map { it.name }.toSet()
                }
                val validation = FilesFormatting.validateEntryName(
                    rawName = draftName,
                    existingNames = siblingNames,
                )
                FilesNewFolderContent(
                    parentName = parentName,
                    draftName = draftName,
                    validation = validation,
                    onDraftChange = { draftName = it },
                    onBack = { route = current.returnRoute },
                    onSave = {
                        val created = repository.createFolder(current.parentPath, draftName)
                        reload()
                        if (current.returnRoute is FilesRoute.MoveCopy) {
                            chosenDestination = created.relativePath
                        }
                        route = current.returnRoute
                    },
                )
            }

            is FilesRoute.Select -> {
                val entries = remember(current.folderPath, refreshTick) {
                    repository.listDirectory(current.folderPath)
                }
                val (folders, files) = remember(entries) { FilesFormatting.sortEntries(entries) }
                val folderName = FilesFormatting.displayNameOfFolder(current.folderPath)
                FilesSelectContent(
                    backLabel = folderName,
                    folders = folders,
                    files = files,
                    selectedPaths = selectedPaths,
                    nowMs = nowMs,
                    onToggleSelect = { entry ->
                        selectedPaths = if (entry.relativePath in selectedPaths) {
                            selectedPaths - entry.relativePath
                        } else {
                            selectedPaths + entry.relativePath
                        }
                    },
                    onMove = {
                        chosenDestination = null
                        route = FilesRoute.MoveCopy(
                            isCopy = false,
                            sourcePaths = selectedPaths.toList(),
                            currentFolderPath = current.folderPath,
                            backLabel = "Select",
                            returnRoute = current,
                        )
                    },
                    onCopy = {
                        chosenDestination = null
                        route = FilesRoute.MoveCopy(
                            isCopy = true,
                            sourcePaths = selectedPaths.toList(),
                            currentFolderPath = current.folderPath,
                            backLabel = "Select",
                            returnRoute = current,
                        )
                    },
                    onDeleteSelected = {
                        repository.deleteEntries(selectedPaths.toList(), nowProvider())
                        selectedPaths = emptySet()
                        reload()
                        route = FilesRoute.Folder(current.folderPath)
                    },
                    onShareSelected = {
                        route = FilesRoute.Share(
                            targetPaths = selectedPaths.toList(),
                            backLabel = "Select",
                            returnRoute = current,
                        )
                    },
                    onBack = { navigateBack() },
                    onClose = onCloseApp,
                )
            }

            is FilesRoute.MoveCopy -> {
                val sourceEntries = remember(current.sourcePaths, refreshTick) {
                    current.sourcePaths.mapNotNull { repository.getEntry(it) }
                }
                val allFolders = remember(refreshTick) { repository.listAllFolderPaths() }
                val movingDirs = sourceEntries.filter { it.isDirectory }.map { it.relativePath }.toSet()
                val destinations = remember(allFolders, current.currentFolderPath, movingDirs, sourceEntries.size) {
                    FilesFormatting.buildFlatFolderDestinations(
                        allFolderPaths = allFolders,
                        currentParentPath = current.currentFolderPath,
                        movingFolderPaths = movingDirs,
                        pluralItems = sourceEntries.size != 1,
                    )
                }
                val currentFolderName = FilesFormatting.displayNameOfFolder(current.currentFolderPath)
                FilesMoveCopyContent(
                    isCopy = current.isCopy,
                    backLabel = current.backLabel,
                    summaryText = FilesFormatting.formatMoveCopySummary(sourceEntries, currentFolderName),
                    destinations = destinations,
                    chosenPath = chosenDestination,
                    onChooseDestination = { chosenDestination = it },
                    onNewFolder = {
                        draftName = ""
                        val newParent = chosenDestination ?: current.currentFolderPath
                        route = FilesRoute.NewFolder(newParent, current)
                    },
                    onConfirm = {
                        val dest = chosenDestination ?: return@FilesMoveCopyContent
                        if (current.isCopy) {
                            repository.copyEntries(current.sourcePaths, dest)
                        } else {
                            repository.moveEntries(current.sourcePaths, dest)
                        }
                        selectedPaths = emptySet()
                        chosenDestination = null
                        reload()
                        route = FilesRoute.Folder(dest)
                    },
                    onBack = { navigateBack() },
                    onClose = onCloseApp,
                )
            }

            is FilesRoute.Share -> {
                val targetEntries = remember(current.targetPaths, refreshTick) {
                    current.targetPaths.mapNotNull { repository.getEntry(it) }
                }
                val targetFiles = remember(targetEntries) {
                    targetEntries.filterNot { it.isDirectory }.map { repository.resolveSafe(it.relativePath) }
                }
                FilesShareContent(
                    backLabel = current.backLabel,
                    summaryText = FilesFormatting.formatShareSummary(targetEntries),
                    onShareMessages = { onShareFiles(targetFiles, false) },
                    onShareMail = { onShareFiles(targetFiles, true) },
                    onBack = { navigateBack() },
                    onClose = onCloseApp,
                )
            }

            FilesRoute.Deleted -> {
                val deleted = remember(refreshTick) { repository.listDeleted() }
                FilesDeletedContent(
                    entries = deleted,
                    nowMs = nowMs,
                    onOpenDeletedEntry = { entry -> route = FilesRoute.DeletedDetail(entry.id) },
                    onOpenErase = { route = FilesRoute.Erase },
                    onBack = { route = FilesRoute.Folder("") },
                    onClose = onCloseApp,
                )
            }

            is FilesRoute.DeletedDetail -> {
                val entry = remember(current.deletedId, refreshTick) {
                    repository.getDeleted(current.deletedId)
                }
                if (entry == null) {
                    LaunchedEffect(current.deletedId) { route = FilesRoute.Deleted }
                } else {
                    FilesDeletedFileContent(
                        entry = entry,
                        nowMs = nowMs,
                        onPutBack = {
                            repository.putBack(entry.id)
                            reload()
                            route = FilesRoute.Deleted
                        },
                        onBack = { route = FilesRoute.Deleted },
                        onClose = onCloseApp,
                    )
                }
            }

            FilesRoute.Erase -> {
                val deleted = remember(refreshTick) { repository.listDeleted() }
                FilesEraseContent(
                    count = deleted.size,
                    totalBytes = deleted.sumOf { it.sizeBytes },
                    onEraseForGood = {
                        repository.eraseAllDeleted()
                        reload()
                        route = FilesRoute.Folder("")
                    },
                    onBack = { route = FilesRoute.Deleted },
                    onClose = onCloseApp,
                )
            }
        }
    }
}

/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.files

import android.app.DownloadManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Process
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vibeos.rams.design.RamsScreen
import java.io.File
import java.io.IOException

/** Metadata for a `content://` item received via `ACTION_SEND` / `ACTION_SEND_MULTIPLE`. */
data class SharedIncomingItem(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
)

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

    data class ContentViewer(
        val uri: Uri,
        val displayName: String,
        val viewerKind: InternalViewerKind,
        val backLabel: String = FilesFormatting.ROOT_TITLE,
    ) : FilesRoute()

    data class SaveShared(
        val items: List<SharedIncomingItem>,
        val backLabel: String = "Back",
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
 * Resolves how a file can be opened on this device: internally in Files ("Opens in Files"),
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
        val intent = buildViewIntent(context, file, mime) ?: return OpenCapability.None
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
        val intent = buildViewIntent(context, file, mime) ?: return false
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareToApp(context: Context, files: List<File>, toMail: Boolean): Boolean {
        if (files.isEmpty()) return false
        val uris = try {
            ArrayList<Uri>(files.map { uriForFile(context, it) })
        } catch (_: IllegalArgumentException) {
            return false
        }
        val mime = if (files.size == 1) FilesFormatting.inferMimeType(files.first().name) else "*/*"
        val targetPkg = if (toMail) MAIL_PACKAGE else MESSAGES_PACKAGE
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uris.first())
                clipData = ClipData.newRawUri(null, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mime
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                val clip = ClipData.newRawUri(null, uris.first())
                for (i in 1 until uris.size) {
                    clip.addItem(ClipData.Item(uris[i]))
                }
                clipData = clip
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

    private fun buildViewIntent(context: Context, file: File, mime: String): Intent? {
        val uri = try {
            uriForFile(context, file)
        } catch (_: IllegalArgumentException) {
            return null
        }
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}

/**
 * Main RamsFiles activity hosting the full 14-screen RamsOS file manager and built-in PDF/image/text
 * viewer. Supports `MAIN`/`LAUNCHER`/`APP_FILES`, `ACTION_VIEW_DOWNLOADS`, `ACTION_VIEW` with
 * optional `EXTRA_BACK_LABEL` / `EXTRA_ORIGIN_INFO` (restricted to platform-signed callers / Mail
 * provider), and `ACTION_SEND` / `ACTION_SEND_MULTIPLE` ("Share -> In Files").
 */
class FilesActivity : ComponentActivity() {
    companion object {
        const val EXTRA_BACK_LABEL = "org.vibeos.files.EXTRA_BACK_LABEL"
        const val EXTRA_ORIGIN_INFO = "org.vibeos.files.EXTRA_ORIGIN_INFO"
        const val MAIL_PROVIDER_AUTHORITY = "org.vibeos.mail.provider"
        private const val MAX_IMPORT_BYTES = 256L * 1024L * 1024L
        private const val MAX_ORIGIN_INFO_CHARS = 256
        private const val MAX_BACK_LABEL_CHARS = 64

        fun importContentUriForView(
            context: Context,
            intent: Intent,
            repository: FilesRepository,
        ): FilesRoute? {
            val uri = intent.data ?: return null
            if (uri.scheme != "content") return null
            val fromMail = uri.authority == MAIL_PROVIDER_AUTHORITY
            val rawName = resolveContentDisplayName(context, uri)
            val resolvedType = intent.type ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
            val safeName = ensureExtensionForMime(
                sanitizeImportedFileName(rawName),
                resolvedType,
            )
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
                val backLabel = if (fromMail) {
                    intent.getStringExtra(EXTRA_BACK_LABEL)?.trim()?.take(MAX_BACK_LABEL_CHARS)
                } else {
                    null
                }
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

        fun resolveDirectContentViewerRoute(
            context: Context,
            intent: Intent,
        ): FilesRoute.ContentViewer? {
            val uri = intent.data ?: return null
            if (uri.scheme != "content") return null
            val displayName = sanitizeImportedFileName(resolveContentDisplayName(context, uri))
            val mime = intent.type ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
            val kind = FilesFormatting.detectInternalViewer(displayName, mime) ?: return null
            return FilesRoute.ContentViewer(
                uri = uri,
                displayName = displayName,
                viewerKind = kind,
                backLabel = FilesFormatting.ROOT_TITLE,
            )
        }

        fun extractSharedIncomingItems(
            context: Context,
            intent: Intent,
        ): List<SharedIncomingItem> {
            val uris = when (intent.action) {
                Intent.ACTION_SEND -> listOfNotNull(
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java),
                )
                Intent.ACTION_SEND_MULTIPLE ->
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                else -> emptyList()
            }.filter { it.scheme == "content" }
            if (uris.isEmpty()) return emptyList()
            val fallbackMime = intent.type
            return uris.map { uri ->
                val (rawName, sizeBytes) = resolveContentMeta(context, uri)
                val itemMime = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: fallbackMime
                val safeName = ensureExtensionForMime(sanitizeImportedFileName(rawName), itemMime)
                SharedIncomingItem(uri = uri, displayName = safeName, sizeBytes = sizeBytes)
            }
        }

        fun copySharedItemsToFolder(
            context: Context,
            items: List<SharedIncomingItem>,
            targetFolderRelativePath: String,
            repository: FilesRepository,
        ): List<FileEntry> {
            val targetDir = repository.resolveSafe(targetFolderRelativePath)
            if (!targetDir.exists() && !targetDir.mkdirs()) {
                throw IOException("Could not create destination folder.")
            }
            if (!targetDir.isDirectory) {
                throw IllegalArgumentException("Destination is not a folder.")
            }
            val saved = mutableListOf<FileEntry>()
            for (item in items) {
                val safeName = sanitizeImportedFileName(item.displayName)
                val dest = chooseUniqueDestination(targetDir, safeName)
                val tempFile = File(targetDir, ".share-${System.nanoTime()}.tmp")
                var moved = false
                try {
                    val input = context.contentResolver.openInputStream(item.uri)
                        ?: throw IOException("Could not read ${item.displayName}.")
                    var totalBytes = 0L
                    input.use { src ->
                        tempFile.outputStream().use { dst ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val n = src.read(buf)
                                if (n < 0) break
                                totalBytes += n
                                if (totalBytes > MAX_IMPORT_BYTES) {
                                    throw IOException("${item.displayName} is too large to copy.")
                                }
                                dst.write(buf, 0, n)
                            }
                        }
                    }
                    if (tempFile.renameTo(dest)) {
                        moved = true
                    } else {
                        tempFile.copyTo(dest, overwrite = false)
                    }
                    val rel = repository.toRelativePath(dest)
                    if (rel != null) {
                        repository.getEntry(rel, includeFolderSize = false)?.let { saved.add(it) }
                    }
                } finally {
                    if (!moved && tempFile.exists()) {
                        tempFile.delete()
                    }
                }
            }
            return saved
        }

        private fun resolveContentDisplayName(context: Context, uri: Uri): String =
            resolveContentMeta(context, uri).first

        private fun resolveContentMeta(context: Context, uri: Uri): Pair<String, Long> {
            var name: String? = null
            var size = 0L
            try {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { c ->
                    if (c.moveToFirst()) {
                        if (!c.isNull(0)) {
                            name = c.getString(0)?.takeIf { it.isNotBlank() }
                        }
                        if (!c.isNull(1)) {
                            size = c.getLong(1).coerceAtLeast(0L)
                        }
                    }
                }
            } catch (_: Exception) {
                // Fall back to URI last path segment.
            }
            val resolvedName = name
                ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                ?: "Attachment"
            return resolvedName to size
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

        private fun ensureExtensionForMime(safeName: String, mimeType: String?): String {
            if (FilesFormatting.extensionOf(safeName).isNotEmpty()) return safeName
            val ext = when (mimeType?.lowercase()) {
                "application/pdf" -> ".pdf"
                "text/plain" -> ".txt"
                "image/jpeg" -> ".jpg"
                "image/png" -> ".png"
                "image/webp" -> ".webp"
                "video/mp4" -> ".mp4"
                else -> ""
            }
            return if (ext.isEmpty()) safeName else "$safeName$ext"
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
    private var intentTokenState = mutableIntStateOf(0)
    private var resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        activeIntentState.value = intent
        intentTokenState.intValue = 1
        val repository = FilesRepository(
            rootDir = Environment.getExternalStorageDirectory(),
            metaDir = File(filesDir, "rams_files_meta"),
        )

        setContent {
            val tick = resumeTick.intValue
            val hasAccess = remember(tick) { Environment.isExternalStorageManager() }
            val initialIntent = activeIntentState.value
            val intentToken = intentTokenState.intValue
            var resolvedRoute by remember { mutableStateOf<FilesRoute>(FilesRoute.Folder("")) }
            var resolvedToken by remember { mutableIntStateOf(0) }

            LaunchedEffect(intentToken, hasAccess) {
                val route = withContext(Dispatchers.IO) {
                    if (hasAccess) {
                        resolveInitialRoute(initialIntent, repository)
                    } else if (initialIntent?.action == Intent.ACTION_VIEW &&
                        initialIntent.data?.scheme == "content"
                    ) {
                        resolveDirectContentViewerRoute(this@FilesActivity, initialIntent)
                            ?: FilesRoute.Folder("")
                    } else {
                        FilesRoute.Folder("")
                    }
                }
                resolvedRoute = route
                resolvedToken = intentToken
            }

            if (!hasAccess && resolvedRoute !is FilesRoute.ContentViewer) {
                RamsScreen {
                    FilesPermissionNeededContent(
                        onOpenPermissionSettings = { openAllFilesPermissionSettings() },
                        onClose = { finish() },
                    )
                }
            } else {
                RamsFilesApp(
                    repository = repository,
                    initialRoute = resolvedRoute,
                    intentToken = resolvedToken,
                    externalRefreshTick = tick,
                    capabilityResolver = { file -> FilesOpenResolver.resolveCapability(this, file) },
                    onOpenExternal = { file -> FilesOpenResolver.openExternally(this, file) },
                    onShareFiles = { files, toMail ->
                        FilesOpenResolver.shareToApp(this, files, toMail)
                    },
                    onSaveSharedItems = { items, destFolder ->
                        copySharedItemsToFolder(this, items, destFolder, repository)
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
        intentTokenState.intValue += 1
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

    private fun isPlatformSignedCaller(): Boolean {
        val callerUid = try {
            launchedFromUid
        } catch (_: Throwable) {
            -1
        }
        if (callerUid < 0) return false
        return try {
            packageManager.checkSignatures(Process.myUid(), callerUid) ==
                PackageManager.SIGNATURE_MATCH
        } catch (_: Throwable) {
            false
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
        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) {
            val sharedItems = extractSharedIncomingItems(this, intent)
            if (sharedItems.isNotEmpty()) {
                return FilesRoute.SaveShared(items = sharedItems, backLabel = "Back")
            }
        }
        if (intent.action == Intent.ACTION_VIEW) {
            val uri = intent.data
            if (uri?.scheme == "content") {
                val imported = importContentUriForView(this, intent, repository)
                if (imported != null) return imported
                val direct = resolveDirectContentViewerRoute(this, intent)
                if (direct != null) return direct
            }
            val path = uri?.path?.takeIf { uri.scheme == "file" }
            if (path != null) {
                val rel = repository.toRelativePath(File(path))
                if (rel != null && rel.isNotEmpty()) {
                    val trusted = isPlatformSignedCaller()
                    val backLabel = if (trusted) {
                        intent.getStringExtra(EXTRA_BACK_LABEL)?.trim()?.take(MAX_BACK_LABEL_CHARS)
                    } else {
                        null
                    }
                    if (trusted) {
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
    intentToken: Int = 0,
    externalRefreshTick: Int = 0,
    nowProvider: () -> Long = { System.currentTimeMillis() },
    capabilityResolver: (File) -> OpenCapability = { file ->
        val internal = FilesFormatting.detectInternalViewer(file.name)
        if (internal != null) OpenCapability.Internal(internal) else OpenCapability.None
    },
    onOpenExternal: (File) -> Unit = {},
    onShareFiles: (List<File>, Boolean) -> Unit = { _, _ -> },
    onSaveSharedItems: (List<SharedIncomingItem>, String) -> List<FileEntry> = { _, _ -> emptyList() },
    onCloseApp: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var route by remember { mutableStateOf(initialRoute) }
    var searchQuery by remember { mutableStateOf("") }
    var refreshTick by remember { mutableIntStateOf(0) }
    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var draftName by remember { mutableStateOf("") }
    var chosenDestination by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(intentToken, initialRoute) {
        if (intentToken > 0) {
            errorMessage = null
            selectedPaths = emptySet()
            chosenDestination = null
            route = initialRoute
        }
    }

    LaunchedEffect(externalRefreshTick) {
        if (externalRefreshTick > 0) {
            refreshTick += 1
        }
    }

    fun reload() {
        refreshTick += 1
    }

    fun navigateTo(next: FilesRoute) {
        errorMessage = null
        route = next
    }

    fun navigateBack() {
        errorMessage = null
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
            is FilesRoute.ContentViewer -> onCloseApp()
            is FilesRoute.SaveShared -> {
                chosenDestination = null
                onCloseApp()
            }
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
                var entries by remember(current.relativePath) { mutableStateOf<List<FileEntry>>(emptyList()) }
                var searchResults by remember { mutableStateOf<List<FileEntry>>(emptyList()) }
                var deleted by remember { mutableStateOf<List<DeletedEntry>>(emptyList()) }
                var storage by remember { mutableStateOf(StorageSummary(0L, 0L)) }

                LaunchedEffect(current.relativePath, refreshTick) {
                    val shallow = withContext(Dispatchers.IO) {
                        runCatching {
                            repository.listDirectory(current.relativePath, includeFolderSizes = false)
                        }.getOrDefault(emptyList())
                    }
                    entries = shallow

                    if (current.relativePath.isEmpty()) {
                        val (del, stor) = withContext(Dispatchers.IO) {
                            val d = runCatching { repository.listDeleted() }.getOrDefault(emptyList())
                            val s = runCatching { repository.storageSummary() }
                                .getOrDefault(StorageSummary(0L, 0L))
                            d to s
                        }
                        deleted = del
                        storage = stor
                    }

                    // Lazily compute folder sizes off the main thread; cancelled automatically on navigation.
                    val foldersOnly = shallow.filter { it.isDirectory && (it.folderCount > 0 || it.fileCount > 0) }
                    if (foldersOnly.isNotEmpty()) {
                        val sizeMap = HashMap<String, Long>(foldersOnly.size)
                        for (folder in foldersOnly) {
                            val computed = withContext(Dispatchers.IO) {
                                runCatching { repository.computeFolderSize(folder.relativePath) }.getOrDefault(0L)
                            }
                            sizeMap[folder.relativePath] = computed
                        }
                        entries = shallow.map { e ->
                            val sz = sizeMap[e.relativePath]
                            if (sz != null) e.copy(sizeBytes = sz) else e
                        }
                    }
                }

                LaunchedEffect(current.relativePath, searchQuery, refreshTick) {
                    if (current.relativePath.isNotEmpty() || searchQuery.trim().isEmpty()) {
                        searchResults = emptyList()
                    } else {
                        delay(150L)
                        searchResults = withContext(Dispatchers.IO) {
                            runCatching { repository.search(searchQuery) }.getOrDefault(emptyList())
                        }
                    }
                }

                val (folders, files) = remember(entries) { FilesFormatting.sortEntries(entries) }
                if (current.relativePath.isEmpty()) {
                    FilesMainContent(
                        folders = folders,
                        files = files,
                        searchQuery = searchQuery,
                        searchResults = searchResults,
                        deletedCount = deleted.size,
                        deletedTotalBytes = deleted.sumOf { it.sizeBytes },
                        storageSummary = storage,
                        nowMs = nowMs,
                        errorMessage = errorMessage,
                        onSearchChange = { searchQuery = it },
                        onOpenFolder = { folder ->
                            searchQuery = ""
                            navigateTo(FilesRoute.Folder(folder.relativePath))
                        },
                        onOpenFile = { file ->
                            navigateTo(FilesRoute.FileDetail(file.relativePath))
                        },
                        onOpenDeleted = { navigateTo(FilesRoute.Deleted) },
                        onNewFolder = {
                            draftName = ""
                            navigateTo(FilesRoute.NewFolder("", current))
                        },
                        onSelect = {
                            selectedPaths = emptySet()
                            navigateTo(FilesRoute.Select(""))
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
                        errorMessage = errorMessage,
                        onBack = { navigateBack() },
                        onClose = onCloseApp,
                        onOpenFolder = { sub -> navigateTo(FilesRoute.Folder(sub.relativePath)) },
                        onOpenFile = { file -> navigateTo(FilesRoute.FileDetail(file.relativePath)) },
                        onRenameFolder = {
                            draftName = folderName
                            navigateTo(
                                FilesRoute.Rename(
                                    current.relativePath,
                                    isFolder = true,
                                    returnRoute = current,
                                ),
                            )
                        },
                        onNewFolder = {
                            draftName = ""
                            navigateTo(FilesRoute.NewFolder(current.relativePath, current))
                        },
                        onSelect = {
                            selectedPaths = emptySet()
                            navigateTo(FilesRoute.Select(current.relativePath))
                        },
                    )
                }
            }

            is FilesRoute.FileDetail -> {
                var entry by remember(current.relativePath) { mutableStateOf<FileEntry?>(null) }
                var resolvedFile by remember(current.relativePath) { mutableStateOf<File?>(null) }
                var capability by remember(current.relativePath) {
                    mutableStateOf<OpenCapability>(OpenCapability.None)
                }
                var loaded by remember(current.relativePath, refreshTick) { mutableStateOf(false) }

                LaunchedEffect(current.relativePath, refreshTick) {
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            val e = repository.getEntry(current.relativePath, includeFolderSize = false)
                            if (e != null) {
                                val f = repository.resolveSafe(e.relativePath)
                                val cap = capabilityResolver(f)
                                Triple(e, f, cap)
                            } else {
                                null
                            }
                        }.getOrNull()
                    }
                    entry = result?.first
                    resolvedFile = result?.second
                    capability = result?.third ?: OpenCapability.None
                    loaded = true
                }

                val currentEntry = entry
                if (loaded && currentEntry == null) {
                    LaunchedEffect(current.relativePath) { navigateBack() }
                } else if (currentEntry != null) {
                    val backLabel = current.backLabelOverride ?: currentEntry.parentDisplayName
                    FilesFileContent(
                        entry = currentEntry,
                        backLabel = backLabel,
                        openCapability = capability,
                        nowMs = nowMs,
                        errorMessage = errorMessage,
                        onBack = { navigateBack() },
                        onClose = onCloseApp,
                        onRename = {
                            draftName = currentEntry.name
                            navigateTo(
                                FilesRoute.Rename(
                                    currentEntry.relativePath,
                                    isFolder = false,
                                    returnRoute = current,
                                ),
                            )
                        },
                        onShare = {
                            navigateTo(
                                FilesRoute.Share(
                                    targetPaths = listOf(currentEntry.relativePath),
                                    backLabel = currentEntry.name,
                                    returnRoute = current,
                                ),
                            )
                        },
                        onMove = {
                            chosenDestination = null
                            navigateTo(
                                FilesRoute.MoveCopy(
                                    isCopy = false,
                                    sourcePaths = listOf(currentEntry.relativePath),
                                    currentFolderPath = currentEntry.parentRelativePath,
                                    backLabel = currentEntry.name,
                                    returnRoute = current,
                                ),
                            )
                        },
                        onCopy = {
                            chosenDestination = null
                            navigateTo(
                                FilesRoute.MoveCopy(
                                    isCopy = true,
                                    sourcePaths = listOf(currentEntry.relativePath),
                                    currentFolderPath = currentEntry.parentRelativePath,
                                    backLabel = currentEntry.name,
                                    returnRoute = current,
                                ),
                            )
                        },
                        onDelete = {
                            if (busy) return@FilesFileContent
                            busy = true
                            errorMessage = null
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        repository.deleteEntries(
                                            listOf(currentEntry.relativePath),
                                            nowProvider(),
                                        )
                                    }
                                }
                                busy = false
                                res.onSuccess {
                                    reload()
                                    if (current.returnToCallerOnBack) {
                                        onCloseApp()
                                    } else {
                                        navigateTo(FilesRoute.Folder(currentEntry.parentRelativePath))
                                    }
                                }.onFailure { err ->
                                    errorMessage = err.message ?: "Could not delete this file."
                                }
                            }
                        },
                        onOpen = {
                            val file = resolvedFile ?: return@FilesFileContent
                            when (val cap = capability) {
                                is OpenCapability.Internal -> {
                                    navigateTo(
                                        FilesRoute.Viewer(currentEntry.relativePath, cap.kind, current),
                                    )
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
                    onBack = { navigateTo(current.backToDetail) },
                    onClose = onCloseApp,
                )
            }

            is FilesRoute.ContentViewer -> {
                FilesViewerContent(
                    source = ViewerSource.ContentUri(current.uri),
                    displayName = current.displayName,
                    viewerKind = current.viewerKind,
                    backLabel = current.backLabel,
                    onBack = { navigateBack() },
                    onClose = onCloseApp,
                )
            }

            is FilesRoute.SaveShared -> {
                var allFolders by remember { mutableStateOf<List<String>>(emptyList()) }
                LaunchedEffect(refreshTick) {
                    allFolders = withContext(Dispatchers.IO) {
                        runCatching { repository.listAllFolderPaths() }.getOrDefault(emptyList())
                    }
                }
                val destinations = remember(allFolders, current.items.size) {
                    FilesFormatting.buildFlatFolderDestinations(
                        allFolderPaths = allFolders,
                        currentParentPath = "",
                        movingFolderPaths = emptySet(),
                        pluralItems = current.items.size != 1,
                        includeRoot = true,
                        markCurrentLocation = false,
                    )
                }
                val totalBytes = remember(current.items) { current.items.sumOf { it.sizeBytes } }
                FilesMoveCopyContent(
                    isCopy = true,
                    backLabel = current.backLabel,
                    summaryText = FilesFormatting.formatSaveSharedSummary(current.items.size, totalBytes),
                    destinations = destinations,
                    chosenPath = chosenDestination,
                    errorMessage = errorMessage,
                    busy = busy,
                    onChooseDestination = { chosenDestination = it },
                    onNewFolder = {
                        draftName = ""
                        val newParent = chosenDestination ?: ""
                        navigateTo(FilesRoute.NewFolder(newParent, current))
                    },
                    onConfirm = {
                        val dest = chosenDestination ?: return@FilesMoveCopyContent
                        if (busy) return@FilesMoveCopyContent
                        busy = true
                        errorMessage = null
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                runCatching { onSaveSharedItems(current.items, dest) }
                            }
                            busy = false
                            res.onSuccess {
                                chosenDestination = null
                                reload()
                                navigateTo(FilesRoute.Folder(dest))
                            }.onFailure { err ->
                                errorMessage = err.message ?: "Could not save files."
                            }
                        }
                    },
                    onBack = { navigateBack() },
                    onClose = onCloseApp,
                )
            }

            is FilesRoute.Rename -> {
                val originalName = FilesFormatting.displayNameOfFolder(current.targetPath)
                val parentPath = FilesFormatting.parentPathOf(current.targetPath)
                var siblingNames by remember(parentPath) { mutableStateOf<Set<String>>(emptySet()) }
                LaunchedEffect(parentPath, refreshTick) {
                    siblingNames = withContext(Dispatchers.IO) {
                        runCatching {
                            repository.listDirectory(parentPath, includeFolderSizes = false)
                                .map { it.name }
                                .toSet()
                        }.getOrDefault(emptySet())
                    }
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
                    errorMessage = errorMessage,
                    onDraftChange = {
                        draftName = it
                        errorMessage = null
                    },
                    onBack = { navigateTo(current.returnRoute) },
                    onSave = {
                        if (busy) return@FilesRenameContent
                        busy = true
                        errorMessage = null
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                runCatching { repository.renameEntry(current.targetPath, draftName) }
                            }
                            busy = false
                            res.onSuccess { renamed ->
                                reload()
                                navigateTo(
                                    if (current.isFolder) {
                                        FilesRoute.Folder(renamed.relativePath)
                                    } else {
                                        val prev = current.returnRoute as? FilesRoute.FileDetail
                                        FilesRoute.FileDetail(
                                            relativePath = renamed.relativePath,
                                            backLabelOverride = prev?.backLabelOverride,
                                            returnToCallerOnBack = prev?.returnToCallerOnBack ?: false,
                                        )
                                    },
                                )
                            }.onFailure { err ->
                                errorMessage = err.message ?: "Could not rename."
                            }
                        }
                    },
                )
            }

            is FilesRoute.NewFolder -> {
                val parentName = FilesFormatting.displayNameOfFolder(current.parentPath)
                var siblingNames by remember(current.parentPath) { mutableStateOf<Set<String>>(emptySet()) }
                LaunchedEffect(current.parentPath, refreshTick) {
                    siblingNames = withContext(Dispatchers.IO) {
                        runCatching {
                            repository.listDirectory(current.parentPath, includeFolderSizes = false)
                                .map { it.name }
                                .toSet()
                        }.getOrDefault(emptySet())
                    }
                }
                val validation = FilesFormatting.validateEntryName(
                    rawName = draftName,
                    existingNames = siblingNames,
                )
                FilesNewFolderContent(
                    parentName = parentName,
                    draftName = draftName,
                    validation = validation,
                    errorMessage = errorMessage,
                    onDraftChange = {
                        draftName = it
                        errorMessage = null
                    },
                    onBack = { navigateTo(current.returnRoute) },
                    onSave = {
                        if (busy) return@FilesNewFolderContent
                        busy = true
                        errorMessage = null
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                runCatching { repository.createFolder(current.parentPath, draftName) }
                            }
                            busy = false
                            res.onSuccess { created ->
                                reload()
                                if (current.returnRoute is FilesRoute.MoveCopy ||
                                    current.returnRoute is FilesRoute.SaveShared
                                ) {
                                    chosenDestination = created.relativePath
                                }
                                navigateTo(current.returnRoute)
                            }.onFailure { err ->
                                errorMessage = err.message ?: "Could not create folder."
                            }
                        }
                    },
                )
            }

            is FilesRoute.Select -> {
                var entries by remember(current.folderPath) { mutableStateOf<List<FileEntry>>(emptyList()) }
                LaunchedEffect(current.folderPath, refreshTick) {
                    entries = withContext(Dispatchers.IO) {
                        runCatching {
                            repository.listDirectory(current.folderPath, includeFolderSizes = false)
                        }.getOrDefault(emptyList())
                    }
                }
                val (folders, files) = remember(entries) { FilesFormatting.sortEntries(entries) }
                val folderName = FilesFormatting.displayNameOfFolder(current.folderPath)
                FilesSelectContent(
                    backLabel = folderName,
                    folders = folders,
                    files = files,
                    selectedPaths = selectedPaths,
                    nowMs = nowMs,
                    errorMessage = errorMessage,
                    onToggleSelect = { entry ->
                        selectedPaths = if (entry.relativePath in selectedPaths) {
                            selectedPaths - entry.relativePath
                        } else {
                            selectedPaths + entry.relativePath
                        }
                    },
                    onMove = {
                        chosenDestination = null
                        navigateTo(
                            FilesRoute.MoveCopy(
                                isCopy = false,
                                sourcePaths = selectedPaths.toList(),
                                currentFolderPath = current.folderPath,
                                backLabel = "Select",
                                returnRoute = current,
                            ),
                        )
                    },
                    onCopy = {
                        chosenDestination = null
                        navigateTo(
                            FilesRoute.MoveCopy(
                                isCopy = true,
                                sourcePaths = selectedPaths.toList(),
                                currentFolderPath = current.folderPath,
                                backLabel = "Select",
                                returnRoute = current,
                            ),
                        )
                    },
                    onDeleteSelected = {
                        if (busy) return@FilesSelectContent
                        val toDelete = selectedPaths.toList()
                        if (toDelete.isEmpty()) return@FilesSelectContent
                        busy = true
                        errorMessage = null
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                runCatching { repository.deleteEntries(toDelete, nowProvider()) }
                            }
                            busy = false
                            res.onSuccess {
                                selectedPaths = emptySet()
                                reload()
                                navigateTo(FilesRoute.Folder(current.folderPath))
                            }.onFailure { err ->
                                reload()
                                errorMessage = err.message ?: "Could not delete selected items."
                            }
                        }
                    },
                    onShareSelected = {
                        navigateTo(
                            FilesRoute.Share(
                                targetPaths = selectedPaths.toList(),
                                backLabel = "Select",
                                returnRoute = current,
                            ),
                        )
                    },
                    onBack = { navigateBack() },
                    onClose = onCloseApp,
                )
            }

            is FilesRoute.MoveCopy -> {
                var sourceEntries by remember(current.sourcePaths) { mutableStateOf<List<FileEntry>>(emptyList()) }
                var allFolders by remember { mutableStateOf<List<String>>(emptyList()) }
                LaunchedEffect(current.sourcePaths, refreshTick) {
                    val (srcs, dirs) = withContext(Dispatchers.IO) {
                        val s = current.sourcePaths.mapNotNull {
                            runCatching { repository.getEntry(it, includeFolderSize = true) }.getOrNull()
                        }
                        val d = runCatching { repository.listAllFolderPaths() }.getOrDefault(emptyList())
                        s to d
                    }
                    sourceEntries = srcs
                    allFolders = dirs
                }
                val movingDirs = remember(sourceEntries) {
                    sourceEntries.filter { it.isDirectory }.map { it.relativePath }.toSet()
                }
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
                    errorMessage = errorMessage,
                    busy = busy,
                    onChooseDestination = { chosenDestination = it },
                    onNewFolder = {
                        draftName = ""
                        val newParent = chosenDestination ?: current.currentFolderPath
                        navigateTo(FilesRoute.NewFolder(newParent, current))
                    },
                    onConfirm = {
                        val dest = chosenDestination ?: return@FilesMoveCopyContent
                        if (busy) return@FilesMoveCopyContent
                        busy = true
                        errorMessage = null
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                runCatching {
                                    if (current.isCopy) {
                                        repository.copyEntries(current.sourcePaths, dest)
                                    } else {
                                        repository.moveEntries(current.sourcePaths, dest)
                                    }
                                }
                            }
                            busy = false
                            res.onSuccess {
                                selectedPaths = emptySet()
                                chosenDestination = null
                                reload()
                                navigateTo(FilesRoute.Folder(dest))
                            }.onFailure { err ->
                                errorMessage = err.message ?: "Could not complete operation."
                            }
                        }
                    },
                    onBack = { navigateBack() },
                    onClose = onCloseApp,
                )
            }

            is FilesRoute.Share -> {
                var targetEntries by remember(current.targetPaths) { mutableStateOf<List<FileEntry>>(emptyList()) }
                LaunchedEffect(current.targetPaths, refreshTick) {
                    targetEntries = withContext(Dispatchers.IO) {
                        current.targetPaths.mapNotNull {
                            runCatching { repository.getEntry(it, includeFolderSize = false) }.getOrNull()
                        }
                    }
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
                var deleted by remember { mutableStateOf<List<DeletedEntry>>(emptyList()) }
                LaunchedEffect(refreshTick) {
                    deleted = withContext(Dispatchers.IO) {
                        runCatching { repository.listDeleted() }.getOrDefault(emptyList())
                    }
                }
                FilesDeletedContent(
                    entries = deleted,
                    nowMs = nowMs,
                    onOpenDeletedEntry = { entry -> navigateTo(FilesRoute.DeletedDetail(entry.id)) },
                    onOpenErase = { navigateTo(FilesRoute.Erase) },
                    onBack = { navigateTo(FilesRoute.Folder("")) },
                    onClose = onCloseApp,
                )
            }

            is FilesRoute.DeletedDetail -> {
                var entry by remember(current.deletedId) { mutableStateOf<DeletedEntry?>(null) }
                var loaded by remember(current.deletedId, refreshTick) { mutableStateOf(false) }
                LaunchedEffect(current.deletedId, refreshTick) {
                    entry = withContext(Dispatchers.IO) {
                        runCatching { repository.getDeleted(current.deletedId) }.getOrNull()
                    }
                    loaded = true
                }
                val currentEntry = entry
                if (loaded && currentEntry == null) {
                    LaunchedEffect(current.deletedId) { navigateTo(FilesRoute.Deleted) }
                } else if (currentEntry != null) {
                    FilesDeletedFileContent(
                        entry = currentEntry,
                        nowMs = nowMs,
                        errorMessage = errorMessage,
                        onPutBack = {
                            if (busy) return@FilesDeletedFileContent
                            busy = true
                            errorMessage = null
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching { repository.putBack(currentEntry.id) }
                                }
                                busy = false
                                res.onSuccess {
                                    reload()
                                    navigateTo(FilesRoute.Deleted)
                                }.onFailure { err ->
                                    errorMessage = err.message ?: "Could not restore this item."
                                }
                            }
                        },
                        onBack = { navigateTo(FilesRoute.Deleted) },
                        onClose = onCloseApp,
                    )
                }
            }

            FilesRoute.Erase -> {
                var deleted by remember { mutableStateOf<List<DeletedEntry>>(emptyList()) }
                var loaded by remember(refreshTick) { mutableStateOf(false) }
                LaunchedEffect(refreshTick) {
                    deleted = withContext(Dispatchers.IO) {
                        runCatching { repository.listDeleted() }.getOrDefault(emptyList())
                    }
                    loaded = true
                }
                if (loaded && deleted.isEmpty()) {
                    LaunchedEffect(Unit) { navigateTo(FilesRoute.Deleted) }
                } else {
                    FilesEraseContent(
                        count = deleted.size,
                        totalBytes = deleted.sumOf { it.sizeBytes },
                        errorMessage = errorMessage,
                        onEraseForGood = {
                            if (busy || deleted.isEmpty()) return@FilesEraseContent
                            busy = true
                            errorMessage = null
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching { repository.eraseAllDeleted() }
                                }
                                busy = false
                                res.onSuccess {
                                    reload()
                                    navigateTo(FilesRoute.Folder(""))
                                }.onFailure { err ->
                                    reload()
                                    errorMessage = err.message ?: "Could not erase deleted files."
                                }
                            }
                        },
                        onBack = { navigateTo(FilesRoute.Deleted) },
                        onClose = onCloseApp,
                    )
                }
            }
        }
    }
}

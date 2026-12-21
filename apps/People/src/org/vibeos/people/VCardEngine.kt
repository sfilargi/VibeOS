/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Im
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Relation
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.Website
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import android.provider.ContactsContract.RawContactsEntity
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import com.android.vcard.VCardComposer
import com.android.vcard.VCardConfig
import com.android.vcard.VCardConstants
import com.android.vcard.VCardEntry
import com.android.vcard.VCardEntryConstructor
import com.android.vcard.VCardEntryHandler
import com.android.vcard.VCardInterpreter
import com.android.vcard.VCardParser
import com.android.vcard.VCardParser_V21
import com.android.vcard.VCardParser_V30
import com.android.vcard.VCardParser_V40
import com.android.vcard.VCardProperty
import com.android.vcard.exception.VCardException
import com.android.vcard.exception.VCardVersionException
import java.io.BufferedWriter
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.Locale

/** Metadata produced by the fast streaming inspection pass over a .vcf URI. */
data class VCardInspection(
    val uri: Uri,
    val displayName: String,
    val mimeType: String?,
    val entryCount: Int,
    val firstVersion: VCardVersionHint,
) {
    val hasContacts: Boolean get() = entryCount > 0
}

/** Result of a streaming vCard import run. */
data class VCardImportResult(
    val importedCount: Int,
    val failedCount: Int,
    val cancelled: Boolean,
    val errorMessage: String? = null,
)

/** Result of a streaming vCard export run. */
data class VCardExportResult(
    val exportedCount: Int,
    val totalCount: Int,
    val cancelled: Boolean,
    val errorMessage: String? = null,
)

/**
 * Streaming vCard import/export engine backed by AOSP's `com.android.vcard`
 * (`frameworks/opt/vcard`), extended with full iPhone / iCloud vCard 3.0 compatibility.
 *
 * All imported contacts are written into VibePeople's local device account
 * (`ACCOUNT_NAME = null`, `ACCOUNT_TYPE = null`) in Binder-safe batched
 * `ContactsContract` transactions without silently merging duplicates.
 */
object VCardEngine {
    private const val TAG = "VibePeopleVCard"

    /** Stay safely below ContactsProvider's 500-op per-batch ceiling. */
    const val MAX_BATCH_OPS = 400

    /** Stay safely below Android's 1 MiB Binder IPC parcel limit when contacts include photos. */
    internal const val MAX_BATCH_BYTES = 256 * 1024

    /** Downscale oversized inline photos (> 512 KiB) so single-contact IPC never throws TransactionTooLargeException. */
    internal const val MAX_PHOTO_BYTES = 512 * 1024
    private const val MAX_PHOTO_DIMENSION = 720
    private const val SHARE_CACHE_DIR = "vcard"
    private const val SHARE_FILE_TTL_MS = 24L * 60L * 60L * 1000L

    /** Inspects a SAF / Open-with URI in O(1) memory to determine filename, MIME type, and contact count. */
    fun inspectUri(context: Context, uri: Uri): VCardInspection {
        val resolver = context.contentResolver
        val displayName = queryDisplayName(resolver, uri)
        val mimeType = runCatching { resolver.getType(uri) }.getOrNull()
        val summary = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                VCardAppleMapper.inspectStream(stream)
            }
        }.getOrNull() ?: VCardStreamSummary(0, VCardVersionHint.UNKNOWN)

        return VCardInspection(
            uri = uri,
            displayName = displayName,
            mimeType = mimeType,
            entryCount = summary.entryCount,
            firstVersion = summary.firstVersion,
        )
    }

    /** Queries the human-readable filename for a content/file URI. */
    fun queryDisplayName(resolver: ContentResolver, uri: Uri): String {
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (col >= 0) {
                        val name = cursor.getString(col)?.trim()
                        if (!name.isNullOrEmpty()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "contacts.vcf"
    }

    /**
     * Streams a `.vcf` [InputStream], parses every `BEGIN:VCARD ... END:VCARD` contact using
     * AOSP `com.android.vcard` with Apple/iPhone extension handling, and commits them to
     * [ContactsContract] in bounded batches.
     */
    fun importStream(
        resolver: ContentResolver,
        input: InputStream,
        totalHint: Int = 0,
        maxPhotoBytes: Int = MAX_PHOTO_BYTES,
        isCancelled: () -> Boolean = { false },
        onProgress: (processed: Int, imported: Int, total: Int) -> Unit = { _, _, _ -> },
    ): VCardImportResult {
        var processed = 0
        var imported = 0
        var failed = 0

        val pendingOps = ArrayList<ContentProviderOperation>(MAX_BATCH_OPS)
        var pendingContacts = 0
        var pendingBytes = 0

        fun flushBatch() {
            if (pendingOps.isEmpty()) return
            val applied = runCatching {
                resolver.applyBatch(ContactsContract.AUTHORITY, ArrayList(pendingOps))
                true
            }.onFailure { err ->
                Log.w(TAG, "Batch applyBatch failed (${pendingOps.size} ops, $pendingContacts contacts)", err)
            }.getOrDefault(false)
            if (applied) {
                imported += pendingContacts
            } else {
                failed += pendingContacts
            }
            pendingOps.clear()
            pendingContacts = 0
            pendingBytes = 0
        }

        try {
            VCardAppleMapper.forEachVCardBlock(
                input = input,
                shouldContinue = { !isCancelled() },
                onBlock = { block ->
                    if (isCancelled()) return@forEachVCardBlock
                    processed++
                    val parsedList = parseBlock(resolver, block, maxPhotoBytes)
                    if (parsedList.isEmpty()) {
                        failed++
                    } else {
                        for (parsed in parsedList) {
                            if (isCancelled()) break
                            val entryOpCount = parsed.estimatedOpCount
                            val entryBytes = parsed.estimatedBytes
                            if (pendingOps.isNotEmpty() &&
                                (pendingOps.size + entryOpCount > MAX_BATCH_OPS ||
                                    pendingBytes + entryBytes > MAX_BATCH_BYTES)
                            ) {
                                flushBatch()
                            }
                            val beforeSize = pendingOps.size
                            parsed.appendTo(resolver, pendingOps)
                            if (pendingOps.size > beforeSize) {
                                pendingContacts++
                                pendingBytes += entryBytes
                            }
                            // Flush immediately after any contact with a sizable photo to keep Binder IPC small.
                            if (pendingBytes >= MAX_BATCH_BYTES || pendingOps.size >= MAX_BATCH_OPS) {
                                flushBatch()
                            }
                        }
                    }
                    onProgress(processed, imported + pendingContacts, totalHint)
                },
            )
            if (!isCancelled()) {
                flushBatch()
            } else {
                pendingOps.clear()
                pendingContacts = 0
                pendingBytes = 0
            }
        } catch (e: Exception) {
            Log.e(TAG, "vCard import failed", e)
            flushBatch()
            return VCardImportResult(
                importedCount = imported,
                failedCount = failed,
                cancelled = isCancelled(),
                errorMessage = e.message ?: "Could not read vCard file",
            )
        }

        return VCardImportResult(
            importedCount = imported,
            failedCount = failed,
            cancelled = isCancelled(),
        )
    }

    /**
     * Parses a single `BEGIN:VCARD ... END:VCARD` block into one or more [ParsedContact] objects
     * ready for batched `ContactsContract` insertion. Exposed internally for direct unit tests.
     */
    internal fun parseBlock(
        resolver: ContentResolver,
        block: RawVCardBlock,
        maxPhotoBytes: Int = MAX_PHOTO_BYTES,
    ): List<ParsedContact> {
        val versionsToTry = when (block.versionHint) {
            VCardVersionHint.V21 -> listOf(VCardVersionHint.V21, VCardVersionHint.V30, VCardVersionHint.V40)
            VCardVersionHint.V30 -> listOf(VCardVersionHint.V30, VCardVersionHint.V21, VCardVersionHint.V40)
            VCardVersionHint.V40 -> listOf(VCardVersionHint.V40, VCardVersionHint.V30, VCardVersionHint.V21)
            VCardVersionHint.UNKNOWN -> listOf(VCardVersionHint.V30, VCardVersionHint.V21, VCardVersionHint.V40)
        }

        for (version in versionsToTry) {
            val vcardType = when (version) {
                VCardVersionHint.V21 -> VCardConfig.VCARD_TYPE_V21_GENERIC
                VCardVersionHint.V30 -> VCardConfig.VCARD_TYPE_V30_GENERIC
                VCardVersionHint.V40 -> VCardConfig.VCARD_TYPE_V40_GENERIC
                VCardVersionHint.UNKNOWN -> VCardConfig.VCARD_TYPE_V30_GENERIC
            }
            val collected = ArrayList<ParsedContact>(1)
            val interpreter = AppleAwareVCardInterpreter(
                vcardType = vcardType,
                maxPhotoBytes = maxPhotoBytes,
                onContactReady = { contact -> collected.add(contact) },
            )
            val parser: VCardParser = when (version) {
                VCardVersionHint.V21 -> VCardParser_V21(vcardType)
                VCardVersionHint.V30 -> VCardParser_V30(vcardType)
                VCardVersionHint.V40 -> VCardParser_V40(vcardType)
                VCardVersionHint.UNKNOWN -> VCardParser_V30(vcardType)
            }
            try {
                ByteArrayInputStream(block.bytes).use { bais ->
                    parser.parse(bais, interpreter)
                }
                if (collected.isNotEmpty()) {
                    return collected
                }
            } catch (_: VCardVersionException) {
                // Try next parser version.
            } catch (e: VCardException) {
                Log.w(TAG, "Parser $version rejected vCard block: ${e.message}")
            } catch (e: Exception) {
                Log.w(TAG, "Unexpected error parsing vCard block with $version", e)
            }
        }
        return emptyList()
    }

    /**
     * Streams all contacts in [ContactsContract] out to [output] as UTF-8 vCard 3.0
     * via AOSP [VCardComposer], including photos (matching stock).
     */
    fun exportAllToStream(
        context: Context,
        output: OutputStream,
        isCancelled: () -> Boolean = { false },
        onProgress: (exported: Int, total: Int) -> Unit = { _, _ -> },
    ): VCardExportResult {
        var composer: VCardComposer? = null
        var exported = 0
        var total = 0
        try {
            composer = VCardComposer(context, VCardConfig.VCARD_TYPE_V30_GENERIC, true)
            val initialized = composer.init(
                Contacts.CONTENT_URI,
                arrayOf(Contacts._ID),
                null,
                null,
                null,
                RawContactsEntity.CONTENT_URI,
            )
            if (!initialized) {
                val reason = composer.errorReason
                if (reason == VCardComposer.FAILURE_REASON_NO_ENTRY) {
                    return VCardExportResult(0, 0, cancelled = false, errorMessage = "No people to export.")
                }
                return VCardExportResult(0, 0, cancelled = false, errorMessage = reason)
            }
            total = composer.count
            if (total == 0) {
                return VCardExportResult(0, 0, cancelled = false, errorMessage = "No people to export.")
            }
            BufferedWriter(OutputStreamWriter(output, StandardCharsets.UTF_8)).use { writer ->
                while (!composer.isAfterLast) {
                    if (isCancelled()) {
                        return VCardExportResult(exported, total, cancelled = true)
                    }
                    val entryText = composer.createOneEntry()
                    if (!entryText.isNullOrEmpty()) {
                        writer.write(entryText)
                        exported++
                        onProgress(exported, total)
                    }
                }
                writer.flush()
            }
            return VCardExportResult(exportedCount = exported, totalCount = total, cancelled = false)
        } catch (e: Exception) {
            Log.e(TAG, "vCard export failed", e)
            return VCardExportResult(
                exportedCount = exported,
                totalCount = total,
                cancelled = isCancelled(),
                errorMessage = e.message ?: "Could not export contacts",
            )
        } finally {
            runCatching { composer?.terminate() }
        }
    }

    /**
     * Composes a single contact as a vCard 3.0 `.vcf` file (including photo when present in
     * ContactsProvider) inside `cacheDir/vcard/` for sharing via `FileProvider`.
     */
    fun exportSingleContactToCacheFile(context: Context, person: Person): File? {
        val dir = File(context.cacheDir, SHARE_CACHE_DIR)
        if (!dir.exists() && !dir.mkdirs()) return null
        cleanupStaleShareFiles(dir)

        val vcardText = composeSingleContactVCard30(context, person)
        if (vcardText.isBlank()) return null

        val outFile = File(dir, VCardAppleMapper.sanitizeVCardFileName(person.name))
        return runCatching {
            FileOutputStream(outFile).use { fos ->
                fos.write(vcardText.toByteArray(StandardCharsets.UTF_8))
                fos.flush()
            }
            outFile
        }.onFailure { err ->
            Log.w(TAG, "Failed writing share vCard file", err)
        }.getOrNull()
    }

    /** Composes vCard 3.0 for one contact via VCardComposer, falling back to [formatPersonAsVCard30]. */
    internal fun composeSingleContactVCard30(context: Context, person: Person): String {
        if (person.id > 0L) {
            var composer: VCardComposer? = null
            try {
                composer = VCardComposer(context, VCardConfig.VCARD_TYPE_V30_GENERIC, true)
                val ok = composer.init(
                    Contacts.CONTENT_URI,
                    arrayOf(Contacts._ID),
                    "${Contacts._ID} = ?",
                    arrayOf(person.id.toString()),
                    null,
                    RawContactsEntity.CONTENT_URI,
                )
                if (ok && !composer.isAfterLast) {
                    val composed = composer.createOneEntry()
                    if (!composed.isNullOrBlank()) {
                        return composed
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "VCardComposer failed for single contact ${person.id}, using fallback", e)
            } finally {
                runCatching { composer?.terminate() }
            }
        }
        return formatPersonAsVCard30(person)
    }

    /** Pure vCard 3.0 fallback formatter when ContactsProvider lookup is unavailable. */
    internal fun formatPersonAsVCard30(person: Person): String {
        val sb = StringBuilder()
        sb.append("BEGIN:VCARD\r\n")
        sb.append("VERSION:3.0\r\n")
        val cleanName = escapeVCard30Text(person.name.trim())
        sb.append("FN:").append(cleanName).append("\r\n")
        sb.append("N:;").append(cleanName).append(";;;\r\n")
        for (phone in person.phones) {
            val num = phone.value.trim()
            if (num.isEmpty()) continue
            val typeToken = when (phone.kind.trim().lowercase(Locale.ROOT)) {
                "mobile" -> "CELL"
                "home" -> "HOME"
                "work" -> "WORK"
                "main" -> "MAIN"
                "other" -> "OTHER"
                else -> "X-${phone.kind.trim()}"
            }
            val pref = if (phone.isPrimary) ";TYPE=PREF" else ""
            sb.append("TEL;TYPE=").append(typeToken).append(pref).append(":").append(num).append("\r\n")
        }
        for (email in person.emails) {
            val addr = email.value.trim()
            if (addr.isEmpty()) continue
            val typeToken = when (email.kind.trim().lowercase(Locale.ROOT)) {
                "home" -> "HOME"
                "work" -> "WORK"
                "mobile" -> "CELL"
                "other" -> "OTHER"
                else -> "X-${email.kind.trim()}"
            }
            sb.append("EMAIL;TYPE=").append(typeToken).append(":").append(addr).append("\r\n")
        }
        for (address in person.addresses) {
            val formatted = escapeVCard30Text(address.value.trim())
            if (formatted.isEmpty()) continue
            val typeToken = when (address.kind.trim().lowercase(Locale.ROOT)) {
                "home" -> "HOME"
                "work" -> "WORK"
                "other" -> "X-OTHER"
                else -> "X-${address.kind.trim()}"
            }
            sb.append("ADR;TYPE=").append(typeToken).append(":;;").append(formatted).append(";;;;\r\n")
        }
        if (person.note.isNotBlank()) {
            sb.append("NOTE:").append(escapeVCard30Text(person.note.trim())).append("\r\n")
        }
        sb.append("END:VCARD\r\n")
        return sb.toString()
    }

    private fun escapeVCard30Text(value: String): String =
        value
            .replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace(",", "\\,")
            .replace("\r\n", "\\n")
            .replace("\n", "\\n")
            .replace("\r", "\\n")

    private fun cleanupStaleShareFiles(dir: File) {
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(".vcf", ignoreCase = true)) {
                if (now - file.lastModified() > SHARE_FILE_TTL_MS) {
                    runCatching { file.delete() }
                }
            }
        }
    }

    /** Deferred `ContentProviderOperation` builder attached to a parsed contact's RawContact backRef. */
    internal data class ExtraDataOp(
        val build: (rawContactBackRef: Int) -> ContentProviderOperation,
        val estimatedBytes: Int = 128,
    )

    /** One parsed contact ready to be appended into a `ContactsContract.applyBatch` list. */
    internal data class ParsedContact(
        val entry: VCardEntry,
        val extraOps: List<ExtraDataOp>,
        val fallbackDisplayName: String?,
        val estimatedBytes: Int,
    ) {
        val estimatedOpCount: Int
            get() = 16 + extraOps.size

        fun appendTo(resolver: ContentResolver, targetOps: ArrayList<ContentProviderOperation>) {
            if (entry.isIgnorable && extraOps.isEmpty()) return
            val backRef = targetOps.size
            if (!entry.isIgnorable) {
                entry.constructInsertOperations(resolver, targetOps)
            } else {
                // Local/device account (null name/type) matching VibePeople's AndroidPeopleRepository.
                targetOps.add(
                    ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                        .withValue(RawContacts.ACCOUNT_NAME, null)
                        .withValue(RawContacts.ACCOUNT_TYPE, null)
                        .build(),
                )
                if (!fallbackDisplayName.isNullOrBlank()) {
                    targetOps.add(
                        ContentProviderOperation.newInsert(Data.CONTENT_URI)
                            .withValueBackReference(Data.RAW_CONTACT_ID, backRef)
                            .withValue(Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE)
                            .withValue(StructuredName.DISPLAY_NAME, fallbackDisplayName)
                            .build(),
                    )
                }
            }
            for (extra in extraOps) {
                targetOps.add(extra.build(backRef))
            }
        }
    }

    /**
     * Streaming [VCardInterpreter] sitting between AOSP's [VCardParser] and [VCardEntryConstructor].
     *
     * Buffers only the single contact currently being parsed so it can correlate Apple `itemN.*`
     * group prefixes with `itemN.X-ABLabel`, handle `X-ABDATE`, `X-ABRELATEDNAMES`,
     * `X-SOCIALPROFILE`, `BDAY` no-year / `X-APPLE-OMIT-YEAR`, and downscale huge inline photos.
     */
    private class AppleAwareVCardInterpreter(
        private val vcardType: Int,
        private val maxPhotoBytes: Int,
        private val onContactReady: (ParsedContact) -> Unit,
    ) : VCardInterpreter {
        private val currentProperties = ArrayList<VCardProperty>()
        private var inEntry = false

        override fun onVCardStarted() = Unit
        override fun onVCardEnded() = Unit

        override fun onEntryStarted() {
            currentProperties.clear()
            inEntry = true
        }

        override fun onPropertyCreated(property: VCardProperty) {
            if (inEntry) {
                currentProperties.add(property)
            }
        }

        override fun onEntryEnded() {
            inEntry = false
            if (currentProperties.isEmpty()) return

            // Pass 1: collect group -> X-ABLabel values (case-insensitive group keys).
            val groupLabels = HashMap<String, String>()
            for (prop in currentProperties) {
                val nameUpper = prop.name?.uppercase(Locale.ROOT).orEmpty()
                if (nameUpper == "X-ABLABEL") {
                    val groupKey = primaryGroupKey(prop)
                    val value = joinedValue(prop)
                    if (groupKey != null && value.isNotEmpty()) {
                        groupLabels[groupKey] = value
                    }
                }
            }

            // Pass 2: build standard VCardEntry + Apple-extended ExtraDataOps.
            val constructor = VCardEntryConstructor(vcardType, /* account= */ null, "UTF-8")
            var builtEntry: VCardEntry? = null
            constructor.addEntryHandler(object : VCardEntryHandler {
                override fun onStart() = Unit
                override fun onEntryCreated(entry: VCardEntry) {
                    builtEntry = entry
                }
                override fun onEnd() = Unit
            })

            val extraOps = ArrayList<ExtraDataOp>()
            var fallbackDisplayName: String? = null
            var photoBytesEstimate = 0

            constructor.onVCardStarted()
            constructor.onEntryStarted()

            for (prop in currentProperties) {
                val nameUpper = prop.name?.uppercase(Locale.ROOT).orEmpty()
                val groupKey = primaryGroupKey(prop)
                val groupLabel = groupKey?.let { groupLabels[it] }

                when (nameUpper) {
                    "X-ABLABEL" -> {
                        // Consumed via groupLabels map.
                    }

                    VCardConstants.PROPERTY_TEL -> {
                        val rawNumber = joinedValue(prop)
                        if (rawNumber.isEmpty()) continue
                        if (fallbackDisplayName == null) fallbackDisplayName = rawNumber
                        val isPref = hasTypeParam(prop, VCardConstants.PARAM_TYPE_PREF)
                        val hasMainOnly = hasTypeParam(prop, "MAIN") &&
                            !hasTypeParam(prop, VCardConstants.PARAM_TYPE_CELL) &&
                            !hasTypeParam(prop, VCardConstants.PARAM_TYPE_HOME) &&
                            !hasTypeParam(prop, VCardConstants.PARAM_TYPE_WORK)

                        if (groupLabel != null) {
                            val mapped = VCardAppleMapper.mapApplePhoneLabel(groupLabel)
                            val phoneType = toAndroidPhoneType(mapped.kind)
                            val cleanNumber = stripTelUriPrefix(rawNumber)
                            extraOps.add(
                                ExtraDataOp(
                                    build = { backRef ->
                                        val b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                                            .withValueBackReference(Data.RAW_CONTACT_ID, backRef)
                                            .withValue(Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE)
                                            .withValue(Phone.NUMBER, cleanNumber)
                                            .withValue(Phone.TYPE, phoneType)
                                        if (phoneType == Phone.TYPE_CUSTOM && !mapped.customLabel.isNullOrEmpty()) {
                                            b.withValue(Phone.LABEL, mapped.customLabel)
                                        }
                                        if (isPref) {
                                            b.withValue(Data.IS_PRIMARY, 1)
                                            b.withValue(Data.IS_SUPER_PRIMARY, 1)
                                        }
                                        b.build()
                                    },
                                ),
                            )
                        } else if (hasMainOnly) {
                            val cleanNumber = stripTelUriPrefix(rawNumber)
                            extraOps.add(
                                ExtraDataOp(
                                    build = { backRef ->
                                        val b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                                            .withValueBackReference(Data.RAW_CONTACT_ID, backRef)
                                            .withValue(Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE)
                                            .withValue(Phone.NUMBER, cleanNumber)
                                            .withValue(Phone.TYPE, Phone.TYPE_MAIN)
                                        if (isPref) {
                                            b.withValue(Data.IS_PRIMARY, 1)
                                            b.withValue(Data.IS_SUPER_PRIMARY, 1)
                                        }
                                        b.build()
                                    },
                                ),
                            )
                        } else {
                            constructor.onPropertyCreated(prop)
                        }
                    }

                    VCardConstants.PROPERTY_EMAIL -> {
                        val address = joinedValue(prop)
                        if (address.isEmpty()) continue
                        if (fallbackDisplayName == null) fallbackDisplayName = address
                        val isPref = hasTypeParam(prop, VCardConstants.PARAM_TYPE_PREF)
                        if (groupLabel != null) {
                            val mapped = VCardAppleMapper.mapAppleEmailLabel(groupLabel)
                            val emailType = toAndroidEmailType(mapped.kind)
                            extraOps.add(
                                ExtraDataOp(
                                    build = { backRef ->
                                        val b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                                            .withValueBackReference(Data.RAW_CONTACT_ID, backRef)
                                            .withValue(Data.MIMETYPE, Email.CONTENT_ITEM_TYPE)
                                            .withValue(Email.ADDRESS, address)
                                            .withValue(Email.TYPE, emailType)
                                        if (emailType == Email.TYPE_CUSTOM && !mapped.customLabel.isNullOrEmpty()) {
                                            b.withValue(Email.LABEL, mapped.customLabel)
                                        }
                                        if (isPref) {
                                            b.withValue(Data.IS_PRIMARY, 1)
                                        }
                                        b.build()
                                    },
                                ),
                            )
                        } else {
                            stripEmailInternetType(prop)
                            constructor.onPropertyCreated(prop)
                        }
                    }

                    VCardConstants.PROPERTY_ADR -> {
                        if (groupLabel != null) {
                            applyPostalGroupLabel(prop, groupLabel)
                        }
                        constructor.onPropertyCreated(prop)
                    }

                    VCardConstants.PROPERTY_URL -> {
                        val url = joinedValue(prop)
                        if (url.isEmpty()) continue
                        if (groupLabel != null) {
                            val mapped = VCardAppleMapper.mapAppleUrlLabel(groupLabel)
                            val webType = toAndroidWebsiteType(mapped.kind)
                            extraOps.add(
                                ExtraDataOp(
                                    build = { backRef ->
                                        val b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                                            .withValueBackReference(Data.RAW_CONTACT_ID, backRef)
                                            .withValue(Data.MIMETYPE, Website.CONTENT_ITEM_TYPE)
                                            .withValue(Website.URL, url)
                                            .withValue(Website.TYPE, webType)
                                        if (webType == Website.TYPE_CUSTOM && !mapped.customLabel.isNullOrEmpty()) {
                                            b.withValue(Website.LABEL, mapped.customLabel)
                                        }
                                        b.build()
                                    },
                                ),
                            )
                        } else {
                            constructor.onPropertyCreated(prop)
                        }
                    }

                    VCardConstants.PROPERTY_BDAY -> {
                        val rawDate = joinedValue(prop)
                        val omitYear = getParamCaseInsensitive(prop, "X-APPLE-OMIT-YEAR")
                        val normalized = VCardAppleMapper.normalizeVCardDate(rawDate, omitYear)
                        if (normalized.isNotEmpty()) {
                            prop.setValues(normalized)
                            constructor.onPropertyCreated(prop)
                        }
                    }

                    "X-ABDATE" -> {
                        val rawDate = joinedValue(prop)
                        val omitYear = getParamCaseInsensitive(prop, "X-APPLE-OMIT-YEAR")
                        val normalized = VCardAppleMapper.normalizeVCardDate(rawDate, omitYear)
                        if (normalized.isNotEmpty()) {
                            val mapped = VCardAppleMapper.mapAppleEventLabel(groupLabel)
                            val eventType = toAndroidEventType(mapped.kind)
                            extraOps.add(
                                ExtraDataOp(
                                    build = { backRef ->
                                        val b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                                            .withValueBackReference(Data.RAW_CONTACT_ID, backRef)
                                            .withValue(Data.MIMETYPE, Event.CONTENT_ITEM_TYPE)
                                            .withValue(Event.START_DATE, normalized)
                                            .withValue(Event.TYPE, eventType)
                                        if (eventType == Event.TYPE_CUSTOM && !mapped.customLabel.isNullOrEmpty()) {
                                            b.withValue(Event.LABEL, mapped.customLabel)
                                        }
                                        b.build()
                                    },
                                ),
                            )
                        }
                    }

                    "X-ABRELATEDNAMES" -> {
                        val relName = joinedValue(prop)
                        if (relName.isNotEmpty()) {
                            val mapped = VCardAppleMapper.mapAppleRelationLabel(groupLabel)
                            val relType = toAndroidRelationType(mapped.kind)
                            extraOps.add(
                                ExtraDataOp(
                                    build = { backRef ->
                                        val b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                                            .withValueBackReference(Data.RAW_CONTACT_ID, backRef)
                                            .withValue(Data.MIMETYPE, Relation.CONTENT_ITEM_TYPE)
                                            .withValue(Relation.NAME, relName)
                                            .withValue(Relation.TYPE, relType)
                                        if (relType == Relation.TYPE_CUSTOM && !mapped.customLabel.isNullOrEmpty()) {
                                            b.withValue(Relation.LABEL, mapped.customLabel)
                                        }
                                        b.build()
                                    },
                                ),
                            )
                        }
                    }

                    "X-SOCIALPROFILE" -> {
                        val typeParam = getParamCaseInsensitive(prop, "TYPE")
                        val xUserParam = getParamCaseInsensitive(prop, "X-USER")
                        val rawValue = joinedValue(prop)
                        when (val target = VCardAppleMapper.parseSocialProfile(typeParam, xUserParam, rawValue)) {
                            is SocialProfileTarget.Website -> {
                                extraOps.add(
                                    ExtraDataOp(
                                        build = { backRef ->
                                            val b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                                                .withValueBackReference(Data.RAW_CONTACT_ID, backRef)
                                                .withValue(Data.MIMETYPE, Website.CONTENT_ITEM_TYPE)
                                                .withValue(Website.URL, target.url)
                                            if (target.serviceLabel != null) {
                                                b.withValue(Website.TYPE, Website.TYPE_CUSTOM)
                                                b.withValue(Website.LABEL, target.serviceLabel)
                                            } else {
                                                b.withValue(Website.TYPE, Website.TYPE_PROFILE)
                                            }
                                            b.build()
                                        },
                                    ),
                                )
                            }

                            is SocialProfileTarget.Im -> {
                                extraOps.add(
                                    ExtraDataOp(
                                        build = { backRef ->
                                            ContentProviderOperation.newInsert(Data.CONTENT_URI)
                                                .withValueBackReference(Data.RAW_CONTACT_ID, backRef)
                                                .withValue(Data.MIMETYPE, Im.CONTENT_ITEM_TYPE)
                                                .withValue(Im.DATA, target.handle)
                                                .withValue(Im.TYPE, Im.TYPE_OTHER)
                                                .withValue(Im.PROTOCOL, Im.PROTOCOL_CUSTOM)
                                                .withValue(Im.CUSTOM_PROTOCOL, target.protocolLabel)
                                                .build()
                                        },
                                    ),
                                )
                            }

                            null -> Unit
                        }
                    }

                    VCardConstants.PROPERTY_PHOTO, VCardConstants.PROPERTY_LOGO -> {
                        val normalizedBytes = normalizePhotoBytes(prop, maxPhotoBytes)
                        if (normalizedBytes != null && normalizedBytes.isNotEmpty()) {
                            prop.setByteValue(normalizedBytes)
                            photoBytesEstimate += normalizedBytes.size
                            constructor.onPropertyCreated(prop)
                        }
                    }

                    else -> {
                        constructor.onPropertyCreated(prop)
                    }
                }
            }

            constructor.onEntryEnded()
            constructor.onVCardEnded()

            val entry = builtEntry ?: return
            if (!entry.isIgnorable || extraOps.isNotEmpty()) {
                val estimatedBytes = 512 + photoBytesEstimate + extraOps.sumOf { it.estimatedBytes }
                onContactReady(
                    ParsedContact(
                        entry = entry,
                        extraOps = extraOps,
                        fallbackDisplayName = fallbackDisplayName,
                        estimatedBytes = estimatedBytes,
                    ),
                )
            }
            currentProperties.clear()
        }
    }

    private fun primaryGroupKey(prop: VCardProperty): String? =
        prop.groupList?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.lowercase(Locale.ROOT)

    private fun joinedValue(prop: VCardProperty): String {
        val values = prop.valueList
        if (!values.isNullOrEmpty()) {
            return values.joinToString(";").trim()
        }
        return prop.rawValue?.trim().orEmpty()
    }

    private fun getParamCaseInsensitive(prop: VCardProperty, key: String): String? {
        for ((k, values) in prop.parameterMap) {
            if (k.equals(key, ignoreCase = true)) {
                val first = values?.firstOrNull { !it.isNullOrBlank() }?.trim()
                if (!first.isNullOrEmpty()) return first
            }
        }
        return null
    }

    private fun hasTypeParam(prop: VCardProperty, expected: String): Boolean {
        val types = prop.getParameters(VCardConstants.PARAM_TYPE) ?: return false
        return types.any { it.equals(expected, ignoreCase = true) }
    }

    private fun stripEmailInternetType(prop: VCardProperty) {
        val types = prop.getParameters(VCardConstants.PARAM_TYPE) ?: return
        val filtered = types.filterNot { it.equals(VCardConstants.PARAM_TYPE_INTERNET, ignoreCase = true) }
        if (filtered.size == types.size) return
        val mutable = prop.parameterMap
        if (filtered.isEmpty()) {
            mutable.remove(VCardConstants.PARAM_TYPE)
        } else {
            mutable[VCardConstants.PARAM_TYPE] = HashSet(filtered)
        }
    }

    private fun applyPostalGroupLabel(prop: VCardProperty, groupLabel: String) {
        val mapped = VCardAppleMapper.mapApplePostalLabel(groupLabel)
        val isPref = hasTypeParam(prop, VCardConstants.PARAM_TYPE_PREF)
        val newTypes = HashSet<String>()
        if (isPref) newTypes.add(VCardConstants.PARAM_TYPE_PREF)
        when (mapped.kind) {
            VCardPostalKind.HOME -> newTypes.add(VCardConstants.PARAM_TYPE_HOME)
            VCardPostalKind.WORK -> newTypes.add(VCardConstants.PARAM_TYPE_WORK)
            VCardPostalKind.OTHER -> newTypes.add("X-OTHER")
            VCardPostalKind.CUSTOM -> {
                val custom = mapped.customLabel?.trim().orEmpty()
                if (custom.isNotEmpty()) newTypes.add("X-$custom")
            }
        }
        prop.parameterMap[VCardConstants.PARAM_TYPE] = newTypes
    }

    private fun stripTelUriPrefix(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("tel:", ignoreCase = true)) {
            trimmed.substring(4).trim()
        } else {
            trimmed
        }
    }

    private fun normalizePhotoBytes(prop: VCardProperty, maxPhotoBytes: Int): ByteArray? {
        var bytes = prop.byteValue
        if (bytes == null || bytes.isEmpty()) {
            val raw = joinedValue(prop)
            if (raw.isEmpty()) return null
            val lower = raw.lowercase(Locale.ROOT)
            if (lower.startsWith("http://") || lower.startsWith("https://")) {
                // External photo URLs are ignored (People has zero INTERNET permission).
                return null
            }
            val b64Payload = when {
                lower.startsWith("data:") && lower.contains(";base64,") -> {
                    raw.substringAfter(";base64,").trim()
                }
                hasTypeParam(prop, VCardConstants.PARAM_ENCODING_BASE64) ||
                    hasTypeParam(prop, VCardConstants.PARAM_ENCODING_B) -> {
                    raw
                }
                else -> null
            } ?: return null

            bytes = runCatching { Base64.decode(b64Payload, Base64.DEFAULT) }.getOrNull()
        }
        if (bytes == null || bytes.isEmpty()) return null
        if (bytes.size <= maxPhotoBytes) return bytes
        return downscalePhoto(bytes, maxPhotoBytes)
    }

    private fun downscalePhoto(rawBytes: ByteArray, maxPhotoBytes: Int): ByteArray? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > MAX_PHOTO_DIMENSION ||
                bounds.outHeight / sampleSize > MAX_PHOTO_DIMENSION
            ) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null
            try {
                var quality = 85
                val out = ByteArrayOutputStream()
                while (quality >= 40) {
                    out.reset()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    if (out.size() <= maxPhotoBytes) {
                        return out.toByteArray()
                    }
                    quality -= 15
                }
                if (out.size() <= maxPhotoBytes) out.toByteArray() else null
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()
    }

    private fun toAndroidPhoneType(kind: VCardPhoneKind): Int = when (kind) {
        VCardPhoneKind.MOBILE -> Phone.TYPE_MOBILE
        VCardPhoneKind.HOME -> Phone.TYPE_HOME
        VCardPhoneKind.WORK -> Phone.TYPE_WORK
        VCardPhoneKind.MAIN -> Phone.TYPE_MAIN
        VCardPhoneKind.FAX_HOME -> Phone.TYPE_FAX_HOME
        VCardPhoneKind.FAX_WORK -> Phone.TYPE_FAX_WORK
        VCardPhoneKind.OTHER_FAX -> Phone.TYPE_OTHER_FAX
        VCardPhoneKind.PAGER -> Phone.TYPE_PAGER
        VCardPhoneKind.OTHER -> Phone.TYPE_OTHER
        VCardPhoneKind.ASSISTANT -> Phone.TYPE_ASSISTANT
        VCardPhoneKind.CAR -> Phone.TYPE_CAR
        VCardPhoneKind.COMPANY_MAIN -> Phone.TYPE_COMPANY_MAIN
        VCardPhoneKind.RADIO -> Phone.TYPE_RADIO
        VCardPhoneKind.CALLBACK -> Phone.TYPE_CALLBACK
        VCardPhoneKind.ISDN -> Phone.TYPE_ISDN
        VCardPhoneKind.TELEX -> Phone.TYPE_TELEX
        VCardPhoneKind.TTY_TDD -> Phone.TYPE_TTY_TDD
        VCardPhoneKind.CUSTOM -> Phone.TYPE_CUSTOM
    }

    private fun toAndroidEmailType(kind: VCardEmailKind): Int = when (kind) {
        VCardEmailKind.HOME -> Email.TYPE_HOME
        VCardEmailKind.WORK -> Email.TYPE_WORK
        VCardEmailKind.MOBILE -> Email.TYPE_MOBILE
        VCardEmailKind.OTHER -> Email.TYPE_OTHER
        VCardEmailKind.CUSTOM -> Email.TYPE_CUSTOM
    }

    private fun toAndroidWebsiteType(kind: VCardWebsiteKind): Int = when (kind) {
        VCardWebsiteKind.HOMEPAGE -> Website.TYPE_HOMEPAGE
        VCardWebsiteKind.HOME -> Website.TYPE_HOME
        VCardWebsiteKind.WORK -> Website.TYPE_WORK
        VCardWebsiteKind.BLOG -> Website.TYPE_BLOG
        VCardWebsiteKind.PROFILE -> Website.TYPE_PROFILE
        VCardWebsiteKind.FTP -> Website.TYPE_FTP
        VCardWebsiteKind.OTHER -> Website.TYPE_OTHER
        VCardWebsiteKind.CUSTOM -> Website.TYPE_CUSTOM
    }

    private fun toAndroidEventType(kind: VCardEventKind): Int = when (kind) {
        VCardEventKind.BIRTHDAY -> Event.TYPE_BIRTHDAY
        VCardEventKind.ANNIVERSARY -> Event.TYPE_ANNIVERSARY
        VCardEventKind.OTHER -> Event.TYPE_OTHER
        VCardEventKind.CUSTOM -> Event.TYPE_CUSTOM
    }

    private fun toAndroidRelationType(kind: VCardRelationKind): Int = when (kind) {
        VCardRelationKind.ASSISTANT -> Relation.TYPE_ASSISTANT
        VCardRelationKind.BROTHER -> Relation.TYPE_BROTHER
        VCardRelationKind.CHILD -> Relation.TYPE_CHILD
        VCardRelationKind.DOMESTIC_PARTNER -> Relation.TYPE_DOMESTIC_PARTNER
        VCardRelationKind.FATHER -> Relation.TYPE_FATHER
        VCardRelationKind.FRIEND -> Relation.TYPE_FRIEND
        VCardRelationKind.MANAGER -> Relation.TYPE_MANAGER
        VCardRelationKind.MOTHER -> Relation.TYPE_MOTHER
        VCardRelationKind.PARENT -> Relation.TYPE_PARENT
        VCardRelationKind.PARTNER -> Relation.TYPE_PARTNER
        VCardRelationKind.REFERRED_BY -> Relation.TYPE_REFERRED_BY
        VCardRelationKind.RELATIVE -> Relation.TYPE_RELATIVE
        VCardRelationKind.SISTER -> Relation.TYPE_SISTER
        VCardRelationKind.SPOUSE -> Relation.TYPE_SPOUSE
        VCardRelationKind.CUSTOM -> Relation.TYPE_CUSTOM
    }
}

/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vibeos.rams.design.RamsScreen

/** Navigation destinations inside RamsPeople. */
sealed interface PeopleRoute {
    data object List : PeopleRoute
    data class PersonDetail(val personId: Long) : PeopleRoute
    data class Edit(val draft: PersonDraft, val isEdit: Boolean) : PeopleRoute
    data object Deleted : PeopleRoute
    data class DeletedPerson(val deletedId: Long) : PeopleRoute
    data object Erase : PeopleRoute
    data class ImportConfirm(val inspection: VCardInspection) : PeopleRoute
    data class ImportError(val message: String) : PeopleRoute
}

/**
 * Main entry point for RamsPeople (`org.vibeos.people`).
 * Handles LAUNCHER/APP_CONTACTS as well as ContactsContract VIEW, INSERT, EDIT,
 * INSERT_OR_EDIT, and PICK intents while keeping ContactsProvider and ContactsPicker intact.
 */
class PeopleActivity : ComponentActivity() {
    private lateinit var repository: PeopleRepository
    private var intentState by mutableStateOf<Intent?>(null)
    private var pendingImportUri by mutableStateOf<Uri?>(null)
    private var pendingExportUri by mutableStateOf<Uri?>(null)

    private val importDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            pendingImportUri = data?.data
                ?: data?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
        }
    }

    private val exportDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            pendingExportUri = data?.data
                ?: data?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        repository = AndroidPeopleRepository(this)
        intentState = intent

        setContent {
            PeopleApp(
                repository = repository,
                incomingIntent = intentState,
                pendingImportUri = pendingImportUri,
                onConsumePendingImport = { pendingImportUri = null },
                pendingExportUri = pendingExportUri,
                onConsumePendingExport = { pendingExportUri = null },
                onInspectVCardUri = { uri -> VCardEngine.inspectUri(this, uri) },
                onStartVCardImport = { inspection ->
                    VCardTransferService.startImport(
                        context = this,
                        uri = inspection.uri,
                        displayName = inspection.displayName,
                        totalCount = inspection.entryCount,
                    )
                },
                onStartVCardExport = { uri ->
                    val displayName = VCardEngine.queryDisplayName(contentResolver, uri)
                    VCardTransferService.startExport(this, uri, displayName)
                },
                onCancelVCardTransfer = { jobId -> VCardTransferService.cancelJob(this, jobId) },
                onRequestImportFromFile = ::launchImportPicker,
                onRequestExportToFile = ::launchExportPicker,
                onSharePerson = ::sharePersonAsVCard,
                onCallNumber = ::placeCall,
                onOpenPhone = ::openPhoneForPerson,
                onOpenMessages = ::openMessagesForPerson,
                onPickResult = ::finishWithPickedPerson,
                onCloseApp = { finish() },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intentState = intent
    }

    private fun launchImportPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf("text/x-vcard", "text/vcard", "text/directory", "*/*"),
            )
        }
        runCatching { importDocumentLauncher.launch(intent) }
    }

    private fun launchExportPicker() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = ContactsContract.Contacts.CONTENT_VCARD_TYPE
            putExtra(Intent.EXTRA_TITLE, "contacts.vcf")
        }
        runCatching { exportDocumentLauncher.launch(intent) }
    }

    private fun sharePersonAsVCard(person: Person) {
        val file = VCardEngine.exportSingleContactToCacheFile(this, person) ?: return
        val shareUri = runCatching {
            FileProvider.getUriForFile(this, FILE_PROVIDER_AUTHORITY, file)
        }.getOrNull() ?: return
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = ContactsContract.Contacts.CONTENT_VCARD_TYPE
            putExtra(Intent.EXTRA_STREAM, shareUri)
            clipData = ClipData.newRawUri(person.name, shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runOnUiThread {
            runCatching {
                startActivity(Intent.createChooser(sendIntent, "Share ${person.name}"))
            }
        }
    }

    companion object {
        internal const val FILE_PROVIDER_AUTHORITY = "org.vibeos.people.fileprovider"
    }

    private fun placeCall(number: String) {
        val telUri = Uri.fromParts("tel", number, null)
        val hasCallPerm = checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
        runCatching { startActivity(Intent(action, telUri)) }
    }

    private fun openPhoneForPerson(person: Person) {
        val number = person.preferredPhone?.value
        val intent = if (!number.isNullOrBlank()) {
            Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
        } else {
            Intent(Intent.ACTION_VIEW).apply { type = CallLog.Calls.CONTENT_TYPE }
        }
        runCatching { startActivity(intent) }
    }

    private fun openMessagesForPerson(person: Person) {
        val number = person.preferredPhone?.value ?: return
        val smsUri = Uri.fromParts("smsto", number, null)
        runCatching { startActivity(Intent(Intent.ACTION_SENDTO, smsUri)) }
    }

    private fun finishWithPickedPerson(person: Person, pickType: String?) {
        val resultUri: Uri = when (pickType) {
            ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE -> {
                val phoneId = person.preferredPhone?.id ?: 0L
                if (phoneId > 0L) {
                    ContentUris.withAppendedId(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, phoneId)
                } else {
                    ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, person.id)
                }
            }
            ContactsContract.CommonDataKinds.Email.CONTENT_TYPE -> {
                val emailId = person.emails.firstOrNull()?.id ?: 0L
                if (emailId > 0L) {
                    ContentUris.withAppendedId(ContactsContract.CommonDataKinds.Email.CONTENT_URI, emailId)
                } else {
                    ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, person.id)
                }
            }
            else -> ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, person.id)
        }
        setResult(Activity.RESULT_OK, Intent().setData(resultUri))
        finish()
    }
}

/** Root stateful People app composable (reusable in both PeopleActivity and Robolectric UI tests). */
@Composable
fun PeopleApp(
    repository: PeopleRepository,
    incomingIntent: Intent? = null,
    pendingImportUri: Uri? = null,
    onConsumePendingImport: () -> Unit = {},
    pendingExportUri: Uri? = null,
    onConsumePendingExport: () -> Unit = {},
    onInspectVCardUri: (Uri) -> VCardInspection? = { null },
    onStartVCardImport: (VCardInspection) -> Unit = {},
    onStartVCardExport: (Uri) -> Unit = {},
    onCancelVCardTransfer: (Int) -> Unit = {},
    onRequestImportFromFile: (() -> Unit)? = null,
    onRequestExportToFile: (() -> Unit)? = null,
    onSharePerson: ((Person) -> Unit)? = null,
    nowProvider: () -> Long = { System.currentTimeMillis() },
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    onCallNumber: (String) -> Unit = {},
    onOpenPhone: (Person) -> Unit = {},
    onOpenMessages: (Person) -> Unit = {},
    onPickResult: (Person, String?) -> Unit = { _, _ -> },
    onCloseApp: () -> Unit = {},
) {
    var activePeople by remember { mutableStateOf<List<Person>>(emptyList()) }
    var deletedPeople by remember { mutableStateOf<List<Person>>(emptyList()) }
    var initialLoadDone by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var route by remember { mutableStateOf<PeopleRoute>(PeopleRoute.List) }
    var activitySummary by remember { mutableStateOf(PersonActivitySummary()) }
    var lastHandledFinishedJobId by remember { mutableStateOf(-1) }
    val transferState by VCardTransferHub.state.collectAsState()
    val scope = rememberCoroutineScope()

    val pickMode = incomingIntent?.action == Intent.ACTION_PICK
    val pickType = incomingIntent?.type

    suspend fun reloadNow() {
        val loadedActive = withContext(ioDispatcher) { repository.loadActivePeople() }
        val loadedDeleted = withContext(ioDispatcher) { repository.loadDeletedPeople() }
        activePeople = loadedActive
        deletedPeople = loadedDeleted
        initialLoadDone = true
    }

    LaunchedEffect(Unit) {
        reloadNow()
    }

    LaunchedEffect(transferState) {
        val finished = transferState as? VCardTransferState.Finished ?: return@LaunchedEffect
        if (finished.jobId != lastHandledFinishedJobId) {
            lastHandledFinishedJobId = finished.jobId
            if (finished.kind == VCardTransferKind.IMPORT && finished.count > 0) {
                reloadNow()
            }
        }
    }

    LaunchedEffect(pendingImportUri) {
        val uri = pendingImportUri ?: return@LaunchedEffect
        val inspection = withContext(ioDispatcher) {
            runCatching { onInspectVCardUri(uri) }.getOrNull()
        }
        route = when {
            inspection == null -> PeopleRoute.ImportError("Could not read this file.")
            !VCardAppleMapper.isLikelyVCardFile(inspection.mimeType, inspection.displayName) &&
                !inspection.hasContacts -> PeopleRoute.ImportError(
                "${inspection.displayName} is not a .vcf contact file.",
            )
            !inspection.hasContacts -> PeopleRoute.ImportError(
                "No contacts found in ${inspection.displayName}.",
            )
            else -> PeopleRoute.ImportConfirm(inspection)
        }
        onConsumePendingImport()
    }

    LaunchedEffect(pendingExportUri) {
        val uri = pendingExportUri ?: return@LaunchedEffect
        onStartVCardExport(uri)
        onConsumePendingExport()
    }

    LaunchedEffect(incomingIntent) {
        val intent = incomingIntent ?: return@LaunchedEffect
        when (intent.action) {
            Intent.ACTION_INSERT, Intent.ACTION_INSERT_OR_EDIT -> {
                val draft = PersonDraft.empty(
                    prefillName = intent.getStringExtra(ContactsContract.Intents.Insert.NAME).orEmpty(),
                    prefillPhone = intent.getStringExtra(ContactsContract.Intents.Insert.PHONE).orEmpty(),
                    prefillEmail = intent.getStringExtra(ContactsContract.Intents.Insert.EMAIL).orEmpty(),
                    prefillAddress = intent.getStringExtra(ContactsContract.Intents.Insert.POSTAL).orEmpty(),
                    prefillNote = intent.getStringExtra(ContactsContract.Intents.Insert.NOTES).orEmpty(),
                )
                route = PeopleRoute.Edit(draft = draft, isEdit = false)
            }
            Intent.ACTION_VIEW -> {
                val data = intent.data
                if (data != null) {
                    val person = withContext(ioDispatcher) { repository.loadPersonByUri(data) }
                    if (person != null) {
                        if (activePeople.none { it.id == person.id }) {
                            activePeople = activePeople + person
                        }
                        route = PeopleRoute.PersonDetail(person.id)
                    }
                }
            }
            Intent.ACTION_EDIT -> {
                val data = intent.data
                if (data != null) {
                    val person = withContext(ioDispatcher) { repository.loadPersonByUri(data) }
                    if (person != null) {
                        if (activePeople.none { it.id == person.id }) {
                            activePeople = activePeople + person
                        }
                        route = PeopleRoute.Edit(draft = PersonDraft.fromPerson(person), isEdit = true)
                    }
                }
            }
        }
    }

    LaunchedEffect(route, activePeople, deletedPeople, initialLoadDone) {
        if (!initialLoadDone) return@LaunchedEffect
        when (val r = route) {
            is PeopleRoute.PersonDetail -> {
                if (activePeople.none { it.id == r.personId }) {
                    route = PeopleRoute.List
                }
            }
            is PeopleRoute.DeletedPerson -> {
                if (deletedPeople.none { it.id == r.deletedId }) {
                    route = PeopleRoute.Deleted
                }
            }
            else -> Unit
        }
    }

    val currentPerson: Person? = when (val r = route) {
        is PeopleRoute.PersonDetail -> activePeople.firstOrNull { it.id == r.personId }
        else -> null
    }

    LaunchedEffect(currentPerson?.id, currentPerson?.phones) {
        val person = currentPerson
        activitySummary = if (person != null) {
            withContext(ioDispatcher) { repository.loadActivitySummary(person) }
        } else {
            PersonActivitySummary()
        }
    }

    fun navigateBack() {
        route = when (val r = route) {
            is PeopleRoute.List -> {
                onCloseApp()
                PeopleRoute.List
            }
            is PeopleRoute.PersonDetail -> PeopleRoute.List
            is PeopleRoute.Edit -> {
                if (r.isEdit && r.draft.personId != null) {
                    PeopleRoute.PersonDetail(r.draft.personId)
                } else {
                    PeopleRoute.List
                }
            }
            is PeopleRoute.Deleted -> PeopleRoute.List
            is PeopleRoute.DeletedPerson -> PeopleRoute.Deleted
            is PeopleRoute.Erase -> PeopleRoute.Deleted
            is PeopleRoute.ImportConfirm -> PeopleRoute.List
            is PeopleRoute.ImportError -> PeopleRoute.List
        }
    }

    BackHandler(enabled = route !is PeopleRoute.List) {
        navigateBack()
    }

    RamsScreen {
        val nowMillis = nowProvider()
        when (val r = route) {
            is PeopleRoute.List -> {
                val filtered = remember(activePeople, searchQuery) {
                    PeopleFormatting.filterPeople(activePeople, searchQuery)
                }
                val groups = remember(filtered) {
                    PeopleFormatting.groupAlphabetically(filtered)
                }
                val (bannerText, runningJobId) = when (val ts = transferState) {
                    is VCardTransferState.Running -> {
                        val verb = if (ts.kind == VCardTransferKind.IMPORT) "Importing" else "Exporting"
                        VCardAppleMapper.formatProgressDetail(ts.processed, ts.total, verb) to ts.jobId
                    }
                    is VCardTransferState.Finished -> {
                        val msg = when {
                            ts.cancelled -> if (ts.kind == VCardTransferKind.IMPORT) "Import cancelled." else "Export cancelled."
                            ts.errorMessage != null && ts.count == 0 -> ts.errorMessage
                            ts.kind == VCardTransferKind.IMPORT -> "${VCardAppleMapper.formatImportedNotification(ts.count)}."
                            else -> "${VCardAppleMapper.formatExportedNotification(ts.count)}."
                        }
                        msg to null
                    }
                    VCardTransferState.Idle -> null to null
                }
                PeopleListContent(
                    groups = groups,
                    totalPeopleCount = activePeople.size,
                    deletedCount = deletedPeople.size,
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    onOpenPerson = { person ->
                        if (pickMode) {
                            onPickResult(person, pickType)
                        } else {
                            route = PeopleRoute.PersonDetail(person.id)
                        }
                    },
                    onNewPerson = {
                        route = PeopleRoute.Edit(draft = PersonDraft.empty(), isEdit = false)
                    },
                    onOpenDeleted = { route = PeopleRoute.Deleted },
                    onClose = onCloseApp,
                    pickMode = pickMode,
                    onImportFromFile = onRequestImportFromFile,
                    onExportToFile = onRequestExportToFile,
                    transferBanner = bannerText,
                    canCancelTransfer = runningJobId != null,
                    onCancelTransfer = {
                        if (runningJobId != null) onCancelVCardTransfer(runningJobId)
                    },
                )
            }

            is PeopleRoute.PersonDetail -> {
                val person = activePeople.firstOrNull { it.id == r.personId }
                if (person != null) {
                    PersonDetailContent(
                        person = person,
                        activitySummary = activitySummary,
                        nowMillis = nowMillis,
                        onBack = { navigateBack() },
                        onClose = onCloseApp,
                        onChoosePhone = { index ->
                            scope.launch {
                                withContext(ioDispatcher) { repository.setPreferredPhone(person, index) }
                                reloadNow()
                            }
                        },
                        onOpenPhone = { onOpenPhone(person) },
                        onOpenMessages = { onOpenMessages(person) },
                        onEdit = {
                            route = PeopleRoute.Edit(draft = PersonDraft.fromPerson(person), isEdit = true)
                        },
                        onDelete = {
                            scope.launch {
                                val deletedId = withContext(ioDispatcher) {
                                    repository.softDeletePerson(person, nowMillis)
                                }
                                reloadNow()
                                if (deletedId > 0L) {
                                    route = PeopleRoute.List
                                }
                            }
                        },
                        onCall = onCallNumber,
                        onShare = onSharePerson?.let { share ->
                            {
                                scope.launch {
                                    withContext(ioDispatcher) { share(person) }
                                }
                            }
                        },
                    )
                }
            }

            is PeopleRoute.Edit -> {
                PersonFormContent(
                    draft = r.draft,
                    isEdit = r.isEdit,
                    onDraftChange = { updated -> route = r.copy(draft = updated) },
                    onBack = { navigateBack() },
                    onSave = {
                        scope.launch {
                            val savedId = withContext(ioDispatcher) { repository.savePerson(r.draft) }
                            reloadNow()
                            route = if (savedId > 0L) PeopleRoute.PersonDetail(savedId) else PeopleRoute.List
                        }
                    },
                )
            }

            is PeopleRoute.Deleted -> {
                PeopleDeletedContent(
                    deletedPeople = deletedPeople,
                    nowMillis = nowMillis,
                    onBack = { navigateBack() },
                    onClose = onCloseApp,
                    onOpenDeletedPerson = { person -> route = PeopleRoute.DeletedPerson(person.id) },
                    onOpenErase = { route = PeopleRoute.Erase },
                )
            }

            is PeopleRoute.DeletedPerson -> {
                val person = deletedPeople.firstOrNull { it.id == r.deletedId }
                if (person != null) {
                    PeopleDeletedPersonContent(
                        person = person,
                        nowMillis = nowMillis,
                        onBack = { navigateBack() },
                        onClose = onCloseApp,
                        onPutBack = {
                            scope.launch {
                                val restoredId = withContext(ioDispatcher) { repository.putBackPerson(person) }
                                reloadNow()
                                if (restoredId > 0L) {
                                    route = PeopleRoute.PersonDetail(restoredId)
                                }
                            }
                        },
                    )
                }
            }

            is PeopleRoute.Erase -> {
                PeopleEraseContent(
                    deletedPeople = deletedPeople,
                    onBack = { navigateBack() },
                    onClose = onCloseApp,
                    onConfirmErase = {
                        scope.launch {
                            withContext(ioDispatcher) { repository.eraseAllDeleted() }
                            reloadNow()
                            route = PeopleRoute.List
                        }
                    },
                )
            }

            is PeopleRoute.ImportConfirm -> {
                VCardImportConfirmContent(
                    displayName = r.inspection.displayName,
                    entryCount = r.inspection.entryCount,
                    backTarget = "People",
                    onCancel = { route = PeopleRoute.List },
                    onConfirm = {
                        onStartVCardImport(r.inspection)
                        route = PeopleRoute.List
                    },
                )
            }

            is PeopleRoute.ImportError -> {
                VCardImportErrorContent(
                    message = r.message,
                    onClose = { route = PeopleRoute.List },
                )
            }
        }
    }
}

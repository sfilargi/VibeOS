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
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/** Navigation destinations inside RamsPeople. */
sealed interface PeopleRoute {
    data object List : PeopleRoute
    data class PersonDetail(val personId: Long) : PeopleRoute
    data class PersonTimeline(val personId: Long) : PeopleRoute
    data class QuickDetails(val personId: Long) : PeopleRoute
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
                onOpenMessages = ::openMessagesForNumber,
                onOpenEmail = ::openEmailAddress,
                onOpenDirections = ::openDirectionsForAddress,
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
        if (number.isBlank()) return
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

    private fun openMessagesForNumber(number: String, body: String?) {
        if (number.isBlank()) return
        val smsUri = Uri.fromParts("smsto", number, null)
        val intent = Intent(Intent.ACTION_SENDTO, smsUri).apply {
            if (!body.isNullOrBlank()) putExtra("sms_body", body)
        }
        runCatching { startActivity(intent) }
    }

    private fun openEmailAddress(address: String) {
        if (address.isBlank()) return
        val mailUri = Uri.fromParts("mailto", address, null)
        runCatching { startActivity(Intent(Intent.ACTION_SENDTO, mailUri)) }
    }

    private fun openDirectionsForAddress(address: String) {
        if (address.isBlank()) return
        val geoUri = Uri.parse("geo:0,0?q=${Uri.encode(address)}")
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, geoUri)) }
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
    onOpenMessages: (String, String?) -> Unit = { _, _ -> },
    onOpenEmail: (String) -> Unit = {},
    onOpenDirections: (String) -> Unit = {},
    onPickResult: (Person, String?) -> Unit = { _, _ -> },
    onCloseApp: () -> Unit = {},
) {
    var activePeople by remember { mutableStateOf<List<Person>>(emptyList()) }
    var deletedPeople by remember { mutableStateOf<List<Person>>(emptyList()) }
    var initialLoadDone by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var route by remember { mutableStateOf<PeopleRoute>(PeopleRoute.List) }
    var timelineEntries by remember { mutableStateOf<List<PersonTimelineEntry>>(emptyList()) }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var lastHandledFinishedJobId by remember { mutableStateOf(-1) }
    val transferState by VCardTransferHub.state.collectAsState()
    val scope = rememberCoroutineScope()

    val pickMode = incomingIntent?.action == Intent.ACTION_PICK
    // ACTION_PICK usually carries its type in the data URI (e.g. Phone.CONTENT_URI), not as an
    // explicit type: resolve it as AOSP Contacts does (ContactsIntentResolver.java:78-85).
    val pickContext = LocalContext.current
    val pickType = remember(incomingIntent) { incomingIntent?.resolveType(pickContext) }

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

    LaunchedEffect(route) {
        statusNotice = null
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
                    prefillCompany = intent.getStringExtra(ContactsContract.Intents.Insert.COMPANY).orEmpty(),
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
            is PeopleRoute.PersonTimeline -> {
                if (activePeople.none { it.id == r.personId }) {
                    route = PeopleRoute.List
                }
            }
            is PeopleRoute.QuickDetails -> {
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

    val timelinePerson: Person? = when (val r = route) {
        is PeopleRoute.PersonTimeline -> activePeople.firstOrNull { it.id == r.personId }
        else -> null
    }

    LaunchedEffect(timelinePerson?.id, timelinePerson?.phones) {
        val person = timelinePerson
        timelineEntries = if (person != null) {
            withContext(ioDispatcher) {
                repository.loadTimeline(person, nowProvider(), ZoneId.systemDefault())
            }
        } else {
            emptyList()
        }
    }

    fun navigateBack() {
        route = when (val r = route) {
            is PeopleRoute.List -> {
                onCloseApp()
                PeopleRoute.List
            }
            is PeopleRoute.PersonDetail -> PeopleRoute.List
            is PeopleRoute.PersonTimeline -> PeopleRoute.PersonDetail(r.personId)
            is PeopleRoute.QuickDetails -> PeopleRoute.PersonDetail(r.personId)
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

    VibeTheme {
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
                PhoneContactsScreen(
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
                    onOpenMore = {
                        if (deletedPeople.isNotEmpty()) {
                            route = PeopleRoute.Deleted
                        } else {
                            onRequestImportFromFile?.invoke()
                        }
                    },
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
                    PhoneContactDetailsScreen(
                        person = person,
                        onBack = { navigateBack() },
                        onToggleFavorite = { starred ->
                            scope.launch {
                                withContext(ioDispatcher) { repository.setStarred(person, starred) }
                                reloadNow()
                            }
                        },
                        onEdit = {
                            route = PeopleRoute.Edit(draft = PersonDraft.fromPerson(person), isEdit = true)
                        },
                        onMoreOptions = {
                            route = PeopleRoute.QuickDetails(person.id)
                        },
                        onCall = onCallNumber,
                        onText = { number -> onOpenMessages(number, null) },
                        onVideo = { statusNotice = "Video calling is not available on this device." },
                        onEmail = { address ->
                            if (address.isNotBlank()) onOpenEmail(address)
                            else statusNotice = "No email address saved for ${person.name}."
                        },
                        onDirections = onOpenDirections,
                        onChoosePhone = { index ->
                            scope.launch {
                                withContext(ioDispatcher) { repository.setPreferredPhone(person, index) }
                                reloadNow()
                            }
                        },
                        onShareContact = {
                            val share = onSharePerson
                            if (share != null) {
                                scope.launch { withContext(ioDispatcher) { share(person) } }
                            } else {
                                statusNotice = "Sharing is unavailable here."
                            }
                        },
                        onAddEmergencyContact = {
                            statusNotice = "Emergency contacts are managed in Settings."
                        },
                        onCallHistory = {
                            route = PeopleRoute.PersonTimeline(person.id)
                        },
                        onBlockNumbers = {
                            statusNotice = "Blocked numbers are managed in Phone."
                        },
                        onDeleteContact = {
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
                        statusMessage = statusNotice,
                    )
                }
            }

            is PeopleRoute.PersonTimeline -> {
                val person = activePeople.firstOrNull { it.id == r.personId }
                if (person != null) {
                    MomScreen(
                        personName = person.name,
                        entries = timelineEntries,
                        onBack = { navigateBack() },
                        onOpenDetails = { route = PeopleRoute.QuickDetails(person.id) },
                        onSendMessage = { text ->
                            val number = person.preferredPhone?.value
                            if (!number.isNullOrBlank()) {
                                onOpenMessages(number, text)
                            }
                        },
                        onCall = {
                            val number = person.preferredPhone?.value
                            if (!number.isNullOrBlank()) {
                                onCallNumber(number)
                            } else {
                                onOpenPhone(person)
                            }
                        },
                    )
                }
            }

            is PeopleRoute.QuickDetails -> {
                val person = activePeople.firstOrNull { it.id == r.personId }
                if (person != null) {
                    MomDetailsScreen(
                        person = person,
                        onBack = { navigateBack() },
                        onCommitChanges = { name, mobile, work, email, address, birthday ->
                            val updatedPhones = buildList {
                                val existingMobile = person.phones.firstOrNull {
                                    it.kind.equals("Mobile", ignoreCase = true)
                                } ?: person.phones.firstOrNull()
                                val existingWork = person.phones.firstOrNull {
                                    it.kind.equals("Work", ignoreCase = true)
                                } ?: person.phones.getOrNull(1)
                                if (mobile.isNotBlank()) {
                                    add(
                                        LabeledValue(
                                            id = existingMobile?.id ?: 0L,
                                            value = mobile.trim(),
                                            kind = "Mobile",
                                            isPrimary = existingMobile?.isPrimary ?: true,
                                        ),
                                    )
                                }
                                if (work.isNotBlank()) {
                                    add(
                                        LabeledValue(
                                            id = existingWork?.id ?: 0L,
                                            value = work.trim(),
                                            kind = "Work",
                                            isPrimary = existingWork?.isPrimary ?: false,
                                        ),
                                    )
                                }
                            }
                            val updatedEmails = if (email.isNotBlank()) {
                                listOf(
                                    LabeledValue(
                                        id = person.emails.firstOrNull()?.id ?: 0L,
                                        value = email.trim(),
                                        kind = person.emails.firstOrNull()?.kind ?: "Home",
                                    ),
                                )
                            } else {
                                emptyList()
                            }
                            val updatedAddresses = if (address.isNotBlank()) {
                                listOf(
                                    LabeledValue(
                                        id = person.addresses.firstOrNull()?.id ?: 0L,
                                        value = address.trim(),
                                        kind = person.addresses.firstOrNull()?.kind ?: "Home",
                                    ),
                                )
                            } else {
                                emptyList()
                            }
                            val (first, last) = PersonDraft.splitDisplayName(name)
                            val updatedDraft = PersonDraft(
                                personId = person.id,
                                rawContactId = person.rawContactId,
                                originalName = person.name,
                                name = name.trim(),
                                firstName = first,
                                lastName = last,
                                company = person.company,
                                birthday = birthday.trim(),
                                phones = updatedPhones,
                                emails = updatedEmails,
                                addresses = updatedAddresses,
                                note = person.note,
                            )
                            if (updatedDraft.canSave) {
                                scope.launch {
                                    withContext(ioDispatcher) { repository.savePerson(updatedDraft) }
                                    reloadNow()
                                }
                            }
                        },
                        onToggleFavorite = { starred ->
                            scope.launch {
                                withContext(ioDispatcher) { repository.setStarred(person, starred) }
                                reloadNow()
                            }
                        },
                        onCall = onCallNumber,
                        onEmail = onOpenEmail,
                        onDirections = onOpenDirections,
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
                    )
                }
            }

            is PeopleRoute.Edit -> {
                val saveAction: (PersonDraft) -> Unit = { updatedDraft ->
                    if (!updatedDraft.canSave) {
                        statusNotice = "Enter a name before saving."
                    } else {
                        scope.launch {
                            val savedId = withContext(ioDispatcher) { repository.savePerson(updatedDraft) }
                            reloadNow()
                            route = if (savedId > 0L) PeopleRoute.PersonDetail(savedId) else PeopleRoute.List
                        }
                    }
                }
                if (r.isEdit) {
                    PhoneEditContactScreen(
                        draft = r.draft,
                        onCancel = { navigateBack() },
                        onSave = saveAction,
                        statusMessage = statusNotice,
                        onPictureClick = { statusNotice = "Contact photos are not editable yet." },
                        onMoreFieldsClick = { statusNotice = "Additional fields are not editable yet." },
                    )
                } else {
                    PhoneNewContactScreen(
                        draft = r.draft,
                        onCancel = { navigateBack() },
                        onSave = saveAction,
                        statusMessage = statusNotice,
                        onPictureClick = { statusNotice = "Contact photos are not editable yet." },
                        onMoreFieldsClick = { statusNotice = "Additional fields are not editable yet." },
                    )
                }
            }

            is PeopleRoute.Deleted -> {
                PeopleDeletedScreen(
                    deletedPeople = deletedPeople,
                    nowMillis = nowMillis,
                    onBack = { navigateBack() },
                    onOpenDeletedPerson = { person -> route = PeopleRoute.DeletedPerson(person.id) },
                    onOpenErase = { route = PeopleRoute.Erase },
                )
            }

            is PeopleRoute.DeletedPerson -> {
                val person = deletedPeople.firstOrNull { it.id == r.deletedId }
                if (person != null) {
                    PeopleDeletedPersonScreen(
                        person = person,
                        nowMillis = nowMillis,
                        onBack = { navigateBack() },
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
                PeopleEraseScreen(
                    deletedPeople = deletedPeople,
                    onBack = { navigateBack() },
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

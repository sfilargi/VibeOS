/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import android.Manifest
import android.app.Activity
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
}

/**
 * Main entry point for RamsPeople (`org.vibeos.people`).
 * Handles LAUNCHER/APP_CONTACTS as well as ContactsContract VIEW, INSERT, EDIT,
 * INSERT_OR_EDIT, and PICK intents while keeping ContactsProvider and ContactsPicker intact.
 */
class PeopleActivity : ComponentActivity() {
    private lateinit var repository: PeopleRepository
    private var intentState by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        repository = AndroidPeopleRepository(this)
        intentState = intent

        setContent {
            PeopleApp(
                repository = repository,
                incomingIntent = intentState,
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
        }
    }
}

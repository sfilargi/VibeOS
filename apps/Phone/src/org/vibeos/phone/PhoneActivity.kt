/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import java.time.ZoneId

/** Navigation destinations inside RamsPhone (P4.6 browse/caller/dial/deleted flows). */
sealed interface PhoneRoute {
    data object Recent : PhoneRoute
    data class Caller(val seedEntry: CallEntry) : PhoneRoute
    data class Dial(val initialNumber: String = "") : PhoneRoute
    data object Deleted : PhoneRoute
    data class DeletedBatch(val batchId: Long) : PhoneRoute
    data object Erase : PhoneRoute
}

/**
 * Main entry point for RamsPhone (`org.vibeos.phone`).
 *
 * Handles LAUNCHER/APP_PHONE, ACTION_DIAL (empty, `tel:`, and contact URIs),
 * ACTION_VIEW (`tel:` and `vnd.android.cursor.dir/calls`), ACTION_CALL_BUTTON,
 * and explicit ACTION_CALL (`tel:`) intents.
 */
class PhoneActivity : ComponentActivity() {
    private lateinit var repository: CallLogRepository
    private var intentState by mutableStateOf<Intent?>(null)
    private var refreshTick by mutableIntStateOf(0)
    private var callLogObserver: ContentObserver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        repository = AndroidCallLogRepository(this)
        intentState = intent

        setContent {
            PhoneApp(
                repository = repository,
                incomingIntent = intentState,
                refreshTrigger = refreshTick,
                onOpenInPeople = ::openInPeople,
                onAddToPeople = ::addToPeople,
                onPlaceCall = { number -> AndroidCallLogRepository.placeCall(this, number) },
                onCloseApp = { finish() },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        refreshTick++
        registerCallLogObserver()
    }

    override fun onStop() {
        unregisterCallLogObserver()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intentState = intent
    }

    private fun registerCallLogObserver() {
        if (callLogObserver != null) return
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                refreshTick++
            }
        }
        val registered = runCatching {
            contentResolver.registerContentObserver(CallLog.Calls.CONTENT_URI, true, observer)
            true
        }.getOrDefault(false)
        if (registered) {
            callLogObserver = observer
        }
    }

    private fun unregisterCallLogObserver() {
        val observer = callLogObserver ?: return
        runCatching { contentResolver.unregisterContentObserver(observer) }
        callLogObserver = null
    }

    private fun openInPeople(contactLookupUri: String?) {
        if (contactLookupUri.isNullOrBlank()) return
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(contactLookupUri)))
        }
    }

    private fun addToPeople(number: String) {
        val intent = Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI).apply {
            putExtra(ContactsContract.Intents.Insert.PHONE, number)
        }
        runCatching { startActivity(intent) }
    }
}

/** Root stateful Phone app composable (shared between PhoneActivity and Robolectric UI tests). */
@Composable
fun PhoneApp(
    repository: CallLogRepository,
    incomingIntent: Intent? = null,
    refreshTrigger: Int = 0,
    nowProvider: () -> Long = { System.currentTimeMillis() },
    zone: ZoneId = ZoneId.systemDefault(),
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    onOpenInPeople: (String?) -> Unit = {},
    onAddToPeople: (String) -> Unit = {},
    onPlaceCall: (String) -> Boolean = { false },
    onCloseApp: () -> Unit = {},
) {
    var recentCalls by remember { mutableStateOf<List<CallEntry>>(emptyList()) }
    var deletedBatches by remember { mutableStateOf<List<DeletedCallBatch>>(emptyList()) }
    var route by remember { mutableStateOf<PhoneRoute>(PhoneRoute.Recent) }
    var dialInput by remember { mutableStateOf("") }
    var dialLookup by remember { mutableStateOf<DialLookupState>(DialLookupState.Empty) }
    var callError by remember { mutableStateOf<String?>(null) }
    var inPeopleSubtitle by remember { mutableStateOf("Open in People") }
    val scope = rememberCoroutineScope()

    suspend fun reloadNow() {
        val loadedCalls = withContext(ioDispatcher) { repository.loadRecentCalls() }
        val loadedDeleted = withContext(ioDispatcher) { repository.loadDeletedBatches() }
        recentCalls = loadedCalls
        deletedBatches = loadedDeleted
    }

    LaunchedEffect(refreshTrigger) {
        reloadNow()
    }

    LaunchedEffect(incomingIntent) {
        val intent = incomingIntent ?: return@LaunchedEffect
        val action = intent.action
        val data = intent.data
        when (action) {
            Intent.ACTION_CALL -> {
                val number = extractIntentNumber(data, repository, ioDispatcher)
                if (number.isNotEmpty()) {
                    val placed = onPlaceCall(number)
                    if (!placed) {
                        dialInput = number
                        route = PhoneRoute.Dial(number)
                    }
                }
            }
            Intent.ACTION_DIAL, Intent.ACTION_CALL_BUTTON -> {
                val number = extractIntentNumber(data, repository, ioDispatcher)
                dialInput = number
                route = PhoneRoute.Dial(number)
            }
            Intent.ACTION_VIEW -> {
                when {
                    data?.scheme.equals("tel", ignoreCase = true) -> {
                        val number = PhoneFormatting.extractDialableNumber(data?.schemeSpecificPart)
                        dialInput = number
                        route = PhoneRoute.Dial(number)
                    }
                    intent.type == CallLog.Calls.CONTENT_TYPE -> {
                        route = PhoneRoute.Recent
                    }
                }
            }
        }
    }

    // Live ContactsContract.PhoneLookup as the user types on DialScreen.
    LaunchedEffect(route, dialInput) {
        if (route !is PhoneRoute.Dial) return@LaunchedEffect
        val dialable = PhoneFormatting.extractDialableNumber(dialInput)
        if (dialable.isEmpty()) {
            dialLookup = DialLookupState.Empty
            return@LaunchedEffect
        }
        val match = withContext(ioDispatcher) { repository.lookupNumber(dialable) }
        dialLookup = if (match != null) {
            DialLookupState.Matched(match)
        } else {
            DialLookupState.NotInPeople
        }
    }

    val activeCaller: CallerProfile? = when (val r = route) {
        is PhoneRoute.Caller -> PhoneFormatting.buildCallerProfile(
            selected = r.seedEntry,
            allCalls = recentCalls,
            inPeopleSubtitle = inPeopleSubtitle,
        )
        else -> null
    }

    // When opening a caller's page: load honest "In People" summary and mark unseen missed calls read.
    LaunchedEffect(route) {
        val r = route as? PhoneRoute.Caller ?: return@LaunchedEffect
        val profile = PhoneFormatting.buildCallerProfile(r.seedEntry, recentCalls)
        inPeopleSubtitle = if (profile.isKnownContact) {
            withContext(ioDispatcher) { repository.loadInPeopleSubtitle(profile.contactLookupUri) }
        } else {
            "Open in People"
        }
        val unseenIds = profile.calls.filter { it.isUnseenMissed }.map { it.id }
        if (unseenIds.isNotEmpty()) {
            withContext(ioDispatcher) { repository.markCallsRead(unseenIds) }
            recentCalls = recentCalls.map { entry ->
                if (entry.id in unseenIds) entry.copy(isRead = true) else entry
            }
        }
    }

    fun navigateBack() {
        callError = null
        route = when (route) {
            is PhoneRoute.Recent -> {
                onCloseApp()
                PhoneRoute.Recent
            }
            is PhoneRoute.Caller, is PhoneRoute.Dial, is PhoneRoute.Deleted -> PhoneRoute.Recent
            is PhoneRoute.DeletedBatch, is PhoneRoute.Erase -> PhoneRoute.Deleted
        }
    }

    BackHandler(enabled = route !is PhoneRoute.Recent) {
        navigateBack()
    }

    val totalDeletedCalls = remember(deletedBatches) { deletedBatches.sumOf { it.calls.size } }

    RamsScreen {
        val nowMillis = nowProvider()
        when (val r = route) {
            is PhoneRoute.Recent -> {
                PhoneRecentContent(
                    calls = recentCalls,
                    deletedCallCount = totalDeletedCalls,
                    nowMillis = nowMillis,
                    zone = zone,
                    onOpenCaller = { entry ->
                        // Opening a call row opens CallerScreen; NEVER dials on single touch.
                        callError = null
                        route = PhoneRoute.Caller(entry)
                    },
                    onOpenDial = {
                        dialInput = ""
                        dialLookup = DialLookupState.Empty
                        callError = null
                        route = PhoneRoute.Dial()
                    },
                    onOpenDeleted = { route = PhoneRoute.Deleted },
                    onClose = onCloseApp,
                )
            }

            is PhoneRoute.Caller -> {
                val caller = activeCaller ?: PhoneFormatting.buildCallerProfile(
                    selected = r.seedEntry,
                    allCalls = recentCalls,
                    inPeopleSubtitle = inPeopleSubtitle,
                )
                PhoneCallerContent(
                    caller = caller,
                    nowMillis = nowMillis,
                    zone = zone,
                    onBack = { navigateBack() },
                    onClose = onCloseApp,
                    onOpenInPeople = { onOpenInPeople(caller.contactLookupUri) },
                    onAddToPeople = { onAddToPeople(caller.formattedNumber.ifBlank { caller.number }) },
                    onDeleteCalls = {
                        scope.launch {
                            withContext(ioDispatcher) {
                                repository.softDeleteCallerCalls(caller, nowProvider())
                            }
                            reloadNow()
                            route = PhoneRoute.Recent
                        }
                    },
                    onCall = {
                        if (caller.isDialable) {
                            val ok = onPlaceCall(caller.number)
                            callError = if (ok) null else "Could not place call."
                        }
                    },
                    errorMessage = callError,
                )
            }

            is PhoneRoute.Dial -> {
                PhoneDialContent(
                    displayNumber = dialInput,
                    lookupState = dialLookup,
                    onDigit = { digit ->
                        callError = null
                        dialInput += digit
                    },
                    onErase = {
                        callError = null
                        if (dialInput.isNotEmpty()) {
                            dialInput = dialInput.dropLast(1)
                        }
                    },
                    onCall = {
                        val dialable = PhoneFormatting.extractDialableNumber(dialInput)
                        if (dialable.isNotEmpty()) {
                            val ok = onPlaceCall(dialable)
                            callError = if (ok) null else "Could not place call."
                        }
                    },
                    onBack = { navigateBack() },
                    onClose = onCloseApp,
                    errorMessage = callError,
                )
            }

            is PhoneRoute.Deleted -> {
                PhoneDeletedContent(
                    deletedBatches = deletedBatches,
                    nowMillis = nowMillis,
                    zone = zone,
                    onBack = { navigateBack() },
                    onClose = onCloseApp,
                    onOpenBatch = { batch -> route = PhoneRoute.DeletedBatch(batch.batchId) },
                    onOpenErase = { route = PhoneRoute.Erase },
                )
            }

            is PhoneRoute.DeletedBatch -> {
                val batch = deletedBatches.firstOrNull { it.batchId == r.batchId }
                if (batch == null) {
                    route = PhoneRoute.Deleted
                } else {
                    PhoneDeletedBatchContent(
                        batch = batch,
                        nowMillis = nowMillis,
                        zone = zone,
                        onBack = { navigateBack() },
                        onClose = onCloseApp,
                        onPutBack = {
                            scope.launch {
                                withContext(ioDispatcher) {
                                    repository.restoreDeletedBatch(batch.batchId)
                                }
                                reloadNow()
                                route = PhoneRoute.Recent
                            }
                        },
                    )
                }
            }

            is PhoneRoute.Erase -> {
                PhoneEraseContent(
                    totalDeletedCalls = totalDeletedCalls,
                    onBack = { navigateBack() },
                    onClose = onCloseApp,
                    onConfirmErase = {
                        scope.launch {
                            withContext(ioDispatcher) { repository.eraseAllDeleted() }
                            reloadNow()
                            route = PhoneRoute.Recent
                        }
                    },
                )
            }
        }
    }
}

private suspend fun extractIntentNumber(
    data: Uri?,
    repository: CallLogRepository,
    ioDispatcher: CoroutineDispatcher,
): String {
    if (data == null) return ""
    return when {
        data.scheme.equals("tel", ignoreCase = true) ->
            PhoneFormatting.extractDialableNumber(data.schemeSpecificPart)
        data.scheme.equals("content", ignoreCase = true) -> {
            val resolved = withContext(ioDispatcher) { repository.resolveNumberFromContactUri(data) }
            PhoneFormatting.extractDialableNumber(resolved)
        }
        else -> ""
    }
}

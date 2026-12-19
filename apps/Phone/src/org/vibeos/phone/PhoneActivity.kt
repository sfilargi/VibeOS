/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.database.ContentObserver
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.app.Activity
import android.content.ActivityNotFoundException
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
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/** Navigation destinations inside RamsPhone (VibeOS v5). */
sealed interface PhoneRoute {
    data object Favorites : PhoneRoute
    data object Recents : PhoneRoute
    data object Contacts : PhoneRoute
    data object Voicemail : PhoneRoute
    data class Dialpad(val initialNumber: String = "") : PhoneRoute
    data class Search(val initialQuery: String = "") : PhoneRoute
    data class CallDetails(val seedEntry: CallEntry) : PhoneRoute
    data class ContactDetails(val contactId: Long?, val lookupUri: String?, val fallbackName: String = "") : PhoneRoute
    data class EditContact(val contact: PhoneContactDetail) : PhoneRoute
    data class NewContact(val initialPhone: String = "") : PhoneRoute
    data object Settings : PhoneRoute
    data object DisplayOptions : PhoneRoute
    data object QuickResponses : PhoneRoute
    data object BlockedNumbers : PhoneRoute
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
    private lateinit var callLogRepo: CallLogRepository
    private lateinit var auxRepo: PhoneAuxRepository
    private lateinit var settingsStore: PhoneSettingsStore
    private var intentState by mutableStateOf<Intent?>(null)
    private var refreshTick by mutableIntStateOf(0)
    private var callLogObserver: ContentObserver? = null
    private var contactsObserver: ContentObserver? = null
    private var mediaPlayer: MediaPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        callLogRepo = AndroidCallLogRepository(this)
        auxRepo = AndroidPhoneAuxRepository(this)
        settingsStore = AndroidPhoneSettingsStore(this)
        intentState = intent

        setContent {
            VibeTheme {
                PhoneApp(
                    repository = callLogRepo,
                    auxRepository = auxRepo,
                    settingsStore = settingsStore,
                    incomingIntent = intentState,
                    refreshTrigger = refreshTick,
                    onPlaceCall = { number -> AndroidCallLogRepository.placeCall(this, number) },
                    onSendMessage = ::openSms,
                    onSendEmail = ::openEmail,
                    onOpenDirections = ::openDirections,
                    onShareText = ::shareText,
                    onCopyText = ::copyToClipboard,
                    onOpenSystemAction = ::launchSystemAction,
                    onToggleVoicemailPlayback = ::toggleVoicemailPlayback,
                    onCloseApp = { finish() },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        refreshTick++
        registerObservers()
    }

    override fun onStop() {
        unregisterObservers()
        stopVoicemailPlayback()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intentState = intent
    }

    private fun registerObservers() {
        if (callLogObserver == null) {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    refreshTick++
                }
            }
            val ok = runCatching {
                contentResolver.registerContentObserver(CallLog.Calls.CONTENT_URI, true, observer)
                true
            }.getOrDefault(false)
            if (ok) callLogObserver = observer
        }
        if (contactsObserver == null) {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    refreshTick++
                }
            }
            val ok = runCatching {
                contentResolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, observer)
                true
            }.getOrDefault(false)
            if (ok) contactsObserver = observer
        }
    }

    private fun unregisterObservers() {
        callLogObserver?.let {
            runCatching { contentResolver.unregisterContentObserver(it) }
            callLogObserver = null
        }
        contactsObserver?.let {
            runCatching { contentResolver.unregisterContentObserver(it) }
            contactsObserver = null
        }
    }

    private fun openSms(number: String) {
        val clean = number.trim()
        if (clean.isEmpty()) return
        try {
            startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(clean)}")))
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to open SMS composer", e)
        }
    }

    private fun openEmail(address: String) {
        val clean = address.trim()
        if (clean.isEmpty()) return
        try {
            startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(clean)}")))
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to open email composer", e)
        }
    }

    private fun openDirections(address: String) {
        val clean = address.trim()
        if (clean.isEmpty()) return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(clean)}")))
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to open directions", e)
        }
    }

    private fun shareText(text: String) {
        if (text.isBlank()) return
        try {
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            startActivity(Intent.createChooser(share, "Share contact"))
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to share contact", e)
        }
    }

    private fun copyToClipboard(label: String, text: String) {
        if (text.isBlank()) return
        try {
            val cm = getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to copy to clipboard", e)
        }
    }

    private fun launchSystemAction(action: String): Boolean = try {
        startActivity(Intent(action))
        true
    } catch (e: Throwable) {
        Log.e(TAG, "Failed to launch system action $action", e)
        false
    }

    private fun toggleVoicemailPlayback(entry: VoicemailEntry, play: Boolean) {
        stopVoicemailPlayback()
        if (!play || entry.contentUri.isNullOrBlank()) return
        try {
            val mp = MediaPlayer().apply {
                setDataSource(this@PhoneActivity, Uri.parse(entry.contentUri))
                prepare()
                start()
            }
            mediaPlayer = mp
        } catch (e: Throwable) {
            Log.w(TAG, "Voicemail audio playback unavailable for id=${entry.id}", e)
        }
    }

    private fun stopVoicemailPlayback() {
        mediaPlayer?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
            mediaPlayer = null
        }
    }

    companion object {
        private const val TAG = "RamsPhoneActivity"
    }
}

/** Root stateful Phone app composable (shared between PhoneActivity and Robolectric UI tests). */
@Composable
fun PhoneApp(
    repository: CallLogRepository,
    auxRepository: PhoneAuxRepository? = null,
    settingsStore: PhoneSettingsStore? = null,
    incomingIntent: Intent? = null,
    refreshTrigger: Int = 0,
    nowProvider: () -> Long = { System.currentTimeMillis() },
    zone: ZoneId = ZoneId.systemDefault(),
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    onOpenInPeople: (String?) -> Unit = {},
    onAddToPeople: (String) -> Unit = {},
    onPlaceCall: (String) -> Boolean = { false },
    onSendMessage: (String) -> Unit = {},
    onSendEmail: (String) -> Unit = {},
    onOpenDirections: (String) -> Unit = {},
    onShareText: (String) -> Unit = {},
    onCopyText: (String, String) -> Unit = { _, _ -> },
    onOpenSystemAction: (String) -> Boolean = { false },
    onToggleVoicemailPlayback: (VoicemailEntry, Boolean) -> Unit = { _, _ -> },
    onCloseApp: () -> Unit = {},
) {
    var recentCalls by remember { mutableStateOf<List<CallEntry>>(emptyList()) }
    var deletedBatches by remember { mutableStateOf<List<DeletedCallBatch>>(emptyList()) }
    var contacts by remember { mutableStateOf<List<PhoneContactSummary>>(emptyList()) }
    var voicemails by remember { mutableStateOf<List<VoicemailEntry>>(emptyList()) }
    var blockedNumbers by remember { mutableStateOf<List<BlockedNumberEntry>>(emptyList()) }
    var displayOptions by remember {
        mutableStateOf(settingsStore?.loadDisplayOptions() ?: PhoneDisplayOptions())
    }
    var quickResponses by remember {
        mutableStateOf(settingsStore?.loadQuickResponses() ?: AndroidPhoneSettingsStore.DEFAULT_QUICK_RESPONSES)
    }
    var blockUnknown by remember { mutableStateOf(settingsStore?.loadBlockUnknown() ?: false) }

    var route by remember { mutableStateOf<PhoneRoute>(PhoneRoute.Recents) }
    var lastTab by remember { mutableStateOf(PhoneTab.RECENTS) }
    var dialInput by remember { mutableStateOf("") }
    var dialLookup by remember { mutableStateOf<DialLookupState>(DialLookupState.Empty) }
    var loadedContactDetail by remember { mutableStateOf<PhoneContactDetail?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    suspend fun reloadNow() {
        val loadedCalls = withContext(ioDispatcher) { repository.loadRecentCalls() }
        val loadedDeleted = withContext(ioDispatcher) { repository.loadDeletedBatches() }
        recentCalls = loadedCalls
        deletedBatches = loadedDeleted
        if (auxRepository != null) {
            contacts = withContext(ioDispatcher) { auxRepository.loadContacts() }
            blockedNumbers = withContext(ioDispatcher) { auxRepository.loadBlockedNumbers() }
            voicemails = withContext(ioDispatcher) { auxRepository.loadVoicemails(nowProvider(), zone) }
        }
    }

    // Add favorite, as AOSP Dialer's SpeedDialFragment.onAddFavoriteClicked
    // (packages/apps/Dialer/java/com/android/dialer/speeddial/SpeedDialFragment.java:339-342, 254-266):
    // pick a number with ACTION_PICK on Phone.CONTENT_URI, then star its contact.
    val pickFavorite = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val picked = result.data?.data
        if (result.resultCode != Activity.RESULT_OK || picked == null || auxRepository == null) {
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val res = withContext(ioDispatcher) { auxRepository.starPickedContact(picked) }
            statusMessage = (res as? PhoneActionResult.Error)?.message
            reloadNow()
        }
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
                        route = PhoneRoute.Dialpad(number)
                    }
                }
            }
            Intent.ACTION_DIAL, Intent.ACTION_CALL_BUTTON -> {
                val number = extractIntentNumber(data, repository, ioDispatcher)
                dialInput = number
                route = PhoneRoute.Dialpad(number)
            }
            Intent.ACTION_VIEW -> {
                when {
                    data?.scheme.equals("tel", ignoreCase = true) -> {
                        val number = PhoneFormatting.extractDialableNumber(data?.schemeSpecificPart)
                        dialInput = number
                        route = PhoneRoute.Dialpad(number)
                    }
                    intent.type == CallLog.Calls.CONTENT_TYPE -> {
                        lastTab = PhoneTab.RECENTS
                        route = PhoneRoute.Recents
                    }
                }
            }
        }
    }

    // Live ContactsContract.PhoneLookup as the user types on PhoneDialpad.
    LaunchedEffect(route, dialInput) {
        if (route !is PhoneRoute.Dialpad) return@LaunchedEffect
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

    // Mark unseen missed calls read when opening CallDetails.
    LaunchedEffect(route) {
        statusMessage = null
        val r = route
        if (r is PhoneRoute.CallDetails) {
            val profile = PhoneFormatting.buildCallerProfile(r.seedEntry, recentCalls)
            val unseenIds = profile.calls.filter { it.isUnseenMissed }.map { it.id }
            if (unseenIds.isNotEmpty()) {
                withContext(ioDispatcher) { repository.markCallsRead(unseenIds) }
                recentCalls = recentCalls.map { entry ->
                    if (entry.id in unseenIds) entry.copy(isRead = true) else entry
                }
            }
        } else if (r is PhoneRoute.ContactDetails && auxRepository != null) {
            loadedContactDetail = withContext(ioDispatcher) {
                auxRepository.loadContactDetail(r.contactId, r.lookupUri)
            }
        }
    }

    fun tabToRoute(tab: PhoneTab): PhoneRoute = when (tab) {
        PhoneTab.FAVORITES -> PhoneRoute.Favorites
        PhoneTab.RECENTS -> PhoneRoute.Recents
        PhoneTab.CONTACTS -> PhoneRoute.Contacts
        PhoneTab.VOICEMAIL -> PhoneRoute.Voicemail
    }

    fun selectTab(tab: PhoneTab) {
        lastTab = tab
        statusMessage = null
        route = tabToRoute(tab)
    }

    fun navigateBack() {
        statusMessage = null
        route = when (route) {
            is PhoneRoute.Favorites,
            is PhoneRoute.Recents,
            is PhoneRoute.Contacts,
            is PhoneRoute.Voicemail,
            -> {
                onCloseApp()
                route
            }
            is PhoneRoute.Dialpad,
            is PhoneRoute.Search,
            is PhoneRoute.CallDetails,
            is PhoneRoute.Settings,
            is PhoneRoute.Deleted,
            -> tabToRoute(lastTab)
            is PhoneRoute.ContactDetails -> tabToRoute(lastTab)
            is PhoneRoute.EditContact -> {
                val c = (route as PhoneRoute.EditContact).contact
                PhoneRoute.ContactDetails(c.id, c.lookupUri, c.resolvedName)
            }
            is PhoneRoute.NewContact -> tabToRoute(lastTab)
            is PhoneRoute.DisplayOptions,
            is PhoneRoute.QuickResponses,
            is PhoneRoute.BlockedNumbers,
            -> PhoneRoute.Settings
            is PhoneRoute.DeletedBatch,
            is PhoneRoute.Erase,
            -> PhoneRoute.Deleted
        }
    }

    val isRootTab = route is PhoneRoute.Favorites ||
        route is PhoneRoute.Recents ||
        route is PhoneRoute.Contacts ||
        route is PhoneRoute.Voicemail

    BackHandler(enabled = !isRootTab) {
        navigateBack()
    }

    val nowMillis = nowProvider()
    val totalDeletedCalls = remember(deletedBatches) { deletedBatches.sumOf { it.calls.size } }
    val recentDayGroups = remember(recentCalls, nowMillis, zone) {
        buildRecentDayGroups(recentCalls, nowMillis, zone)
    }
    val favoriteContacts = remember(contacts) { contacts.filter { it.starred } }
    val frequentContacts = remember(contacts, recentCalls) {
        deriveFrequentContacts(contacts, recentCalls)
    }

    when (val r = route) {
        is PhoneRoute.Favorites -> {
            PhoneFavoritesScreen(
                favorites = favoriteContacts,
                frequents = frequentContacts,
                onHome = onCloseApp,
                onOpenSearch = { route = PhoneRoute.Search() },
                onOpenSettings = { route = PhoneRoute.Settings },
                onSelectTab = ::selectTab,
                onOpenDialpad = {
                    dialInput = ""
                    dialLookup = DialLookupState.Empty
                    route = PhoneRoute.Dialpad()
                },
                onOpenContact = { c ->
                    route = PhoneRoute.ContactDetails(c.id, c.lookupUri, c.displayName)
                },
                onAddFavorite = {
                    statusMessage = try {
                        pickFavorite.launch(
                            Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI),
                        )
                        null
                    } catch (e: ActivityNotFoundException) {
                        Log.e("RamsPhone", "No contact picker for ACTION_PICK on Phone.CONTENT_URI", e)
                        "No app can pick a contact."
                    }
                },
                errorMessage = statusMessage,
                onMessageContact = { c -> onSendMessage(c.primaryPhone) },
                onCallContact = { c ->
                    if (c.primaryPhone.isNotBlank()) onPlaceCall(c.primaryPhone)
                },
            )
        }

        is PhoneRoute.Recents -> {
            PhoneRecentsScreen(
                dayGroups = recentDayGroups,
                deletedCallCount = totalDeletedCalls,
                onHome = onCloseApp,
                onOpenSearch = { route = PhoneRoute.Search() },
                onOpenSettings = { route = PhoneRoute.Settings },
                onSelectTab = ::selectTab,
                onOpenDialpad = {
                    dialInput = ""
                    dialLookup = DialLookupState.Empty
                    route = PhoneRoute.Dialpad()
                },
                onOpenCallDetails = { entry ->
                    route = PhoneRoute.CallDetails(entry)
                },
                onCallEntry = { entry ->
                    if (entry.isDialable) onPlaceCall(entry.number)
                },
                onOpenDeleted = { route = PhoneRoute.Deleted },
            )
        }

        is PhoneRoute.Contacts -> {
            PhoneContactsScreen(
                contacts = contacts,
                displayOptions = displayOptions,
                onHome = onCloseApp,
                onOpenSearch = { route = PhoneRoute.Search() },
                onOpenSettings = { route = PhoneRoute.Settings },
                onSelectTab = ::selectTab,
                onOpenDialpad = {
                    dialInput = ""
                    dialLookup = DialLookupState.Empty
                    route = PhoneRoute.Dialpad()
                },
                onCreateContact = { route = PhoneRoute.NewContact() },
                onOpenContact = { c ->
                    route = PhoneRoute.ContactDetails(c.id, c.lookupUri, c.displayName)
                },
            )
        }

        is PhoneRoute.Voicemail -> {
            PhoneVoicemailScreen(
                voicemails = voicemails,
                onHome = onCloseApp,
                onOpenSearch = { route = PhoneRoute.Search() },
                onOpenSettings = { route = PhoneRoute.Settings },
                onSelectTab = ::selectTab,
                onOpenDialpad = {
                    dialInput = ""
                    dialLookup = DialLookupState.Empty
                    route = PhoneRoute.Dialpad()
                },
                onCallBack = { v -> if (v.number.isNotBlank()) onPlaceCall(v.number) },
                onMessage = { v -> if (v.number.isNotBlank()) onSendMessage(v.number) },
                onDeleteVoicemail = { v ->
                    scope.launch {
                        if (auxRepository != null) {
                            withContext(ioDispatcher) { auxRepository.deleteVoicemail(v.id) }
                            reloadNow()
                        }
                    }
                },
                onTogglePlayback = onToggleVoicemailPlayback,
            )
        }

        is PhoneRoute.Dialpad -> {
            PhoneDialpadScreen(
                digits = dialInput,
                lookupState = dialLookup,
                onDigitsChange = {
                    statusMessage = null
                    dialInput = it
                },
                onCall = { raw ->
                    val dialable = PhoneFormatting.extractDialableNumber(raw)
                    if (dialable.isNotEmpty()) {
                        val ok = onPlaceCall(dialable)
                        statusMessage = if (ok) null else "Could not place call."
                    }
                },
                onOpenMatchedContact = { match ->
                    if (!match.contactLookupUri.isNullOrBlank()) {
                        if (auxRepository != null) {
                            route = PhoneRoute.ContactDetails(null, match.contactLookupUri, match.name)
                        } else {
                            onOpenInPeople(match.contactLookupUri)
                        }
                    }
                },
                onCreateContact = { number ->
                    if (auxRepository != null) {
                        route = PhoneRoute.NewContact(initialPhone = number)
                    } else {
                        onAddToPeople(number)
                    }
                },
                onBack = { navigateBack() },
                onMoreOptions = { route = PhoneRoute.Settings },
                errorMessage = statusMessage,
            )
        }

        is PhoneRoute.Search -> {
            PhoneSearchScreen(
                contacts = contacts,
                initialQuery = r.initialQuery,
                onBack = { navigateBack() },
                onOpenContact = { c ->
                    route = PhoneRoute.ContactDetails(c.id, c.lookupUri, c.displayName)
                },
                onCallNumber = { number -> onPlaceCall(number) },
            )
        }

        is PhoneRoute.CallDetails -> {
            val profile = PhoneFormatting.buildCallerProfile(r.seedEntry, recentCalls)
            val subtitle = when {
                profile.isKnownContact -> {
                    val label = profile.contactLabel?.takeIf { it.isNotBlank() } ?: "Mobile"
                    "$label \u00B7 ${profile.formattedNumber}"
                }
                profile.presentation == NumberPresentation.RESTRICTED -> "Number withheld"
                else -> "Not in People"
            }
            val historyItems = buildCallDetailsHistory(profile.calls, nowMillis, zone)
            PhoneCallDetailsScreen(
                callerName = profile.displayTitle,
                callerSubtitle = subtitle,
                historyItems = historyItems,
                onBack = { navigateBack() },
                onMoreOptions = { route = PhoneRoute.Settings },
                onCall = {
                    if (profile.isDialable) {
                        val ok = onPlaceCall(profile.number)
                        statusMessage = if (ok) null else "Could not place call."
                    }
                },
                onMessage = { if (profile.isDialable) onSendMessage(profile.number) },
                onVideo = {
                    if (profile.isDialable) {
                        val ok = onPlaceCall(profile.number)
                        statusMessage = if (ok) null else "Could not place call."
                    }
                },
                onOpenContact = {
                    if (profile.isKnownContact && !profile.contactLookupUri.isNullOrBlank()) {
                        if (auxRepository != null) {
                            route = PhoneRoute.ContactDetails(null, profile.contactLookupUri, profile.displayTitle)
                        } else {
                            onOpenInPeople(profile.contactLookupUri)
                        }
                    } else if (profile.isDialable) {
                        val target = profile.formattedNumber.ifBlank { profile.number }
                        if (auxRepository != null) {
                            route = PhoneRoute.NewContact(initialPhone = target)
                        } else {
                            onAddToPeople(target)
                        }
                    }
                },
                onCopyNumber = {
                    val num = profile.formattedNumber.ifBlank { profile.number }
                    if (num.isNotBlank()) {
                        onCopyText("Phone number", num)
                        statusMessage = "Number copied."
                    }
                },
                onEditBeforeCall = {
                    val num = PhoneFormatting.extractDialableNumber(profile.number)
                    dialInput = num
                    route = PhoneRoute.Dialpad(num)
                },
                onBlockNumber = {
                    val num = profile.number.ifBlank { profile.formattedNumber }
                    if (auxRepository != null && num.isNotBlank()) {
                        scope.launch {
                            val res = withContext(ioDispatcher) { auxRepository.blockNumber(num) }
                            reloadNow()
                            statusMessage = when (res) {
                                PhoneActionResult.Ok -> "Blocked $num."
                                is PhoneActionResult.Error -> res.message
                            }
                        }
                    } else {
                        route = PhoneRoute.BlockedNumbers
                    }
                },
                onDeleteCallHistory = {
                    scope.launch {
                        withContext(ioDispatcher) {
                            repository.softDeleteCallerCalls(profile, nowProvider())
                        }
                        reloadNow()
                        route = PhoneRoute.Recents
                    }
                },
                statusMessage = statusMessage,
            )
        }

        is PhoneRoute.ContactDetails -> {
            val detail = loadedContactDetail ?: PhoneContactDetail(
                id = r.contactId ?: 0L,
                lookupUri = r.lookupUri,
                displayName = r.fallbackName,
            )
            PhoneContactDetailsScreen(
                contact = detail,
                onBack = { navigateBack() },
                onToggleFavorite = { starred ->
                    if (auxRepository != null && detail.id > 0L) {
                        scope.launch {
                            val res = withContext(ioDispatcher) {
                                auxRepository.setContactStarred(detail.id, starred)
                            }
                            if (res is PhoneActionResult.Ok) {
                                loadedContactDetail = detail.copy(starred = starred)
                                reloadNow()
                            } else if (res is PhoneActionResult.Error) {
                                statusMessage = res.message
                            }
                        }
                    }
                },
                onEdit = { route = PhoneRoute.EditContact(detail) },
                onMoreOptions = { route = PhoneRoute.Settings },
                onCall = { num -> if (num.isNotBlank()) onPlaceCall(num) },
                onMessage = { num -> if (num.isNotBlank()) onSendMessage(num) },
                onVideo = { num -> if (num.isNotBlank()) onPlaceCall(num) },
                onEmail = { addr -> if (addr.isNotBlank()) onSendEmail(addr) },
                onDirections = { addr -> if (addr.isNotBlank()) onOpenDirections(addr) },
                onShareContact = {
                    val lines = buildList {
                        add(detail.resolvedName)
                        detail.phones.forEach { add("${it.label}: ${it.value}") }
                        detail.emails.forEach { add("${it.label}: ${it.value}") }
                    }.joinToString("\n")
                    onShareText(lines)
                },
                onAddEmergencyContact = {
                    val opened = onOpenSystemAction("android.settings.SAFETY_CENTER")
                    if (!opened) statusMessage = "Manage emergency contacts in Settings."
                },
                onCallHistory = {
                    lastTab = PhoneTab.RECENTS
                    route = PhoneRoute.Recents
                },
                onBlockNumbers = { route = PhoneRoute.BlockedNumbers },
                onDeleteContact = {
                    if (auxRepository != null && detail.id > 0L) {
                        scope.launch {
                            val res = withContext(ioDispatcher) { auxRepository.deleteContact(detail.id) }
                            if (res is PhoneActionResult.Ok) {
                                reloadNow()
                                route = tabToRoute(lastTab)
                            } else if (res is PhoneActionResult.Error) {
                                statusMessage = res.message
                            }
                        }
                    }
                },
                statusMessage = statusMessage,
            )
        }

        is PhoneRoute.EditContact -> {
            val c = r.contact
            PhoneEditContactScreen(
                initial = ContactFormDraft(
                    contactId = c.id,
                    rawContactId = c.rawContactId,
                    firstName = c.firstName,
                    lastName = c.lastName,
                    company = c.company,
                    phone = c.phones.firstOrNull()?.value.orEmpty(),
                    phoneLabel = c.phones.firstOrNull()?.label ?: "Mobile",
                    email = c.emails.firstOrNull()?.value.orEmpty(),
                    emailLabel = c.emails.firstOrNull()?.label ?: "Home",
                    address = c.addresses.firstOrNull()?.value.orEmpty(),
                    addressLabel = c.addresses.firstOrNull()?.label ?: "Home",
                    birthday = c.birthday,
                    notes = c.notes,
                ),
                onCancel = { navigateBack() },
                onSave = { draft ->
                    if (auxRepository != null) {
                        scope.launch {
                            val (savedId, res) = withContext(ioDispatcher) {
                                auxRepository.saveContact(draft)
                            }
                            when (res) {
                                PhoneActionResult.Ok -> {
                                    reloadNow()
                                    route = PhoneRoute.ContactDetails(savedId, c.lookupUri, draft.firstName)
                                }
                                is PhoneActionResult.Error -> statusMessage = res.message
                            }
                        }
                    } else {
                        navigateBack()
                    }
                },
                errorMessage = statusMessage,
            )
        }

        is PhoneRoute.NewContact -> {
            PhoneNewContactScreen(
                initialPhone = r.initialPhone,
                onCancel = { navigateBack() },
                onSave = { draft ->
                    if (auxRepository != null) {
                        scope.launch {
                            val (_, res) = withContext(ioDispatcher) {
                                auxRepository.saveContact(draft)
                            }
                            when (res) {
                                PhoneActionResult.Ok -> {
                                    reloadNow()
                                    lastTab = PhoneTab.CONTACTS
                                    route = PhoneRoute.Contacts
                                }
                                is PhoneActionResult.Error -> statusMessage = res.message
                            }
                        }
                    } else {
                        navigateBack()
                    }
                },
                errorMessage = statusMessage,
            )
        }

        is PhoneRoute.Settings -> {
            PhoneSettingsScreen(
                blockedSummary = formatBlockedSummary(blockedNumbers.size, blockUnknown),
                onBack = { navigateBack() },
                onOpenDisplayOptions = { route = PhoneRoute.DisplayOptions },
                onOpenSoundsAndVibration = {
                    if (!onOpenSystemAction(Settings.ACTION_SOUND_SETTINGS)) {
                        statusMessage = "Sound settings unavailable."
                    }
                },
                onOpenQuickResponses = { route = PhoneRoute.QuickResponses },
                onOpenCallingAccounts = {
                    if (!onOpenSystemAction(TelecomManager.ACTION_CHANGE_PHONE_ACCOUNTS)) {
                        statusMessage = "Calling accounts settings unavailable."
                    }
                },
                onOpenBlockedNumbers = { route = PhoneRoute.BlockedNumbers },
                onOpenVoicemailSettings = {
                    if (!onOpenSystemAction(TelephonyManager.ACTION_CONFIGURE_VOICEMAIL)) {
                        statusMessage = "Carrier voicemail settings unavailable."
                    }
                },
                onOpenAccessibility = {
                    if (!onOpenSystemAction(TelecomManager.ACTION_SHOW_CALL_ACCESSIBILITY_SETTINGS)) {
                        statusMessage = "Call accessibility settings unavailable."
                    }
                },
                onUnsupportedFeature = { msg -> statusMessage = msg },
                statusMessage = statusMessage,
            )
        }

        is PhoneRoute.DisplayOptions -> {
            PhoneDisplayOptionsScreen(
                options = displayOptions,
                onUpdateOptions = { updated ->
                    displayOptions = updated
                    settingsStore?.saveDisplayOptions(updated)
                },
                onBack = { navigateBack() },
            )
        }

        is PhoneRoute.QuickResponses -> {
            PhoneQuickResponsesScreen(
                responses = quickResponses,
                onSaveResponses = { updated ->
                    quickResponses = updated
                    settingsStore?.saveQuickResponses(updated)
                },
                onBack = { navigateBack() },
            )
        }

        is PhoneRoute.BlockedNumbers -> {
            PhoneBlockedNumbersScreen(
                blockUnknown = blockUnknown,
                blockedNumbers = blockedNumbers,
                onToggleBlockUnknown = { enabled ->
                    blockUnknown = enabled
                    settingsStore?.saveBlockUnknown(enabled)
                },
                onAddBlockedNumber = { number ->
                    if (auxRepository != null) {
                        scope.launch {
                            val res = withContext(ioDispatcher) { auxRepository.blockNumber(number) }
                            reloadNow()
                            statusMessage = when (res) {
                                PhoneActionResult.Ok -> null
                                is PhoneActionResult.Error -> res.message
                            }
                        }
                    } else {
                        blockedNumbers = blockedNumbers + BlockedNumberEntry(
                            id = (blockedNumbers.maxOfOrNull { it.id } ?: 0L) + 1L,
                            number = number,
                        )
                    }
                },
                onUnblockNumber = { entry ->
                    if (auxRepository != null) {
                        scope.launch {
                            val res = withContext(ioDispatcher) { auxRepository.unblockNumber(entry) }
                            reloadNow()
                            statusMessage = when (res) {
                                PhoneActionResult.Ok -> null
                                is PhoneActionResult.Error -> res.message
                            }
                        }
                    } else {
                        blockedNumbers = blockedNumbers.filterNot { it.id == entry.id }
                    }
                },
                onBack = { navigateBack() },
                errorMessage = statusMessage,
            )
        }

        is PhoneRoute.Deleted -> {
            PhoneDeletedScreen(
                deletedBatches = deletedBatches,
                nowMillis = nowMillis,
                zone = zone,
                onBack = { navigateBack() },
                onOpenBatch = { batch -> route = PhoneRoute.DeletedBatch(batch.batchId) },
                onOpenErase = { route = PhoneRoute.Erase },
            )
        }

        is PhoneRoute.DeletedBatch -> {
            val batch = deletedBatches.firstOrNull { it.batchId == r.batchId }
            if (batch == null) {
                route = PhoneRoute.Deleted
            } else {
                PhoneDeletedBatchScreen(
                    batch = batch,
                    nowMillis = nowMillis,
                    zone = zone,
                    onBack = { navigateBack() },
                    onPutBack = {
                        scope.launch {
                            withContext(ioDispatcher) {
                                repository.restoreDeletedBatch(batch.batchId)
                            }
                            reloadNow()
                            route = PhoneRoute.Recents
                        }
                    },
                )
            }
        }

        is PhoneRoute.Erase -> {
            PhoneEraseScreen(
                totalDeletedCalls = totalDeletedCalls,
                onBack = { navigateBack() },
                onConfirmErase = {
                    scope.launch {
                        withContext(ioDispatcher) { repository.eraseAllDeleted() }
                        reloadNow()
                        route = PhoneRoute.Recents
                    }
                },
            )
        }
    }
}

/** Derives non-starred frequent contacts from real call frequency. */
private fun deriveFrequentContacts(
    contacts: List<PhoneContactSummary>,
    recentCalls: List<CallEntry>,
): List<PhoneContactSummary> {
    if (contacts.isEmpty() || recentCalls.isEmpty()) return emptyList()
    val nonStarred = contacts.filterNot { it.starred }
    val byLookup = nonStarred.mapNotNull { c -> c.lookupUri?.let { it to c } }.toMap()
    val byNumber = nonStarred.mapNotNull { c ->
        val key = PhoneFormatting.canonicalNumberKey(c.primaryPhone)
        if (key.isNotEmpty()) key to c else null
    }.toMap()
    val counts = LinkedHashMap<Long, Int>()
    val byId = nonStarred.associateBy { it.id }
    for (call in recentCalls) {
        val matched = call.contactLookupUri?.let { byLookup[it] }
            ?: byNumber[PhoneFormatting.canonicalNumberKey(call.number)]
        if (matched != null) {
            counts[matched.id] = (counts[matched.id] ?: 0) + 1
        }
    }
    return counts.entries
        .sortedByDescending { it.value }
        .take(5)
        .mapNotNull { byId[it.key] }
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

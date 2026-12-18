/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.provider.ContactsContract
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.vibeos.rams.ledger.LedgerEntry
import org.vibeos.rams.ledger.LedgerRepository

/**
 * Loads real contacts (starred Favorites, all Everyone, and Recent activity merging
 * `ContactsContract` + unread Phone/Messages entries from [LedgerRepository]) off the main
 * thread on [Dispatchers.IO].
 *
 * Uses the pre-granted `READ_CONTACTS` permission and never fabricates sample contacts when
 * the address book is empty or permission is revoked.
 */
@Composable
fun rememberCommunicationTabs(
    ledgerRepository: LedgerRepository = LedgerRepository.getInstance(LocalContext.current),
): List<CommunicationTab> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val ledgerSnapshot by ledgerRepository.snapshot.collectAsState()
    var refreshNonce by remember { mutableIntStateOf(0) }
    var contactsSnapshot by remember { mutableStateOf(ContactsSnapshot()) }

    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                refreshNonce++
            }
        }
        val registered = runCatching {
            context.contentResolver.registerContentObserver(
                ContactsContract.Contacts.CONTENT_URI,
                true,
                observer,
            )
            true
        }.getOrDefault(false)
        onDispose {
            if (registered) {
                runCatching { context.contentResolver.unregisterContentObserver(observer) }
            }
        }
    }

    LaunchedEffect(context, lifecycleOwner, refreshNonce) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            contactsSnapshot = withContext(Dispatchers.IO) {
                queryContactsSnapshot(context)
            }
        }
    }

    return remember(contactsSnapshot, ledgerSnapshot) {
        buildCommunicationTabs(
            contacts = contactsSnapshot,
            ledgerEntries = ledgerSnapshot.people + ledgerSnapshot.machines,
        )
    }
}

data class ContactsSnapshot(
    val favorites: List<CommunicationPerson> = emptyList(),
    val everyone: List<CommunicationPerson> = emptyList(),
    val recentContacts: List<CommunicationPerson> = emptyList(),
)

private val TIME_12H = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
private val DAY_OF_WEEK = DateTimeFormatter.ofPattern("EEEE", Locale.getDefault())

private fun formatRelativeTimestamp(epochMs: Long): String {
    if (epochMs <= 0L) return "Recent"
    val zone = ZoneId.systemDefault()
    val dt = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDateTime()
    val today = LocalDate.now(zone)
    return when (dt.toLocalDate()) {
        today -> dt.format(TIME_12H)
        today.minusDays(1) -> "Yesterday"
        else -> dt.format(DAY_OF_WEEK)
    }
}

fun buildCommunicationTabs(
    contacts: ContactsSnapshot,
    ledgerEntries: List<LedgerEntry>,
): List<CommunicationTab> {
    val byNameLower = contacts.everyone.associateBy { it.name.lowercase(Locale.ROOT) }
    val seenRecentKeys = HashSet<String>()
    val recentPeople = mutableListOf<CommunicationPerson>()

    // Unread communication notices from LedgerNotificationService appear first with orange dot.
    val commPackages = setOf(
        "org.vibeos.phone",
        "com.android.dialer",
        "com.android.server.telecom",
        "org.vibeos.messages",
        "com.android.messaging",
    )
    ledgerEntries
        .asSequence()
        .filter { it.packageName in commPackages || it.targetAppName == "Phone" || it.targetAppName == "Messages" }
        .sortedByDescending { it.postedAtMillis }
        .forEach { entry ->
            val rawName = entry.from.trim().ifEmpty { entry.text.trim() }
            if (rawName.isEmpty()) return@forEach
            val matched = byNameLower[rawName.lowercase(Locale.ROOT)]
            val key = matched?.id ?: "notice:${rawName.lowercase(Locale.ROOT)}"
            if (!seenRecentKeys.add(key)) return@forEach
            val kind = when {
                entry.targetAppName == "Messages" || entry.packageName.contains("messag") -> "Message"
                entry.from.contains("missed", ignoreCase = true) || entry.text.contains("missed", ignoreCase = true) -> "Missed call"
                else -> "Call"
            }
            val whenText = formatRelativeTimestamp(entry.postedAtMillis)
            recentPeople.add(
                CommunicationPerson(
                    id = key,
                    name = matched?.name ?: rawName,
                    detail = "$kind · $whenText",
                    isNew = entry.isNew,
                    phoneNumber = matched?.phoneNumber,
                    contactUri = matched?.contactUri,
                    clickable = matched?.contactUri != null,
                ),
            )
        }

    // Append recently contacted real people (deduplicated).
    contacts.recentContacts.forEach { person ->
        if (seenRecentKeys.add(person.id)) {
            recentPeople.add(person)
        }
    }

    return listOf(
        CommunicationTab(
            label = "Recent",
            people = recentPeople,
            emptyMessage = "No recent calls or messages.",
        ),
        CommunicationTab(
            label = "Favorites",
            people = contacts.favorites,
            emptyMessage = "No favorite contacts yet.",
        ),
        CommunicationTab(
            label = "Everyone",
            people = contacts.everyone,
            emptyMessage = "No contacts.",
        ),
    )
}

internal fun queryContactsSnapshot(context: Context): ContactsSnapshot {
    val userManager = context.getSystemService(UserManager::class.java)
    if (userManager != null && !userManager.isUserUnlocked) {
        return ContactsSnapshot()
    }
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
        PackageManager.PERMISSION_GRANTED
    ) {
        return ContactsSnapshot()
    }

    val phonesByContactId = HashMap<Long, Pair<String, String>>()
    try {
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL,
                ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY,
            ),
            null,
            null,
            "${ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY} DESC",
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val contactId = cursor.getLong(0)
                if (contactId in phonesByContactId) continue
                val number = cursor.getString(1)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                val type = cursor.getInt(2)
                val customLabel = cursor.getString(3)
                val typeLabel = ContactsContract.CommonDataKinds.Phone
                    .getTypeLabel(context.resources, type, customLabel)
                    .toString()
                    .ifBlank { "Mobile" }
                phonesByContactId[contactId] = number to typeLabel
            }
        }
    } catch (e: RuntimeException) {
        Log.w(TAG, "Failed to query contact phone numbers", e)
    }

    val favorites = mutableListOf<CommunicationPerson>()
    val everyone = mutableListOf<CommunicationPerson>()
    val recentRaw = mutableListOf<Pair<Long, CommunicationPerson>>()

    try {
        context.contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.LOOKUP_KEY,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                ContactsContract.Contacts.STARRED,
                ContactsContract.Contacts.LAST_TIME_CONTACTED,
            ),
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} IS NOT NULL",
            null,
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} COLLATE LOCALIZED ASC",
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val lookupKey = cursor.getString(1)
                val name = cursor.getString(2)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                val starred = cursor.getInt(3) != 0
                val lastContacted = cursor.getLong(4)
                val phone = phonesByContactId[id]
                val lookupUri = if (!lookupKey.isNullOrEmpty()) {
                    ContactsContract.Contacts.getLookupUri(id, lookupKey)
                } else {
                    null
                }
                val person = CommunicationPerson(
                    id = id.toString(),
                    name = name,
                    detail = phone?.second ?: "Contact",
                    isNew = false,
                    phoneNumber = phone?.first,
                    contactUri = lookupUri,
                    clickable = lookupUri != null,
                )
                everyone.add(person)
                if (starred) {
                    favorites.add(person)
                }
                if (lastContacted > 0L) {
                    recentRaw.add(
                        lastContacted to person.copy(
                            detail = "Contacted · ${formatRelativeTimestamp(lastContacted)}",
                        ),
                    )
                }
            }
        }
    } catch (e: RuntimeException) {
        Log.w(TAG, "Failed to query ContactsContract.Contacts", e)
    }

    val recentContacts = recentRaw
        .sortedByDescending { it.first }
        .map { it.second }

    return ContactsSnapshot(
        favorites = favorites,
        everyone = everyone,
        recentContacts = recentContacts,
    )
}

private const val TAG = "VibeCommContacts"

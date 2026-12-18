/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.search

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.provider.ContactsContract
import android.provider.SearchIndexablesContract
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Combined on-device searchable contacts and Settings pages. */
@Immutable
data class HomeSearchCatalog(
    val contacts: List<ContactSearchResult> = emptyList(),
    val settings: List<SettingsSearchResult> = HomeSearchSpec.defaultSettingsPages(),
)

/**
 * Loads real on-device contacts (`ContactsContract` via `READ_CONTACTS`, matching the
 * permission-checked Direct-Boot-safe pattern from the removed Communication provider) and
 * Settings pages (`SearchIndexablesContract.PROVIDER_INTERFACE`, matching AOSP
 * `SettingsIntelligence` `PreIndexDataCollector.java:105-145`, merged with VibeOS Settings
 * direct routes) on [Dispatchers.IO].
 *
 * Strictly on-device: zero network calls, zero web results, zero fake data.
 */
@Composable
fun rememberHomeSearchCatalog(): HomeSearchCatalog {
    val context = LocalContext.current
    var refreshNonce by remember { mutableIntStateOf(0) }
    var catalog by remember { mutableStateOf(HomeSearchCatalog()) }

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

    LaunchedEffect(context, refreshNonce) {
        catalog = withContext(Dispatchers.IO) {
            val contacts = querySearchContacts(context)
            val indexedSettings = querySettingsIndexables(context)
            HomeSearchCatalog(
                contacts = contacts,
                settings = HomeSearchSpec.mergeSettingsPages(
                    vibeOsPages = HomeSearchSpec.defaultSettingsPages(),
                    indexedPages = indexedSettings,
                ),
            )
        }
    }

    return catalog
}

/**
 * Queries real contacts via `ContactsContract` when the user is unlocked and `READ_CONTACTS`
 * is granted. Never fabricates sample contacts when permission is missing or address book is empty.
 */
internal fun querySearchContacts(context: Context): List<ContactSearchResult> {
    val userManager = context.getSystemService(UserManager::class.java)
    if (userManager != null && !userManager.isUserUnlocked) {
        return emptyList()
    }
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
        PackageManager.PERMISSION_GRANTED
    ) {
        return emptyList()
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
        Log.w(TAG, "Failed to query contact phone numbers for search", e)
    }

    val contacts = mutableListOf<ContactSearchResult>()
    try {
        context.contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.LOOKUP_KEY,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ),
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} IS NOT NULL",
            null,
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} COLLATE LOCALIZED ASC",
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val lookupKey = cursor.getString(1)
                val name = cursor.getString(2)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                val phone = phonesByContactId[id]
                val lookupUri = if (!lookupKey.isNullOrEmpty()) {
                    ContactsContract.Contacts.getLookupUri(id, lookupKey)?.toString()
                } else {
                    null
                }
                val detail = if (phone != null) "${phone.second} · ${phone.first}" else "Contact"
                contacts.add(
                    ContactSearchResult(
                        id = id.toString(),
                        name = name,
                        detail = detail,
                        phoneNumber = phone?.first,
                        contactUriString = lookupUri,
                    ),
                )
            }
        }
    } catch (e: RuntimeException) {
        Log.w(TAG, "Failed to query ContactsContract.Contacts for search", e)
    }
    return contacts
}

/**
 * Queries `SearchIndexablesContract.PROVIDER_INTERFACE` (`android.content.action.SEARCH_INDEXABLES_PROVIDER`)
 * raw indexables (`settings/indexables_raw`), matching AOSP `SettingsIntelligence`
 * (`packages/apps/SettingsIntelligence/src/com/android/settings/intelligence/search/indexing/PreIndexDataCollector.java:105-145`).
 */
internal fun querySettingsIndexables(context: Context): List<SettingsSearchResult> {
    val pm = context.packageManager
    val queryIntent = Intent(SearchIndexablesContract.PROVIDER_INTERFACE)
    val providers = runCatching {
        pm.queryIntentContentProviders(queryIntent, 0)
    }.getOrElse {
        Log.w(TAG, "Failed to enumerate SearchIndexables providers", it)
        return emptyList()
    }

    val results = mutableListOf<SettingsSearchResult>()
    for (resolveInfo in providers) {
        val providerInfo = resolveInfo.providerInfo ?: continue
        val authority = providerInfo.authority ?: continue
        val uri = Uri.Builder()
            .scheme("content")
            .authority(authority)
            .path(SearchIndexablesContract.INDEXABLES_RAW_PATH)
            .build()

        try {
            context.contentResolver.query(
                uri,
                SearchIndexablesContract.INDEXABLES_RAW_COLUMNS,
                null,
                null,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val title = cursor.getStringOrNull(SearchIndexablesContract.COLUMN_INDEX_RAW_TITLE)
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?: continue
                    val summary = cursor.getStringOrNull(SearchIndexablesContract.COLUMN_INDEX_RAW_SUMMARY_ON)
                        ?.trim()
                        ?: cursor.getStringOrNull(SearchIndexablesContract.COLUMN_INDEX_RAW_SCREEN_TITLE)?.trim()
                        ?: ""
                    val keywords = cursor.getStringOrNull(SearchIndexablesContract.COLUMN_INDEX_RAW_KEYWORDS)
                        ?.trim()
                        .orEmpty()
                    val key = cursor.getStringOrNull(SearchIndexablesContract.COLUMN_INDEX_RAW_KEY)
                        ?.trim()
                        .orEmpty()
                    val action = cursor.getStringOrNull(SearchIndexablesContract.COLUMN_INDEX_RAW_INTENT_ACTION)
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?: continue
                    val targetPkg = cursor.getStringOrNull(
                        SearchIndexablesContract.COLUMN_INDEX_RAW_INTENT_TARGET_PACKAGE,
                    )?.trim()?.takeIf { it.isNotEmpty() }
                    val targetClass = cursor.getStringOrNull(
                        SearchIndexablesContract.COLUMN_INDEX_RAW_INTENT_TARGET_CLASS,
                    )?.trim()?.takeIf { it.isNotEmpty() }

                    results.add(
                        SettingsSearchResult(
                            id = "idx:$authority:${key.ifEmpty { title }}",
                            title = title,
                            subtitle = summary,
                            keywords = keywords,
                            intentAction = action,
                            targetPackage = targetPkg,
                            targetClass = targetClass,
                        ),
                    )
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Permission denied querying SearchIndexables provider $authority", e)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed querying SearchIndexables provider $authority", e)
        }
    }
    return results
}

private fun android.database.Cursor.getStringOrNull(columnIndex: Int): String? =
    if (columnIndex in 0 until columnCount && !isNull(columnIndex)) getString(columnIndex) else null

private const val TAG = "HomeSearchProviders"

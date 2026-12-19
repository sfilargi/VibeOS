/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import android.Manifest
import android.app.Activity
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

/**
 * Phone › Favorites › Add, as AOSP Dialer (SpeedDialFragment.java:339-342, SpeedDialUiItemMutator.java:193-231):
 * the tile asks for a number with ACTION_PICK on Phone.CONTENT_URI and stars the picked number's contact.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class PhoneFavoritesPickTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val provider = FakeContactsProvider()
    private val pickedPhone: Uri =
        ContentUris.withAppendedId(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, 5L)

    @Before
    fun setUp() {
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, provider)
        Shadows.shadowOf(composeRule.activity.application)
            .grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
    }

    @Test
    fun starPickedContactStarsTheContactOfThePickedNumber() = runBlocking {
        val repo = AndroidPhoneAuxRepository(composeRule.activity)
        assertEquals(PhoneActionResult.Ok, repo.starPickedContact(pickedPhone))
        assertEquals(listOf(42L to 1), provider.starredUpdates)

        provider.starredUpdates.clear()
        val unknown = ContentUris.withAppendedId(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, 9L)
        assertTrue(repo.starPickedContact(unknown) is PhoneActionResult.Error)
        assertTrue(provider.starredUpdates.isEmpty())
    }

    @Test
    fun addTileOpensThePhonePickerAndStarsThePickedContact() {
        val activity = composeRule.activity
        composeRule.setContent {
            VibeTheme {
                PhoneApp(
                    repository = PhoneFlowAndStoreTest.FakeCallLogRepository(initialCalls = emptyList()),
                    auxRepository = AndroidPhoneAuxRepository(activity),
                    ioDispatcher = Dispatchers.Unconfined,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Favorites")[0].performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Add").performClick()
        composeRule.waitForIdle()

        val shadow = Shadows.shadowOf(activity)
        val request = shadow.nextStartedActivityForResult
        assertEquals(Intent.ACTION_PICK, request.intent.action)
        assertEquals(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, request.intent.data)

        shadow.receiveResult(request.intent, Activity.RESULT_OK, Intent().setData(pickedPhone))
        composeRule.waitForIdle()
        assertEquals(listOf(42L to 1), provider.starredUpdates)
    }

    /** Contacts provider with one phone row (data id 5) of contact 42. */
    class FakeContactsProvider : ContentProvider() {
        val starredUpdates = mutableListOf<Pair<Long, Int>>()

        override fun onCreate() = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val cols = projection ?: arrayOf(ContactsContract.Data.CONTACT_ID)
            val cursor = MatrixCursor(cols)
            val isPickedPhone = uri.pathSegments.firstOrNull() == "data" &&
                uri.lastPathSegment == "5"
            if (isPickedPhone && cols.contentEquals(arrayOf(ContactsContract.Data.CONTACT_ID))) {
                cursor.addRow(arrayOf<Any>(42L))
            }
            return cursor
        }

        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int {
            val starred = values?.getAsInteger(ContactsContract.Contacts.STARRED) ?: return 0
            if (uri.pathSegments.firstOrNull() != "contacts") return 0
            starredUpdates += ContentUris.parseId(uri) to starred
            return 1
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int = 0
    }
}

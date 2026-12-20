/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.contactspicker

import android.graphics.Color
import android.provider.ContactsContract.DisplayNameSources
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.android.contactspicker.data.model.MimeType
import com.android.contactspicker.data.model.PhoneContact
import com.android.contactspicker.data.model.PhoneEntry
import com.android.contactspicker.data.model.PickerUserState
import com.android.contactspicker.data.model.ProfileBlockedDialogData
import com.android.contactspicker.data.model.SectionKey
import com.android.contactspicker.data.model.contactsSelectionOf
import com.android.contactspicker.data.model.emptyContactsSelection
import com.android.contactspicker.ui.pickerscreen.ContactsPickerScreen
import com.android.contactspicker.ui.pickerscreen.SelectionBottomBar
import com.android.contactspicker.ui.theme.ContactsPickerAppTheme
import com.vibeos.ui.theme.VibePalette
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class ContactsPickerV5ScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val outDir: File
        get() = File(RamsScreenshotRule.resolveOutputDir(), "v36-aosp-pickers/contactspicker").apply {
            mkdirs()
        }

    private val mom = PhoneContact(
        id = 1L,
        displayName = "Mom",
        displayNameSource = DisplayNameSources.STRUCTURED_NAME,
        profilePictureUri = null,
        isFavorite = true,
        lookupKey = "mom",
        phones = listOf(PhoneEntry(101L, "+1 555 0142", "Mobile")),
    )
    private val alex = PhoneContact(
        id = 2L,
        displayName = "Alex Rivera",
        displayNameSource = DisplayNameSources.STRUCTURED_NAME,
        profilePictureUri = null,
        isFavorite = false,
        lookupKey = "alex",
        phones = listOf(
            PhoneEntry(201L, "+1 555 0199", "Mobile"),
            PhoneEntry(202L, "+1 555 0188", "Work"),
        ),
    )
    private val ben = PhoneContact(
        id = 3L,
        displayName = "Ben Carter",
        displayNameSource = DisplayNameSources.STRUCTURED_NAME,
        profilePictureUri = null,
        isFavorite = false,
        lookupKey = "ben",
        phones = listOf(PhoneEntry(301L, "+1 555 0114", "Mobile")),
    )

    private val sampleGroups = linkedMapOf(
        SectionKey.FavoriteSection to listOf(mom),
        SectionKey.StringKey("A") to listOf(alex),
        SectionKey.StringKey("B") to listOf(ben),
        SectionKey.StringKey("M") to listOf(mom),
    )

    private val userState = PickerUserState.Success(
        userIdToAvailableUsersMap = emptyMap(),
        selectedUserId = 0,
    )

    private fun renderAndVerify(name: String, uiState: ContactsUiState, showBar: Boolean = false, users: PickerUserState = userState) {
        val stateHolder = mutableStateOf(uiState)
        val bmp = screenshotRule.captureScreen(name) {
            ContactsPickerAppTheme {
                Box(Modifier.fillMaxSize().background(VibePalette.Black)) {
                    ContactsPickerScreen(
                        modifier = Modifier.fillMaxSize(),
                        uiState = stateHolder,
                        userState = users,
                        onToggleContactSelection = { _, _ -> },
                        onToggleEntrySelection = { _, _, _ -> },
                        onPrivacyDetailsBannerClicked = {},
                        onPrivacyDetailsOverflowMenuClicked = {},
                        onBackFromPrivacyDetails = {},
                        onPrivacyBannerDismissRequest = {},
                        onExpandRequest = {},
                        onQueryChange = {},
                        onExitSearch = {},
                        onBackFromPreview = {},
                        onProfileClicked = {},
                        onDismissProfileBlockedDialog = {},
                    )
                    if (showBar) {
                        Column(
                            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                        ) {
                            SelectionBottomBar(
                                selectedCount = 2,
                                isPreviewMode = uiState is ContactsPreviewState,
                                onPreviewClicked = {},
                                onDoneClick = {},
                                onClearSelection = {},
                                onBackFromPreview = {},
                                modifier = Modifier,
                            )
                        }
                    }
                }
            }
        }
        assertEquals(1272, bmp.width)
        assertEquals(2800, bmp.height)
        // Corner background must be pure VibeOS black (#000000).
        assertEquals(Color.BLACK, bmp.getPixel(4, 4))
        screenshotRule.savePng(bmp, File(outDir, "$name.png"))
        assertTrue(File(outDir, "$name.png").length() > 1000L)
    }

    @Test
    fun captureAllContactsPickerV5Screens() {
        renderAndVerify(
            "01_contacts_list",
            ContactsListState.Success(
                availableContactsGroups = sampleGroups,
                selectedContacts = emptyContactsSelection(),
                isMultiSelectEnabled = false,
                showPrivacyBanner = true,
                callingAppName = "Phone",
                requestedMimeTypes = listOf(MimeType.PHONE),
            ),
        )
        renderAndVerify(
            "02_contacts_selected",
            ContactsListState.Success(
                availableContactsGroups = sampleGroups,
                selectedContacts = contactsSelectionOf(1L, setOf(101L)),
                isMultiSelectEnabled = true,
                showPrivacyBanner = false,
                callingAppName = "Messages",
                requestedMimeTypes = listOf(MimeType.PHONE),
            ),
            showBar = true,
        )
        renderAndVerify(
            "03_contacts_search",
            SearchState.Success(
                query = "Mom",
                searchResults = listOf(mom),
                selectedContacts = emptyContactsSelection(),
            ),
        )
        renderAndVerify(
            "04_contacts_preview",
            ContactsPreviewState(
                contactsToDisplay = listOf(mom, alex),
                selectedContacts = contactsSelectionOf(1L, setOf(101L)),
                isMultiSelectEnabled = true,
            ),
            showBar = true,
        )
        renderAndVerify(
            "05_contacts_privacy_details",
            PrivacyDetailsState(
                callingAppName = "Phone",
                requestedMimeTypes = listOf(MimeType.STRUCTURED_NAME, MimeType.PHONE, MimeType.EMAIL),
            ),
        )
        renderAndVerify(
            "06_contacts_empty",
            ContactsListState.NoResults(
                titleText = "No contacts",
                descriptionText = "Contacts with phone numbers will appear here.",
            ),
        )
    }
}

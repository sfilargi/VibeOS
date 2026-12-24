/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.vibepass.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.vibepass.match.Origin
import org.vibeos.vibepass.sync.SyncStatus
import org.vibeos.vibepass.vault.HlcClock
import org.vibeos.vibepass.vault.SaveLogins
import org.vibeos.vibepass.vault.Vault
import org.vibeos.vibepass.vault.VaultDb
import org.vibeos.vibepass.vault.VaultItem
import java.security.SecureRandom
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class VaultUiTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun item_passwordHiddenUntilShown_andCopyButtonsWork() {
        var copied = ""
        compose.setContent {
            VibeTheme {
                ItemScreen(Fixtures.item, {}, {}, {}, { copied += "u" }, { copied += "p" }, { copied += "c" }, {}, {})
            }
        }
        compose.onNodeWithText("correct-horse-battery").assertDoesNotExist()
        compose.onNodeWithContentDescription("Show password").performClick()
        compose.onNodeWithText("correct-horse-battery").assertIsDisplayed()
        compose.onNodeWithContentDescription("Copy username").performClick()
        compose.onNodeWithContentDescription("Copy password").performClick()
        compose.onNodeWithContentDescription("Copy code").performClick()
        assertEquals("upc", copied)
        compose.onNodeWithText("287 082").assertIsDisplayed()
        compose.onNodeWithText("App, asks before filling").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun item_deleteNeedsTwoTaps() {
        var deleted = 0
        compose.setContent { VibeTheme { ItemScreen(Fixtures.item, {}, {}, { deleted++ }, {}, {}, {}, {}, {}) } }
        compose.onNodeWithText("Delete login").performScrollTo().performClick()
        assertEquals(0, deleted)
        compose.onNodeWithText("Tap again to delete").performScrollTo().performClick()
        assertEquals(1, deleted)
    }

    @Test
    fun item_passkeysShowAlgorithm_andDeleteNeedsTwoTaps() {
        val deleted = mutableListOf<String>()
        compose.setContent {
            VibeTheme { ItemScreen(Fixtures.itemWithPasskeys, {}, {}, {}, {}, {}, {}, {}, {}, onDeletePasskey = { deleted += it }) }
        }
        compose.onNodeWithText("ES256").assertIsDisplayed()
        compose.onNodeWithText("pq.example.org · work@example.org").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Post-quantum (ML-DSA-65)").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Delete passkey")[1].performScrollTo().performClick()
        assertTrue(deleted.isEmpty())
        compose.onNodeWithContentDescription("Tap again to delete the passkey").performClick()
        assertEquals(listOf("cred2"), deleted)
    }

    @Test
    fun import_reviewListsWhatComesAndWhatNot_andImports() {
        var imported = 0
        compose.setContent { VibeTheme { ImportScreen(Fixtures.importReview, TextFieldState(), {}, { imported++ }, {}, {}) } }
        compose.onNodeWithText("212 logins").assertIsDisplayed()
        compose.onNodeWithText("18 with one-time codes").assertIsDisplayed()
        compose.onNodeWithText("3 passkeys").assertIsDisplayed()
        compose.onNodeWithText("4 secure notes").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("1 passkey VibePass can't use").performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("Import") and hasClickAction()).performClick() // the title says "Import" too
        assertEquals(1, imported)
    }

    @Test
    fun import_passwordIsTypedAndSubmitted() {
        val pw = TextFieldState()
        var opened = 0
        compose.setContent { VibeTheme { ImportScreen(ImportUi.Password(false), pw, { opened++ }, {}, {}, {}) } }
        compose.onNodeWithContentDescription("File password").performTextInput("a")
        compose.onNodeWithText("Open").performClick()
        assertEquals("a", pw.text.toString())
        assertEquals(1, opened)
    }

    @Test
    fun import_doneOffersToDeleteTheFileOnce() {
        var deletes = 0
        var ui by mutableStateOf<ImportUi>(ImportUi.Done(2, 1, 0, null))
        compose.setContent { VibeTheme { ImportScreen(ui, TextFieldState(), {}, {}, { deletes++; ui = ImportUi.Done(2, 1, 0, true) }, {}) } }
        compose.onNodeWithText("2 new logins").assertIsDisplayed()
        compose.onNodeWithText("1 login updated").assertIsDisplayed()
        compose.onNodeWithText("Delete the export file").performClick()
        assertEquals(1, deletes)
        compose.onNodeWithText("Delete the export file").assertDoesNotExist()
        compose.onNodeWithText("The export file is deleted.").assertIsDisplayed()
    }

    @Test
    fun list_marksLoginsWithAPasskey() {
        compose.setContent { VibeTheme { LoginList(Fixtures.logins, {}, "") } }
        compose.onAllNodesWithContentDescription("Has a passkey").assertCountEquals(1)
    }

    @Test
    fun edit_fieldsTakeInput_andSaveIsCalled() {
        val f = EditFields()
        var saved = 0
        compose.setContent { VibeTheme { EditScreen(true, f, false, {}, { saved++ }, {}, {}) } }
        compose.onNodeWithContentDescription("Name, e.g. Bank").performTextInput("Bank")
        compose.onNodeWithContentDescription("password").performTextInput("s3cret")
        compose.onNodeWithContentDescription("Save").performClick()
        assertEquals("Bank", f.name.text.toString())
        assertEquals("s3cret", f.password.text.toString())
        assertEquals(1, saved)
    }

    @Test
    fun codes_tapCopiesAndCounterCodesHaveNext() {
        val copied = mutableListOf<String>()
        var next = 0
        compose.setContent {
            VibeTheme {
                HomeScreen(
                    tab = HomeTab.CODES, onTab = {}, onClose = {}, onSettings = {}, onLock = {},
                    logins = Fixtures.logins, search = TextFieldState(), searchOpen = false, onToggleSearch = {},
                    onOpenLogin = {}, onAddLogin = {}, codes = Fixtures.codes, onCopyCode = { copied += it.code }, onNextCode = { next++ },
                    generator = Fixtures.generator, onGenerator = {}, onRegenerate = {}, onCopyGenerated = {},
                )
            }
        }
        compose.onNodeWithText("Amazon").performClick()
        compose.onNodeWithText("Code setup unreadable").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Next code").performScrollTo().performClick()
        assertEquals(listOf("287082"), copied)
        assertEquals(1, next)
    }

    @Test
    fun lockedScreen_keyLostNeedsTwoTapsToErase() {
        var erased = 0
        compose.setContent {
            VibeTheme { LockedScreen(true, org.vibeos.vibepass.vault.UnlockFailure.KEY_LOST, {}, {}, {}, { erased++ }) }
        }
        compose.onNodeWithText("Erase vault").performClick()
        assertEquals(0, erased)
        compose.onNodeWithText("Tap again to erase").performClick()
        assertEquals(1, erased)
    }

    @Test
    fun spacedCodeGroupsDigitsOnly() {
        assertEquals("287 082", spacedCode("287082"))
        assertEquals("9428 7082", spacedCode("94287082"))
        assertEquals("7W6CJ", spacedCode("7W6CJ"))
    }
    @Test
    fun sync_rowsOpenAPage_namesAreSaved_newKeysAreNamedFirst() {
        val calls = Fixtures.SyncCalls()
        val fields = SyncFields()
        var ui by mutableStateOf<SyncUi>(SyncUi.On(Fixtures.devices))
        compose.setContent { VibeTheme { SyncScreen(ui, null, SyncStatus(on = true), fields, calls, {}) } }
        compose.onNodeWithText("YubiKey blue").performScrollTo().performClick()
        compose.onNodeWithText("Add a YubiKey").performScrollTo().performClick()
        assertEquals(listOf("open YubiKey blue", "nameNewKey 2"), calls.calls)

        calls.calls.clear()
        ui = SyncUi.Device(Fixtures.devices[2])
        compose.onNodeWithContentDescription("Name").performTextInput("x")
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Remove this YubiKey").performScrollTo().performClick()
        assertEquals(listOf("save YubiKey blue", "remove YubiKey blue"), calls.calls)

        // This phone: rename only (sync is turned off on the main page).
        ui = SyncUi.Device(Fixtures.devices[0])
        compose.onAllNodesWithText("Remove this phone").assertCountEquals(0)

        calls.calls.clear()
        ui = SyncUi.KeyName(2)
        compose.onNodeWithText("Continue").performClick()
        assertEquals(listOf("addKey"), calls.calls)
    }
}

/** The vault on Android's SQLite (VaultDb), as the app uses it. */
@RunWith(RobolectricTestRunner::class)
class VaultDbTest {
    private val key = SecretKeySpec(ByteArray(32).also { SecureRandom().nextBytes(it) }, "AES")

    @Test
    fun vaultRoundTripsThroughSqlite() {
        val db = VaultDb(ApplicationProvider.getApplicationContext(), null)
        val v = Vault(db, key, HlcClock("A"))
        val item = v.put(VaultItem(name = "Bank", username = "alex", password = "one", uris = listOf("androidapp://com.bank.app"),
            appCerts = mapOf("com.bank.app" to setOf("aa11")), totp = "JBSWY3DPEHPK3PXP"))
        v.put(item.copy(password = "two"))
        db.putMeta(mapOf(VaultDb.META_DEVICE to "A".toByteArray()))
        val again = Vault(db, key, HlcClock("A"))
        val back = again.item(item.id)!!
        assertEquals("two", back.password)
        assertEquals(setOf("aa11"), back.appCerts["com.bank.app"])
        assertEquals("JBSWY3DPEHPK3PXP", back.totp)
        assertEquals(listOf("one"), again.history(item.id).map { it.value })
        assertEquals("A", String(db.meta(VaultDb.META_DEVICE)!!))
        assertTrue(db.records().none { String(it.sealed, Charsets.ISO_8859_1).contains("two") })
        again.delete(item.id)
        assertNull(Vault(db, key, HlcClock("A")).item(item.id))
    }

    @Test
    fun saveUpdatesSameUsernameAndAddsOthers() {
        val v = Vault(VaultDb(ApplicationProvider.getApplicationContext(), null), key, HlcClock("A"))
        val web = Origin.Web("login.example.com", "org.vibeos.browser")
        assertEquals(SaveLogins.Outcome.ADDED, SaveLogins.save(v, SaveLogins.Pending(web, "alex", "p1")))
        assertEquals("example.com", v.items().single().name)
        assertEquals(SaveLogins.Outcome.UPDATED, SaveLogins.save(v, SaveLogins.Pending(web, "ALEX", "p2")))
        assertEquals(SaveLogins.Outcome.UNCHANGED, SaveLogins.save(v, SaveLogins.Pending(web, "alex", "p2")))
        assertEquals(SaveLogins.Outcome.ADDED, SaveLogins.save(v, SaveLogins.Pending(web, "other", "p3")))
        assertEquals(2, v.items().size)
        val app = Origin.App("com.bank.app", setOf("bb22"))
        SaveLogins.save(v, SaveLogins.Pending(app, "alex", "p4", "Bank"))
        val bank = v.items().first { it.name == "Bank" }
        assertEquals(setOf("bb22"), bank.appCerts["com.bank.app"])
        assertFalse(bank.uris.isEmpty())
        val token = SaveLogins.hold(SaveLogins.Pending(app, "x", "y"))
        assertEquals("x", SaveLogins.take(token)!!.username)
        assertNull(SaveLogins.take(token))
    }
}

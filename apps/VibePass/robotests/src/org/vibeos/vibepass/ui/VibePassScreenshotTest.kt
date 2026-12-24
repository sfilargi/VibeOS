/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.vibepass.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.screenshot.VibeScreenshotRule
import org.vibeos.vibepass.sync.SyncStatus
import org.vibeos.vibepass.vault.UnlockFailure

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class VibePassScreenshotTest {

    @get:Rule
    val screenshotRule = VibeScreenshotRule()

    private fun request(state: RequestUi, pin: String = ""): @Composable () -> Unit = {
        VibeTheme { SecurityKeyRequestScreen(state, Fixtures.request, TextFieldState(pin)) }
    }

    private fun home(
        tab: HomeTab,
        logins: List<LoginRow> = Fixtures.logins,
        searchOpen: Boolean = false,
        query: String = "",
        generator: GeneratorUi = Fixtures.generator,
    ): @Composable () -> Unit = {
        VibeTheme {
            HomeScreen(
                tab = tab, onTab = {}, onClose = {}, onSettings = {}, onLock = {},
                logins = logins, search = TextFieldState(query), searchOpen = searchOpen, onToggleSearch = {},
                onOpenLogin = {}, onAddLogin = {}, codes = Fixtures.codes, onCopyCode = {}, onNextCode = {},
                generator = generator, onGenerator = {}, onRegenerate = {}, onCopyGenerated = {},
            )
        }
    }

    @Test
    fun captureScreensAtMacanResolution() {
        val captures = listOf<Pair<String, @Composable () -> Unit>>(
            "vibepass-settings" to { VibeTheme { SettingsScreen(Fixtures.settings, {}, {}, {}, {}, {}, {}) } },
            "vibepass-settings-off" to {
                VibeTheme { SettingsScreen(Fixtures.settings.copy(autofillOn = false, lockMinutes = 60, lockOnScreenOff = false, nfc = NfcState.OFF), {}, {}, {}, {}, {}, {}) }
            },
            "vibepass-setup" to { VibeTheme { LockedScreen(false, null, {}, {}, {}, {}) } },
            "vibepass-locked" to { VibeTheme { LockedScreen(true, null, {}, {}, {}, {}) } },
            "vibepass-locked-no-screen-lock" to { VibeTheme { LockedScreen(false, UnlockFailure.NO_SCREEN_LOCK, {}, {}, {}, {}) } },
            "vibepass-locked-key-lost" to { VibeTheme { LockedScreen(true, UnlockFailure.KEY_LOST, {}, {}, {}, {}) } },
            "vibepass-logins" to home(HomeTab.LOGINS),
            "vibepass-logins-search" to home(HomeTab.LOGINS, searchOpen = true, query = "am"),
            "vibepass-logins-empty" to home(HomeTab.LOGINS, logins = emptyList()),
            "vibepass-codes" to home(HomeTab.CODES),
            "vibepass-generator" to home(HomeTab.GENERATOR),
            "vibepass-generator-passphrase" to home(HomeTab.GENERATOR, generator = Fixtures.passphrase),
            "vibepass-item" to { VibeTheme { ItemScreen(Fixtures.item, {}, {}, {}, {}, {}, {}, {}, {}) } },
            "vibepass-item-passkeys" to { VibeTheme { ItemScreen(Fixtures.itemWithPasskeys, {}, {}, {}, {}, {}, {}, {}, {}) } },
            "vibepass-edit-new" to { VibeTheme { EditScreen(true, EditFields(), false, {}, {}, {}, {}) } },
            "vibepass-edit-code-error" to {
                VibeTheme {
                    EditScreen(false, EditFields(TextFieldState("Bank"), TextFieldState("alex"), TextFieldState("hunter2"), TextFieldState("not a key!"),
                        TextFieldState("bank.example\nandroidapp://com.bank.app"), TextFieldState("")), true, {}, {}, {}, {})
                }
            },
            "vibepass-pick" to { VibeTheme { PickScreen("example.org", Fixtures.logins, TextFieldState(), {}, {}) } },
            "vibepass-confirm-app" to {
                VibeTheme { ConfirmAppScreen("Bank", "com.bank.app", "AB:CD:EF:01:23:45:67:89…", Fixtures.logins[1], {}, {}) }
            },
            "vibepass-scan" to { VibeTheme { ScanScreen(null, {}, {}) { } } },
            "vibepass-request-tap" to request(Fixtures.waiting),
            "vibepass-request-pin" to request(Fixtures.pin, pin = "1234"),
            "vibepass-request-accounts" to request(Fixtures.accounts),
            "vibepass-request-nfc-off" to request(Fixtures.nfcOff),
            "vibepass-request-error" to request(Fixtures.error),
            "vibepass-import-password" to { VibeTheme { ImportScreen(ImportUi.Password(false), TextFieldState("hunter2"), {}, {}, {}, {}) } },
            "vibepass-import-password-wrong" to { VibeTheme { ImportScreen(ImportUi.Password(true), TextFieldState(), {}, {}, {}, {}) } },
            "vibepass-import-review" to { VibeTheme { ImportScreen(Fixtures.importReview, TextFieldState(), {}, {}, {}, {}) } },
            "vibepass-import-done" to { VibeTheme { ImportScreen(ImportUi.Done(212, 3, 1, null), TextFieldState(), {}, {}, {}, {}) } },
            "vibepass-import-done-deleted" to { VibeTheme { ImportScreen(ImportUi.Done(212, 0, 0, true), TextFieldState(), {}, {}, {}, {}) } },
            "vibepass-import-account-restricted" to {
                VibeTheme { ImportScreen(ImportUi.Problem(ImportProblem.ACCOUNT_RESTRICTED), TextFieldState(), {}, {}, {}, {}) }
            },
        )
        val synced = SyncStatus(on = true, state = SyncStatus.State.IDLE, lastSync = System.currentTimeMillis() - 120_000)
        fun sync(ui: SyncUi, status: SyncStatus = synced, problem: String? = null, name: String = ""): @Composable () -> Unit = {
            VibeTheme { SyncScreen(ui, problem, status, SyncFields(name = TextFieldState(name)), Fixtures.SyncCalls(), {}) }
        }
        val syncCaptures = listOf<Pair<String, @Composable () -> Unit>>(
            "vibepass-sync-off" to sync(SyncUi.Off, SyncStatus()),
            "vibepass-sync-on" to sync(SyncUi.On(Fixtures.devices)),
            "vibepass-sync-new-vault-key" to sync(SyncUi.On(Fixtures.devices), synced.copy(state = SyncStatus.State.NEW_VAULT_KEY)),
            "vibepass-sync-key" to sync(SyncUi.Device(Fixtures.devices[2]), name = "YubiKey blue"),
            "vibepass-sync-this-phone" to sync(SyncUi.Device(Fixtures.devices[0]), name = "macan"),
            "vibepass-sync-key-name" to sync(SyncUi.KeyName(2), name = "YubiKey 3"),
            "vibepass-sync-name-problem" to sync(SyncUi.Device(Fixtures.devices[2]), problem = "A name is 1 to 64 characters, letters, numbers, spaces and punctuation."),
        )
        for ((name, content) in captures + syncCaptures) {
            val bmp = screenshotRule.captureV5Screen(name = name) { content() }
            assertEquals(VibeScreenshotRule.MACAN_WIDTH_PX, bmp.width)
            assertEquals(VibeScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
            bmp.recycle()
        }
    }
}

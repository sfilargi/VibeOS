// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import org.vibeos.vibepass.R
import org.vibeos.vibepass.importer.BitwardenImport

/** The Bitwarden import, one state per step (README "Bitwarden import"). */
sealed interface ImportUi {
    /** Reading the file, deriving the key, or writing to the vault. */
    data object Working : ImportUi

    /** A password-protected export: its file password. [wrong] after a password that did not open it. */
    data class Password(val wrong: Boolean) : ImportUi

    /** The file cannot be imported; [reason] says why and what to do. */
    data class Problem(val reason: ImportProblem) : ImportUi

    /** What the file holds, before anything is written. */
    data class Review(val logins: Int, val codes: Int, val passkeys: Int, val skipped: List<SkippedRow>) : ImportUi

    /** Written. [fileDeleted]: null while the export file is still there. */
    data class Done(val added: Int, val updated: Int, val unchanged: Int, val fileDeleted: Boolean?) : ImportUi
}

enum class ImportProblem { NOT_BITWARDEN, ACCOUNT_RESTRICTED, UNSUPPORTED_KDF, NOT_ENOUGH_MEMORY, UNREADABLE }

/** The review step for [e]: what will be imported and what is left out. */
fun importReview(e: BitwardenImport.Export): ImportUi.Review {
    val s = e.skipped
    val skipped = listOf(
        R.plurals.import_skip_notes to s.notes,
        R.plurals.import_skip_cards to s.cards,
        R.plurals.import_skip_identities to s.identities,
        R.plurals.import_skip_ssh to s.sshKeys,
        R.plurals.import_skip_other to s.other,
        R.plurals.import_skip_trash to s.trashed,
        R.plurals.import_skip_passkeys to s.passkeys,
    ).filter { it.second > 0 }.map { SkippedRow(it.first, it.second) }
    return ImportUi.Review(e.logins.size, e.withCodes, e.passkeys, skipped)
}

/** One line of the "Not imported" list: a plural resource and its count. */
data class SkippedRow(val plural: Int, val count: Int)

@Composable
fun ImportScreen(
    ui: ImportUi,
    password: TextFieldState,
    onPassword: () -> Unit,
    onImport: () -> Unit,
    onDeleteFile: () -> Unit,
    onClose: () -> Unit,
) {
    val title = stringResource(R.string.import_title)
    ListScreen(
        header = { ScreenHeader(title = title, nav = HeaderNav.close(onClose, stringResource(if (ui is ImportUi.Done) R.string.done else R.string.cancel))) },
        overlay = {
            when (ui) {
                is ImportUi.Password -> BottomFloating { PillButton(stringResource(R.string.import_open), onPassword, filled = true, icon = VibeIcons.LockOpen) }
                is ImportUi.Review -> if (ui.logins > 0) BottomFloating { PillButton(stringResource(R.string.import_go), onImport, filled = true, icon = VibeIcons.Download) }
                is ImportUi.Done -> if (ui.fileDeleted == null) BottomFloating { PillButton(stringResource(R.string.import_delete_file), onDeleteFile, icon = VibeIcons.Trash) }
                else -> Unit
            }
        },
    ) {
        when (ui) {
            ImportUi.Working -> Body(stringResource(R.string.import_working))
            is ImportUi.Password -> PasswordStep(ui, password, onPassword)
            is ImportUi.Problem -> Body(
                stringResource(
                    when (ui.reason) {
                        ImportProblem.NOT_BITWARDEN -> R.string.import_not_bitwarden
                        ImportProblem.ACCOUNT_RESTRICTED -> R.string.import_account_restricted
                        ImportProblem.UNSUPPORTED_KDF -> R.string.import_unsupported_kdf
                        ImportProblem.NOT_ENOUGH_MEMORY -> R.string.import_not_enough_memory
                        ImportProblem.UNREADABLE -> R.string.import_unreadable
                    },
                ),
                accent = true,
            )
            is ImportUi.Review -> {
                Body(stringResource(R.string.import_review_body))
                SectionLabel(stringResource(R.string.import_found))
                ListRow(title = pluralStringResource(R.plurals.import_logins, ui.logins, ui.logins), leading = { IconBadge(VibeIcons.User) })
                if (ui.codes > 0) ListRow(title = pluralStringResource(R.plurals.import_codes, ui.codes, ui.codes), leading = { IconBadge(VibeIcons.Clock) })
                if (ui.passkeys > 0) ListRow(title = pluralStringResource(R.plurals.import_passkeys, ui.passkeys, ui.passkeys), leading = { IconBadge(VibeIcons.Key) })
                if (ui.skipped.isNotEmpty()) {
                    SectionLabel(stringResource(R.string.import_skipped))
                    for (s in ui.skipped) ListRow(title = pluralStringResource(s.plural, s.count, s.count), leading = { IconBadge(VibeIcons.Ban) })
                }
            }
            is ImportUi.Done -> {
                Body(
                    stringResource(
                        when (ui.fileDeleted) {
                            null -> R.string.import_done_body
                            true -> R.string.import_file_deleted
                            false -> R.string.import_file_not_deleted
                        },
                    ),
                    accent = ui.fileDeleted == false,
                )
                SectionLabel(stringResource(R.string.import_result))
                ListRow(title = pluralStringResource(R.plurals.import_added, ui.added, ui.added), leading = { IconBadge(VibeIcons.Plus) })
                if (ui.updated > 0) ListRow(title = pluralStringResource(R.plurals.import_updated, ui.updated, ui.updated), leading = { IconBadge(VibeIcons.Refresh) })
                if (ui.unchanged > 0) ListRow(title = pluralStringResource(R.plurals.import_unchanged, ui.unchanged, ui.unchanged), leading = { IconBadge(VibeIcons.Check) })
            }
        }
    }
}

@Composable
private fun Body(text: String, accent: Boolean = false) {
    VibeText(
        text,
        style = VibeTheme.type.body,
        alpha = if (accent) 1f else VibeAlpha.Quiet,
        color = if (accent) VibeTheme.colors.accent else VibeTheme.colors.content,
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun PasswordStep(ui: ImportUi.Password, password: TextFieldState, onPassword: () -> Unit) {
    Body(stringResource(if (ui.wrong) R.string.import_password_wrong else R.string.import_password_body), accent = ui.wrong)
    SectionLabel(stringResource(R.string.import_file_password))
    val focus = remember { MutableInteractionSource() }
    val requester = remember { FocusRequester() }
    val hint = stringResource(R.string.import_file_password)
    BasicSecureTextField(
        state = password,
        textObfuscationMode = TextObfuscationMode.RevealLastTyped,
        textStyle = VibeTheme.type.body.copy(color = VibeTheme.colors.content),
        cursorBrush = SolidColor(VibeTheme.colors.accent),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        onKeyboardAction = { onPassword() },
        interactionSource = focus,
        modifier = Modifier.fillMaxWidth().height(56.dp).formUnderline(focus).padding(top = 16.dp)
            .focusRequester(requester).semantics { contentDescription = hint },
    )
    LaunchedEffect(Unit) { requester.requestFocus() }
}

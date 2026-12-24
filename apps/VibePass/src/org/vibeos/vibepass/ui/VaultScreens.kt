// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import com.vibeos.ui.components.VibeTextLine
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.BottomBar
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.FloatingCircleButton
import com.vibeos.ui.components.FloatingSearchField
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.PinnedListScreen
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.ScaleSlider
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SegmentedTabs
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.UnderlineTextField
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import kotlin.math.roundToInt
import org.vibeos.vibepass.R
import org.vibeos.vibepass.vault.UnlockFailure

/** A login in a list. */
data class LoginRow(val id: String, val title: String, val username: String, val hasPasskey: Boolean = false)

/** A login's current code on the Codes tab and the item screen. */
data class CodeRow(
    val id: String,
    val title: String,
    val account: String,
    val code: String,
    val secondsLeft: Int,
    val counterBased: Boolean,
    val unreadable: Boolean = false,
)

/** A login on its own screen. */
data class ItemUi(
    val id: String,
    val title: String,
    val username: String,
    val password: String,
    val code: CodeRow?,
    val links: List<LinkRow>,
    val notes: String,
    val history: List<HistoryRow>,
    val passkeys: List<PasskeyRow> = emptyList(),
)

/** A passkey of a login: read-only, as in Bitwarden; it can only be deleted. */
data class PasskeyRow(
    val credentialId: String,
    val site: String,
    val account: String,
    val algorithm: String,
    val postQuantum: Boolean,
)

data class LinkRow(val text: String, val kind: LinkKind)

enum class LinkKind { WEBSITE, APP_CONFIRMED, APP_UNCONFIRMED }

data class HistoryRow(val value: String, val date: String)

enum class HomeTab { LOGINS, CODES, GENERATOR }

/** Groups a code for reading ("123 456", "1234 5678"); Steam codes stay as they are. */
fun spacedCode(code: String): String =
    if (code.length < 6 || code.any { !it.isDigit() }) code else code.chunked((code.length + 1) / 2).joinToString(" ")

// ---------------------------------------------------------------------------------------------------------------
// Locked / setup

@Composable
fun LockedScreen(
    setUp: Boolean,
    failure: UnlockFailure?,
    onUnlock: () -> Unit,
    onClose: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    onErase: () -> Unit,
) {
    var eraseArmed by remember { mutableStateOf(false) }
    ListScreen(
        header = { ScreenHeader(title = stringResource(R.string.app_name), nav = HeaderNav.close(onClose)) },
        overlay = {
            BottomFloating {
                when (failure) {
                    UnlockFailure.NO_SCREEN_LOCK -> PillButton(stringResource(R.string.locked_screen_lock_settings), onOpenSecuritySettings, filled = true)
                    UnlockFailure.KEY_LOST -> PillButton(
                        stringResource(if (eraseArmed) R.string.locked_erase_confirm else R.string.locked_erase),
                        { if (eraseArmed) onErase() else eraseArmed = true },
                        filled = eraseArmed,
                    )
                    UnlockFailure.NO_STRONGBOX -> Unit
                    else -> PillButton(
                        stringResource(if (setUp) R.string.locked_unlock else R.string.locked_set_up),
                        onUnlock,
                        filled = true,
                        icon = if (setUp) VibeIcons.LockOpen else VibeIcons.Key,
                    )
                }
            }
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            IconBadge(if (setUp) VibeIcons.Lock else VibeIcons.Key, size = 64.dp, iconSize = 28.dp)
            Spacer(Modifier.height(20.dp))
            VibeText(
                stringResource(if (setUp) R.string.locked_title else R.string.setup_title),
                style = VibeTheme.type.titleMedium,
            )
            Spacer(Modifier.height(12.dp))
            VibeText(
                stringResource(
                    when (failure) {
                        UnlockFailure.NO_SCREEN_LOCK -> R.string.locked_no_screen_lock
                        UnlockFailure.KEY_LOST -> R.string.locked_key_lost
                        UnlockFailure.NO_STRONGBOX -> R.string.locked_no_strongbox
                        UnlockFailure.ERROR -> R.string.locked_error
                        else -> if (setUp) R.string.locked_body else R.string.setup_body
                    },
                ),
                style = VibeTheme.type.body,
                alpha = VibeAlpha.Quiet,
                color = if (failure != null && failure != UnlockFailure.CANCELLED) VibeTheme.colors.accent else VibeTheme.colors.content,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Home: Logins / Codes / Generator

@Composable
fun HomeScreen(
    tab: HomeTab,
    onTab: (HomeTab) -> Unit,
    onClose: () -> Unit,
    onSettings: () -> Unit,
    onLock: () -> Unit,
    logins: List<LoginRow>,
    search: TextFieldState,
    searchOpen: Boolean,
    onToggleSearch: () -> Unit,
    onOpenLogin: (String) -> Unit,
    onAddLogin: () -> Unit,
    codes: List<CodeRow>,
    onCopyCode: (CodeRow) -> Unit,
    onNextCode: (CodeRow) -> Unit,
    generator: GeneratorUi,
    onGenerator: (GeneratorUi) -> Unit,
    onRegenerate: () -> Unit,
    onCopyGenerated: () -> Unit,
) {
    val d = VibeTheme.dimens
    val labels = listOf(stringResource(R.string.tab_logins), stringResource(R.string.tab_codes), stringResource(R.string.tab_generator))
    PinnedListScreen(
        header = { halo ->
            ScreenHeader(title = stringResource(R.string.app_name), nav = HeaderNav.close(onClose), halo = halo) {
                if (tab == HomeTab.LOGINS) {
                    CircleIconButton(VibeIcons.Search, stringResource(R.string.search_logins), onToggleSearch)
                }
                CircleIconButton(VibeIcons.Lock, stringResource(R.string.lock_now), onLock)
                CircleIconButton(VibeIcons.Gear, stringResource(R.string.settings_title), onSettings)
            }
        },
        pinned = if (tab == HomeTab.LOGINS && searchOpen) {
            { FloatingSearchField(search, stringResource(R.string.search_logins)) }
        } else {
            null
        },
        bottomPadding = 210.dp,
        overlay = {
            BottomFloating {
                BottomBar(Modifier.semantics { contentDescription = labels[tab.ordinal] }) {
                    SegmentedTabs(labels, tab.ordinal, { onTab(HomeTab.entries[it]) })
                }
            }
            if (tab == HomeTab.LOGINS) {
                FloatingCircleButton(
                    icon = VibeIcons.Plus,
                    contentDescription = stringResource(R.string.add_login),
                    onClick = onAddLogin,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = d.pageMargin, bottom = 132.dp),
                )
            }
        },
    ) {
        when (tab) {
            HomeTab.LOGINS -> LoginList(logins, onOpenLogin, empty = stringResource(if (search.text.isEmpty()) R.string.logins_empty else R.string.logins_none_found))
            HomeTab.CODES -> CodeList(codes, onCopyCode, onNextCode)
            HomeTab.GENERATOR -> GeneratorPane(generator, onGenerator, onRegenerate, onCopyGenerated)
        }
    }
}

@Composable
fun LoginList(logins: List<LoginRow>, onOpen: (String) -> Unit, empty: String) {
    if (logins.isEmpty()) {
        VibeText(empty, style = VibeTheme.type.body, alpha = VibeAlpha.Quiet, modifier = Modifier.padding(top = 24.dp))
        return
    }
    for (l in logins) {
        ListRow(
            title = l.title,
            subtitle = l.username.ifEmpty { null },
            onClick = { onOpen(l.id) },
            leading = { InitialBadge(l.title.take(1).uppercase().ifEmpty { "?" }) },
            trailing = if (l.hasPasskey) {
                {
                    VibeIcon(
                        VibeIcons.Key, 18.dp, tint = VibeTheme.colors.content.copy(alpha = VibeAlpha.Quiet),
                        contentDescription = stringResource(R.string.login_has_passkey),
                    )
                }
            } else null,
        )
    }
}

@Composable
fun CodeList(codes: List<CodeRow>, onCopy: (CodeRow) -> Unit, onNext: (CodeRow) -> Unit) {
    if (codes.isEmpty()) {
        VibeText(stringResource(R.string.codes_empty), style = VibeTheme.type.body, alpha = VibeAlpha.Quiet, modifier = Modifier.padding(top = 24.dp))
        return
    }
    for (c in codes) CodeListRow(c, onCopy, onNext)
}

@Composable
private fun CodeListRow(c: CodeRow, onCopy: (CodeRow) -> Unit, onNext: (CodeRow) -> Unit) {
    val copy = stringResource(R.string.copy_code)
    ListRow(
        height = 88.dp,
        onClick = if (c.unreadable) null else ({ onCopy(c) }),
        leading = { InitialBadge(c.title.take(1).uppercase().ifEmpty { "?" }) },
        trailing = {
            if (c.unreadable) {
                VibeText(stringResource(R.string.code_unreadable), style = VibeTheme.type.supporting, color = VibeTheme.colors.accent)
            } else {
                Column(horizontalAlignment = Alignment.End) {
                    VibeText(spacedCode(c.code), style = VibeTheme.type.number, modifier = Modifier.semantics { contentDescription = "$copy ${c.code}" })
                    if (c.counterBased) {
                        VibeText(stringResource(R.string.code_next), style = VibeTheme.type.supporting, alpha = VibeAlpha.Quiet,
                            modifier = Modifier.padding(top = 2.dp))
                    } else {
                        VibeText(stringResource(R.string.code_seconds, c.secondsLeft), style = VibeTheme.type.supporting,
                            color = if (c.secondsLeft <= 5) VibeTheme.colors.accent else VibeTheme.colors.content, alpha = VibeAlpha.Quiet)
                    }
                }
                if (c.counterBased) {
                    Spacer(Modifier.width(8.dp))
                    CircleIconButton(VibeIcons.Refresh, stringResource(R.string.code_next), { onNext(c) }, size = 40.dp, iconSize = 18.dp)
                }
            }
        },
    ) {
        RowTitle(c.title)
        if (c.account.isNotEmpty()) RowSubtitle(c.account)
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Generator

data class GeneratorUi(
    val passphrase: Boolean = false,
    val length: Int = 16,
    val upper: Boolean = true,
    val lower: Boolean = true,
    val numbers: Boolean = true,
    val special: Boolean = false,
    val avoidAmbiguous: Boolean = false,
    val words: Int = 3,
    val separator: String = "-",
    val capitalize: Boolean = false,
    val includeNumber: Boolean = false,
    val value: String = "",
)

@Composable
fun GeneratorPane(g: GeneratorUi, onChange: (GeneratorUi) -> Unit, onRegenerate: () -> Unit, onCopy: () -> Unit, onUse: (() -> Unit)? = null) {
    Box(
        Modifier.fillMaxWidth().padding(top = 8.dp).vibeOutline(RoundedCornerShape(16.dp)).padding(20.dp),
    ) {
        VibeText(g.value, style = VibeTheme.type.bodyLarge, modifier = Modifier.semantics { contentDescription = g.value })
    }
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PillButton(stringResource(R.string.generator_new), onRegenerate, icon = VibeIcons.Refresh)
        if (onUse != null) {
            PillButton(stringResource(R.string.generator_use), onUse, filled = true, icon = VibeIcons.Check)
        } else {
            PillButton(stringResource(R.string.copy), onCopy, filled = true, icon = VibeIcons.Copy)
        }
    }
    SectionLabel(stringResource(R.string.generator_type))
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PillButton(stringResource(R.string.generator_password), { onChange(g.copy(passphrase = false)) }, filled = !g.passphrase)
        PillButton(stringResource(R.string.generator_passphrase), { onChange(g.copy(passphrase = true)) }, filled = g.passphrase)
    }
    if (!g.passphrase) {
        SliderRow(stringResource(R.string.generator_length), g.length, 8, 128, { onChange(g.copy(length = it)) })
        SwitchRow(stringResource(R.string.generator_upper), g.upper, { onChange(g.copy(upper = it)) })
        SwitchRow(stringResource(R.string.generator_lower), g.lower, { onChange(g.copy(lower = it)) })
        SwitchRow(stringResource(R.string.generator_numbers), g.numbers, { onChange(g.copy(numbers = it)) })
        SwitchRow(stringResource(R.string.generator_special), g.special, { onChange(g.copy(special = it)) })
        SwitchRow(stringResource(R.string.generator_ambiguous), g.avoidAmbiguous, { onChange(g.copy(avoidAmbiguous = it)) })
    } else {
        SliderRow(stringResource(R.string.generator_words), g.words, 3, 18, { onChange(g.copy(words = it)) })
        val seps = listOf("-", " ", ".", "_", ",")
        ListRow(
            title = stringResource(R.string.generator_separator),
            subtitle = if (g.separator == " ") stringResource(R.string.generator_space) else g.separator,
            onClick = { onChange(g.copy(separator = seps[(seps.indexOf(g.separator) + 1) % seps.size])) },
        )
        SwitchRow(stringResource(R.string.generator_capitalize), g.capitalize, { onChange(g.copy(capitalize = it)) })
        SwitchRow(stringResource(R.string.generator_include_number), g.includeNumber, { onChange(g.copy(includeNumber = it)) })
    }
}

/**
 * A number as v5's ruler slider (as Settings > Text size), Bitwarden's generator uses a slider too. [min]..[max] is
 * split in five equal steps so the six printed numbers are exact values.
 */
@Composable
private fun SliderRow(title: String, value: Int, min: Int, max: Int, onChange: (Int) -> Unit) {
    val labels = (0..5).map { (min + (max - min) * it / 5).toString() }
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth()) {
            VibeText(title, VibeTheme.type.bodySmall, Modifier.weight(1f))
            VibeText(value.toString(), VibeTheme.type.bodySmall)
        }
        ScaleSlider(
            value = value.coerceIn(min, max).toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            labels = labels,
            contentDescription = title,
            valueText = value.toString(),
            valueRange = min.toFloat()..max.toFloat(),
            keyboardEnabled = true,
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------
// One login

@Composable
fun ItemScreen(
    item: ItemUi,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCopyUsername: () -> Unit,
    onCopyPassword: () -> Unit,
    onCopyCode: () -> Unit,
    onNextCode: () -> Unit,
    onCopyHistory: (Int) -> Unit,
    onDeletePasskey: (String) -> Unit = {},
) {
    var reveal by remember(item.id) { mutableStateOf(false) }
    var passkeyArmed by remember(item.id) { mutableStateOf<String?>(null) }
    var deleteArmed by remember(item.id) { mutableStateOf(false) }
    ListScreen(
        header = {
            ScreenHeader(title = item.title, nav = HeaderNav.back(onBack)) {
                CircleIconButton(VibeIcons.Pen, stringResource(R.string.edit), onEdit)
            }
        },
    ) {
        if (item.username.isNotEmpty()) {
            ListRow(
                title = item.username,
                subtitle = stringResource(R.string.field_username),
                trailing = { CircleIconButton(VibeIcons.Copy, stringResource(R.string.copy_username), onCopyUsername, size = 40.dp, iconSize = 18.dp) },
            )
        }
        if (item.password.isNotEmpty()) {
            ListRow(
                title = if (reveal) item.password else "••••••••••",
                subtitle = stringResource(R.string.field_password),
                trailing = {
                    CircleIconButton(VibeIcons.Eye, stringResource(if (reveal) R.string.hide_password else R.string.show_password), { reveal = !reveal }, size = 40.dp, iconSize = 18.dp)
                    Spacer(Modifier.width(8.dp))
                    CircleIconButton(VibeIcons.Copy, stringResource(R.string.copy_password), onCopyPassword, size = 40.dp, iconSize = 18.dp)
                },
            )
        }
        item.code?.let { c ->
            ListRow(
                title = if (c.unreadable) stringResource(R.string.code_unreadable) else spacedCode(c.code),
                subtitle = if (c.counterBased) stringResource(R.string.field_code) else stringResource(R.string.field_code_seconds, c.secondsLeft),
                trailing = {
                    if (c.counterBased) {
                        CircleIconButton(VibeIcons.Refresh, stringResource(R.string.code_next), onNextCode, size = 40.dp, iconSize = 18.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    if (!c.unreadable) CircleIconButton(VibeIcons.Copy, stringResource(R.string.copy_code), onCopyCode, size = 40.dp, iconSize = 18.dp)
                },
            )
        }
        if (item.links.isNotEmpty()) {
            SectionLabel(stringResource(R.string.field_links))
            for (l in item.links) {
                // One line: package names and long addresses end in "…" instead of breaking mid-word.
                ListRow(leading = { IconBadge(if (l.kind == LinkKind.WEBSITE) VibeIcons.Globe else VibeIcons.Grid) }) {
                    VibeTextLine(l.text, VibeTheme.type.body)
                    RowSubtitle(
                        stringResource(
                            when (l.kind) {
                                LinkKind.WEBSITE -> R.string.link_website
                                LinkKind.APP_CONFIRMED -> R.string.link_app_confirmed
                                LinkKind.APP_UNCONFIRMED -> R.string.link_app_unconfirmed
                            },
                        ),
                    )
                }
            }
        }
        if (item.passkeys.isNotEmpty()) {
            SectionLabel(stringResource(R.string.field_passkeys))
            for (p in item.passkeys) {
                val armed = passkeyArmed == p.credentialId
                ListRow(
                    leading = { IconBadge(VibeIcons.Key) },
                    trailing = {
                        CircleIconButton(
                            VibeIcons.Trash,
                            stringResource(if (armed) R.string.passkey_delete_confirm else R.string.passkey_delete),
                            { if (armed) onDeletePasskey(p.credentialId) else passkeyArmed = p.credentialId },
                            size = 40.dp, iconSize = 18.dp, filled = armed,
                        )
                    },
                ) {
                    // The algorithm line never shares space, so "Post-quantum (ML-DSA-65)" is always whole.
                    VibeTextLine(listOf(p.site, p.account).filter { it.isNotEmpty() }.joinToString(" · "), VibeTheme.type.body)
                    RowSubtitle(if (p.postQuantum) stringResource(R.string.passkey_algorithm_pq, p.algorithm) else p.algorithm)
                }
            }
        }
        if (item.notes.isNotEmpty()) {
            SectionLabel(stringResource(R.string.field_notes))
            VibeText(item.notes, style = VibeTheme.type.body, modifier = Modifier.fillMaxWidth().bottomDivider().padding(vertical = 16.dp))
        }
        if (item.history.isNotEmpty()) {
            SectionLabel(stringResource(R.string.field_history))
            item.history.forEachIndexed { i, h ->
                ListRow(
                    title = if (reveal) h.value else "••••••••••",
                    subtitle = h.date,
                    trailing = { CircleIconButton(VibeIcons.Copy, stringResource(R.string.copy_old_password, h.date), { onCopyHistory(i) }, size = 40.dp, iconSize = 18.dp) },
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        PillButton(
            stringResource(if (deleteArmed) R.string.delete_confirm else R.string.delete),
            { if (deleteArmed) onDelete() else deleteArmed = true },
            icon = VibeIcons.Trash,
            filled = deleteArmed,
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Add / edit

class EditFields(
    val name: TextFieldState = TextFieldState(),
    val username: TextFieldState = TextFieldState(),
    val password: TextFieldState = TextFieldState(),
    val code: TextFieldState = TextFieldState(),
    val links: TextFieldState = TextFieldState(),
    val notes: TextFieldState = TextFieldState(),
)

@Composable
fun EditScreen(
    isNew: Boolean,
    fields: EditFields,
    codeError: Boolean,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onGenerate: () -> Unit,
    onScan: () -> Unit,
) {
    var reveal by remember { mutableStateOf(false) }
    ListScreen(
        header = {
            ScreenHeader(title = stringResource(if (isNew) R.string.edit_new_title else R.string.edit_title), nav = HeaderNav.close(onCancel, stringResource(R.string.cancel))) {
                CircleIconButton(VibeIcons.Check, stringResource(R.string.save), onSave, filled = true)
            }
        },
    ) {
        SectionLabel(stringResource(R.string.field_name))
        UnderlineTextField(fields.name, stringResource(R.string.field_name_hint), 56.dp,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        SectionLabel(stringResource(R.string.field_username))
        UnderlineTextField(fields.username, stringResource(R.string.field_username), 56.dp,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false))
        SectionLabel(stringResource(R.string.field_password))
        val passwordFocus = remember { MutableInteractionSource() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicSecureTextField(
                state = fields.password,
                textObfuscationMode = if (reveal) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                textStyle = VibeTheme.type.body.copy(color = VibeTheme.colors.content),
                cursorBrush = SolidColor(VibeTheme.colors.accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                interactionSource = passwordFocus,
                modifier = Modifier.weight(1f).height(56.dp).formUnderline(passwordFocus).padding(top = 16.dp)
                    .semantics { contentDescription = "password" },
            )
            Spacer(Modifier.width(8.dp))
            CircleIconButton(VibeIcons.Eye, stringResource(if (reveal) R.string.hide_password else R.string.show_password), { reveal = !reveal }, size = 40.dp, iconSize = 18.dp)
            Spacer(Modifier.width(8.dp))
            CircleIconButton(VibeIcons.Refresh, stringResource(R.string.generate_password), onGenerate, size = 40.dp, iconSize = 18.dp)
        }
        SectionLabel(stringResource(R.string.field_code))
        Row(verticalAlignment = Alignment.CenterVertically) {
            UnderlineTextField(fields.code, stringResource(R.string.field_code_hint), 56.dp, modifier = Modifier.weight(1f), accent = codeError,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, capitalization = KeyboardCapitalization.Characters))
            Spacer(Modifier.width(8.dp))
            CircleIconButton(VibeIcons.Camera, stringResource(R.string.scan_qr), onScan, size = 40.dp, iconSize = 18.dp)
        }
        if (codeError) {
            VibeText(stringResource(R.string.field_code_error), style = VibeTheme.type.supporting, color = VibeTheme.colors.accent, modifier = Modifier.padding(top = 6.dp))
        }
        SectionLabel(stringResource(R.string.field_links))
        val linksFocus = remember { MutableInteractionSource() }
        VibeTextField(fields.links, stringResource(R.string.field_links_hint), singleLine = false,
            interactionSource = linksFocus,
            modifier = Modifier.fillMaxWidth().formUnderline(linksFocus).padding(vertical = 12.dp),
            style = VibeTheme.type.body,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false))
        SectionLabel(stringResource(R.string.field_notes))
        val notesFocus = remember { MutableInteractionSource() }
        VibeTextField(fields.notes, stringResource(R.string.field_notes), singleLine = false,
            interactionSource = notesFocus,
            modifier = Modifier.fillMaxWidth().formUnderline(notesFocus).padding(vertical = 12.dp),
            style = VibeTheme.type.body,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Settings

data class VaultSettingsUi(
    val autofillOn: Boolean,
    val lockMinutes: Int,
    val lockOnScreenOff: Boolean,
    val nfc: NfcState,
    val syncOn: Boolean = false,
)

@Composable
fun SettingsScreen(
    s: VaultSettingsUi,
    onBack: () -> Unit,
    onAutofill: () -> Unit,
    onProviderSettings: () -> Unit,
    onLockMinutes: () -> Unit,
    onLockOnScreenOff: (Boolean) -> Unit,
    onNfcSettings: () -> Unit,
    onImport: () -> Unit = {},
    onSync: () -> Unit = {},
) {
    ListScreen(header = { ScreenHeader(title = stringResource(R.string.settings_title), nav = HeaderNav.back(onBack)) }) {
        SectionLabel(stringResource(R.string.settings_filling))
        ListRow(
            title = stringResource(R.string.settings_autofill),
            subtitle = stringResource(if (s.autofillOn) R.string.settings_autofill_on else R.string.settings_autofill_off),
            onClick = onAutofill,
            leading = { IconBadge(VibeIcons.Type) },
        )
        ListRow(
            title = stringResource(R.string.open_provider_settings),
            subtitle = stringResource(R.string.main_provider_subtitle),
            onClick = onProviderSettings,
            leading = { IconBadge(VibeIcons.Key) },
        )
        SectionLabel(stringResource(R.string.settings_lock))
        ListRow(
            title = stringResource(R.string.settings_lock_after),
            subtitle = if (s.lockMinutes >= 60) stringResource(R.string.settings_hour) else stringResource(R.string.settings_minutes, s.lockMinutes),
            onClick = onLockMinutes,
            leading = { IconBadge(VibeIcons.Clock) },
        )
        SwitchRow(stringResource(R.string.settings_lock_screen_off), s.lockOnScreenOff, onLockOnScreenOff, leading = { IconBadge(VibeIcons.Lock) })
        SectionLabel(stringResource(R.string.settings_sync_section))
        ListRow(
            title = stringResource(R.string.settings_sync),
            subtitle = stringResource(if (s.syncOn) R.string.settings_sync_on else R.string.settings_sync_off),
            onClick = onSync,
            leading = { IconBadge(VibeIcons.RotateCw) },
        )
        SectionLabel(stringResource(R.string.main_nfc_section))
        ListRow(
            title = stringResource(R.string.main_nfc_title),
            subtitle = stringResource(
                when (s.nfc) {
                    NfcState.ON -> R.string.main_nfc_on
                    NfcState.OFF -> R.string.main_nfc_off
                    NfcState.MISSING -> R.string.main_nfc_missing
                },
            ),
            onClick = if (s.nfc == NfcState.MISSING) null else onNfcSettings,
            leading = { IconBadge(VibeIcons.Nfc) },
        )
        SectionLabel(stringResource(R.string.settings_import_section))
        ListRow(
            title = stringResource(R.string.settings_import),
            subtitle = stringResource(R.string.settings_import_subtitle),
            onClick = onImport,
            leading = { IconBadge(VibeIcons.Download) },
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Autofill: pick a login / confirm an app

@Composable
fun PickScreen(forWhat: String, logins: List<LoginRow>, search: TextFieldState, onPick: (String) -> Unit, onClose: () -> Unit) {
    PinnedListScreen(
        header = { halo -> ScreenHeader(title = stringResource(R.string.pick_title), nav = HeaderNav.close(onClose), halo = halo) },
        pinned = { FloatingSearchField(search, stringResource(R.string.search_logins)) },
    ) {
        VibeText(stringResource(R.string.pick_body, forWhat), style = VibeTheme.type.bodySmall, alpha = VibeAlpha.Quiet,
            modifier = Modifier.fillMaxWidth().bottomDivider().padding(bottom = 16.dp))
        LoginList(logins, onPick, stringResource(if (search.text.isEmpty()) R.string.logins_empty else R.string.logins_none_found))
    }
}

@Composable
fun ConfirmAppScreen(appName: String, pkg: String, cert: String, login: LoginRow, onFill: () -> Unit, onClose: () -> Unit) {
    ListScreen(
        header = { ScreenHeader(title = stringResource(R.string.confirm_title), nav = HeaderNav.close(onClose, stringResource(R.string.cancel))) },
        overlay = { BottomFloating { PillButton(stringResource(R.string.confirm_fill, appName), onFill, filled = true, icon = VibeIcons.Key) } },
    ) {
        VibeText(stringResource(R.string.confirm_body, appName), style = VibeTheme.type.body, alpha = VibeAlpha.Quiet,
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp))
        ListRow(title = login.title, subtitle = login.username.ifEmpty { null }, leading = { InitialBadge(login.title.take(1).uppercase().ifEmpty { "?" }) })
        ListRow(title = appName, subtitle = pkg, leading = { IconBadge(VibeIcons.Grid) })
        ListRow(title = stringResource(R.string.confirm_cert), subtitle = cert, leading = { IconBadge(VibeIcons.Shield) })
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Code scanner frame (the camera view itself is an AndroidView supplied by the activity)

@Composable
fun ScanScreen(status: String?, onClose: () -> Unit, onPickImage: () -> Unit, camera: @Composable () -> Unit) {
    ListScreen(
        header = { ScreenHeader(title = stringResource(R.string.scan_title), nav = HeaderNav.close(onClose)) },
        overlay = { BottomFloating { PillButton(stringResource(R.string.scan_from_image), onPickImage, icon = VibeIcons.Image) } },
    ) {
        Box(Modifier.fillMaxWidth().height(360.dp).vibeOutline(RoundedCornerShape(16.dp)).padding(2.dp)) { camera() }
        VibeText(
            status ?: stringResource(R.string.scan_body),
            style = VibeTheme.type.body,
            alpha = VibeAlpha.Quiet,
            color = if (status != null) VibeTheme.colors.accent else VibeTheme.colors.content,
            modifier = Modifier.padding(top = 20.dp),
        )
    }
}

/** UnderlineTextField's line for fields it cannot wrap (secure, multi-line): 1.5 dp, cream at rest, orange focused. */
@Composable
internal fun Modifier.formUnderline(focus: MutableInteractionSource): Modifier {
    val focused by focus.collectIsFocusedAsState()
    return bottomDivider(color = if (focused) VibeTheme.colors.accent else VibeTheme.colors.content, width = VibeTheme.dimens.outline)
}

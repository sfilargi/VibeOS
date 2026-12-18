/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.BottomBar
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.FloatingCircleButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.dashedCircleOutline
import com.vibeos.ui.components.snapBorderWidth
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlin.math.ceil

/**
 * Shared VibeOS v5 building blocks for RamsPhone, ported from handover
 * `PhoneTabsParts.kt` and `PhoneFormParts.kt`, with exact CSS border-box / content-box
 * insets matching `Modifier.vibeOutline`'s CSS Values 4 `snapBorderWidth`.
 */

/** The four main tabs of Phone, in bar order. */
enum class PhoneTab(val label: String) {
    FAVORITES("Favorites"),
    RECENTS("Recents"),
    CONTACTS("Contacts"),
    VOICEMAIL("Voicemail"),
}

/** The twelve dial keys, row by row: digit and printed letters. */
internal val PhoneDialKeys = listOf(
    "1" to "", "2" to "ABC", "3" to "DEF",
    "4" to "GHI", "5" to "JKL", "6" to "MNO",
    "7" to "PQRS", "8" to "TUV", "9" to "WXYZ",
    "*" to "", "0" to "+", "#" to "",
)

/** Letter shown inside a caller/contact initial badge ("#" for bare numbers). */
internal fun phoneInitial(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return "#"
    val first = trimmed.first()
    return if (first == '+' || first in '0'..'9') "#" else first.uppercase()
}

/**
 * CSS Values 4 snapped border thickness in Dp (`4 px` at 3x for `1.5.dp`), matching
 * `Modifier.vibeOutline` so bordered containers inset their inner padding accurately.
 */
@Composable
internal fun cssBorderInset(width: Dp = VibeTheme.dimens.outline): Dp {
    val density = LocalDensity.current
    return with(density) {
        snapBorderWidth(width.toPx()).toDp()
    }
}

/**
 * Inter 4.1 `hhea` CSS `line-height: normal` box height (`ceil(ascent_px) + ceil(descent_px)`).
 * Reference: `vendor/vibeos/apps/Settings/src/org/vibeos/settings/SettingsV5Parts.kt:79-86`.
 */
@Composable
internal fun interNormalLineHeight(fontSizeSp: Float): TextUnit {
    val density = LocalDensity.current
    return with(density) {
        val sizePx = fontSizeSp.sp.toPx()
        val linePx = ceil(sizePx * 1984f / 2048f) + ceil(sizePx * 494f / 2048f)
        linePx.toSp()
    }
}

/**
 * Local variant of `VibeSwitch` using CSS-snapped `cssBorderInset() + 3.dp` inner padding
 * (`4 px + 9 px = 13 px` at 3x vs `Controls.kt`'s `4.5.dp = 14 px`).
 * Listed for `v5-design` follow-up.
 */
@Composable
internal fun PhoneSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    val inset = cssBorderInset() + 3.dp
    Row(
        modifier = modifier
            .size(width = 60.dp, height = 36.dp)
            .clip(shape)
            .vibeOutline(shape)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            )
            .padding(inset),
        horizontalArrangement = if (checked) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checked) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { AccentDot() }
        }
        Box(Modifier.size(27.dp).background(VibeTheme.colors.content, CircleShape))
    }
}

/**
 * Local variant of `PillButton` that uses `cssBorderInset()` (`4 px` at 3x) instead of
 * unsnapped `1.5.dp` (`5 px`) for CSS `box-sizing: border-box` bordered pills.
 */
@Composable
internal fun PhonePillButton(
    text: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    height: Dp = 48.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 22.dp),
    textStyle: TextStyle = VibeTheme.type.label,
    contentDescription: String? = null,
    bordered: Boolean = !filled,
) {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(height / 2)
    val borderInset = cssBorderInset()
    Row(
        modifier = modifier
            .height(height)
            .clip(shape)
            .then(if (filled) Modifier.background(colors.content) else Modifier.vibeOutline(shape))
            .vibeClickable(onClick, label = contentDescription)
            .then(if (bordered || !filled) Modifier.padding(borderInset) else Modifier)
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = if (filled) colors.onContent else colors.content
        VibeTextLine(text, textStyle, color = ink)
    }
}

/**
 * Local variant of `SegmentedTabs` using `cssBorderInset() + 4.5.dp` (`4 px + 13.5 px` at 3x)
 * to match CSS `border: 1.5px; padding: 4.5px; box-sizing: border-box`.
 */
@Composable
internal fun RowScope.PhoneSegmentedTabs(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(30.dp)
    val colors = VibeTheme.colors
    val inset = cssBorderInset() + 4.5.dp
    val textStyle = VibeTheme.type.bodySmall.copy(lineHeight = interNormalLineHeight(15f))
    Row(
        modifier = modifier
            .weight(1f)
            .height(60.dp)
            .vibeOutline(shape)
            .padding(inset),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val pill = RoundedCornerShape(24.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(pill)
                    .then(if (selected) Modifier.background(colors.content) else Modifier)
                    .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(index) }),
                contentAlignment = Alignment.Center,
            ) {
                VibeTextLine(label, textStyle, color = if (selected) colors.onContent else colors.content)
            }
        }
    }
}

/**
 * Frame of the four main Phone tabs: "Phone" header (Home, Search, Call settings),
 * scrollable list with 210 dp bottom clearance, floating dialpad button, and bottom section bar.
 */
@Composable
internal fun PhoneTabsScreen(
    currentTab: PhoneTab,
    onHome: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectTab: (PhoneTab) -> Unit,
    onOpenDialpad: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val d = VibeTheme.dimens
    val tabs = PhoneTab.entries
    ListScreen(
        header = {
            ScreenHeader(title = "Phone", nav = HeaderNav.home(onHome)) {
                CircleIconButton(VibeIcons.Search, "Search contacts and numbers", onOpenSearch)
                CircleIconButton(VibeIcons.MoreVertical, "Call settings", onOpenSettings)
            }
        },
        bottomPadding = 210.dp,
        overlay = {
            BottomFloating {
                BottomBar(Modifier.semantics { contentDescription = "Phone sections" }) {
                    PhoneSegmentedTabs(
                        items = tabs.map { it.label },
                        selectedIndex = tabs.indexOf(currentTab),
                        onSelect = { i ->
                            val target = tabs[i]
                            if (target != currentTab) onSelectTab(target)
                        },
                    )
                }
            }
            FloatingCircleButton(
                icon = VibeIcons.Dialpad,
                contentDescription = "Open dialpad",
                onClick = onOpenDialpad,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = d.pageMargin, bottom = 132.dp),
            )
        },
        content = content,
    )
}

/** Row title followed by the orange "new" dot, 10 dp apart. */
@Composable
internal fun PhoneTitleWithDot(
    text: String,
    dot: Boolean,
    modifier: Modifier = Modifier,
    dotLabel: String? = null,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowTitle(text, Modifier.weight(1f, fill = false))
        if (dot) {
            AccentDot(if (dotLabel != null) Modifier.semantics { contentDescription = dotLabel } else Modifier)
        }
    }
}

/**
 * Underline text input matching CSS `<input style="height: H; border-bottom: 1.5px solid ...">`
 * with snapped border width (`4 px` at 3x) so stacked form fields do not drift vertically.
 */
@Composable
internal fun PhoneFormInput(
    state: TextFieldState,
    label: String,
    height: Dp,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Default,
    onImeAction: (() -> Unit)? = null,
    onEscape: (() -> Unit)? = null,
    onFocusLost: (() -> Unit)? = null,
    accent: Boolean = false,
    autoFocus: Boolean = false,
) {
    val colors = VibeTheme.colors
    val borderWidth = cssBorderInset()
    val interaction = remember { MutableInteractionSource() }
    val interactionFocused by interaction.collectIsFocusedAsState()
    var focused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    if (autoFocus) {
        LaunchedEffect(Unit) { focusRequester.requestFocus() }
    }
    VibeTextField(
        state = state,
        placeholder = placeholder,
        modifier = modifier
            .fillMaxWidth()
            .height(height + borderWidth)
            .bottomDivider(
                color = if (accent || focused || interactionFocused) colors.accent else colors.content,
                width = borderWidth,
            )
            .padding(bottom = borderWidth)
            .focusRequester(focusRequester)
            .onFocusChanged {
                if (focused && !it.isFocused) onFocusLost?.invoke()
                focused = it.isFocused
            }
            .onPreviewKeyEvent {
                if (onEscape != null && it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
                    onEscape()
                    true
                } else {
                    false
                }
            },
        style = vibeTextStyle(19.sp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        onKeyboardAction = onImeAction?.let { action -> KeyboardActionHandler { action() } },
        interactionSource = interaction,
        contentDescription = label,
    )
}

/** One field definition of the Edit / New contact form. */
internal data class PhoneFormField(
    val key: String,
    val label: String,
    val keyboardType: KeyboardType = KeyboardType.Text,
    val tag: String? = null,
)

/** The eight fields of the contact form, in mockup order. */
internal val PhoneFormContactFields = listOf(
    PhoneFormField("first", "First name"),
    PhoneFormField("last", "Last name"),
    PhoneFormField("company", "Company"),
    PhoneFormField("phone", "Phone", KeyboardType.Phone, "Mobile"),
    PhoneFormField("email", "Email", KeyboardType.Email, "Home"),
    PhoneFormField("address", "Address", KeyboardType.Text, "Home"),
    PhoneFormField("birthday", "Birthday"),
    PhoneFormField("notes", "Notes"),
)

@Composable
internal fun rememberPhoneFormContact(initial: Map<String, String>): List<TextFieldState> =
    PhoneFormContactFields.map { rememberTextFieldState(initial[it.key].orEmpty()) }

private data class PhoneFormAddRow(val title: String, val subtitle: String? = null)

private val PhoneFormAddRows = listOf(
    PhoneFormAddRow("Add phone"),
    PhoneFormAddRow("Add email"),
    PhoneFormAddRow("More fields", "Nickname, website, relationship, label"),
)

/**
 * Contact editor body: 96 dp photo circle (initial or add-person glyph), picture button,
 * the 8 underline fields with type pills, and the 3 "Add ..." rows.
 */
@Composable
internal fun PhoneFormContactEditor(
    values: List<TextFieldState>,
    pictureLabel: String,
    dashedPhoto: Boolean,
    errorMessage: String? = null,
    onPictureClick: () -> Unit = {},
    onExtraRowClick: (String) -> Unit = {},
) {
    val first = values[0].text.toString().trim()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .then(
                    if (dashedPhoto) Modifier.dashedCircleOutline(width = cssBorderInset())
                    else Modifier.vibeOutline(CircleShape),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (first.isNotEmpty()) {
                VibeText(first.first().uppercase(), vibeTextStyle(38.sp, FontWeight.ExtraLight))
            } else {
                VibeIcon(VibeIcons.UserPlus, 30.dp)
            }
        }
        Box(
            modifier = Modifier
                .height(36.dp)
                .vibeClickable(onClick = onPictureClick)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            VibeText(pictureLabel, vibeTextStyle(15.sp).copy(textDecoration = TextDecoration.Underline))
        }
    }

    if (!errorMessage.isNullOrBlank()) {
        VibeText(
            text = errorMessage,
            style = vibeTextStyle(14.sp, lineHeight = 18.sp),
            color = VibeTheme.colors.accent,
            modifier = Modifier.padding(bottom = 8.dp),
        )
    }

    val last = PhoneFormContactFields.lastIndex
    PhoneFormContactFields.forEachIndexed { i, field ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                VibeText(field.label, vibeTextStyle(13.sp, lineHeight = 18.sp), alpha = VibeAlpha.Muted)
                PhoneFormInput(
                    state = values[i],
                    label = field.label,
                    height = 34.dp,
                    keyboardType = field.keyboardType,
                    imeAction = if (i < last) ImeAction.Next else ImeAction.Done,
                )
            }
            field.tag?.let { tag ->
                PhonePillButton(
                    text = tag,
                    onClick = {},
                    height = 36.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    textStyle = vibeTextStyle(14.sp),
                    contentDescription = "${field.label} type, $tag",
                )
            }
        }
    }

    PhoneFormAddRows.forEach { row ->
        ListRow(
            title = row.title,
            subtitle = row.subtitle,
            height = 72.dp,
            leading = { IconBadge(VibeIcons.Plus) },
            onClick = { onExtraRowClick(row.title) },
        )
    }
}

/** Round action under a contact/caller name: 56 dp outlined circle, 22 dp icon, 13 sp label. */
@Composable
internal fun PhoneFormActionItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(72.dp)
            .vibeClickable(onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .vibeOutline(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            VibeIcon(icon, 22.dp)
        }
        VibeText(label, VibeTheme.type.meta)
    }
}

/** Bare 44 dp slot with a 20 dp icon at Quiet alpha (history, blocked numbers). */
@Composable
internal fun PhoneFormIconSlot(icon: ImageVector) {
    Box(Modifier.size(VibeTheme.dimens.badge), contentAlignment = Alignment.Center) {
        VibeIcon(icon, 20.dp, tint = VibeTheme.colors.content.copy(alpha = VibeAlpha.Quiet))
    }
}

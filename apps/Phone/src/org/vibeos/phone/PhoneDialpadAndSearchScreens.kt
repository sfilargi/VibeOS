/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.topDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTopExtraInsets
import com.vibeos.ui.theme.vibeTextStyle
import com.vibeos.ui.components.HaloSize

private const val MaxDialDigits = 20
private const val LookupMinDigits = 3
private const val NationalDigitCount = 10
private val DialGridWidth = 304.dp

private const val SearchPlaceholder = "Search contacts and numbers"
private const val SearchDialableLength = 3
private val SearchNotDialable = Regex("[^0-9+]")
private val SearchWhitespace = Regex("""\s""")

/** Phone › Dialpad (mockup PhoneDialpad). */
@Composable
fun PhoneDialpadScreen(
    digits: String,
    lookupState: DialLookupState,
    onDigitsChange: (String) -> Unit,
    onCall: (String) -> Unit,
    onOpenMatchedContact: (PhoneLookupMatch) -> Unit,
    onCreateContact: (String) -> Unit,
    onBack: () -> Unit,
    onMoreOptions: () -> Unit,
    errorMessage: String? = null,
) {
    val shown = if (digits.length == NationalDigitCount && digits.all { it in '0'..'9' }) {
        "(" + digits.substring(0, 3) + ") " + digits.substring(3, 6) + "-" + digits.substring(6)
    } else {
        digits
    }
    val d = VibeTheme.dimens
    val plainDigits = digits.filter { it in '0'..'9' }
    val matched = (lookupState as? DialLookupState.Matched)?.match

    VibeScreen {
        ScreenHeader(title = "", nav = HeaderNav.back(onBack)) {
            CircleIconButton(VibeIcons.MoreVertical, "More options", onMoreOptions)
        }

        // Dialed number.
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(top = 132.dp, start = d.pageMargin, end = d.pageMargin)
                .fillMaxWidth()
                .height(56.dp),
            contentAlignment = Alignment.Center,
        ) {
            VibeTextLine(
                text = shown,
                style = vibeTextStyle(40.sp, FontWeight.ExtraLight, 56.sp, 1.sp, tabularNumbers = true),
                modifier = Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = "Number"
                    stateDescription = shown
                },
            )
        }

        // Matched contact or "Create new contact" banner.
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(top = 204.dp, start = d.pageMargin, end = d.pageMargin)
                .fillMaxWidth(),
        ) {
            when {
                matched != null -> {
                    val labelPart = matched.label?.takeIf { it.isNotBlank() } ?: "Mobile"
                    DialMatchRow(onClick = { onOpenMatchedContact(matched) }) {
                        InitialBadge(phoneInitial(matched.name))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            VibeTextLine(matched.name, vibeTextStyle(19.sp, FontWeight.Light))
                            VibeTextLine(
                                "$labelPart \u00B7 $shown",
                                vibeTextStyle(14.sp, FontWeight.Light),
                                alpha = VibeAlpha.Muted,
                            )
                        }
                    }
                }
                plainDigits.length >= LookupMinDigits || digits.length >= LookupMinDigits -> {
                    DialMatchRow(onClick = { onCreateContact(digits) }) {
                        IconBadge(VibeIcons.UserPlus)
                        VibeTextLine("Create new contact", vibeTextStyle(19.sp, FontWeight.Light))
                    }
                }
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            VibeText(
                text = errorMessage,
                style = vibeTextStyle(14.sp, FontWeight.Light, 18.sp),
                color = VibeTheme.colors.accent,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 278.dp, start = d.pageMargin, end = d.pageMargin)
                    .fillMaxWidth(),
            )
        }

        // Responsive centered 304 dp 3x4 keypad grid (top 300 dp).
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 300.dp)
                .width(DialGridWidth),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PhoneDialKeys.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { (key, letters) ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            DialpadKey(key, letters) {
                                if (digits.length < MaxDialDigits) onDigitsChange(digits + key)
                            }
                        }
                    }
                }
            }
        }

        // Call button and backspace key (top 676 dp).
        Row(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 676.dp)
                .width(DialGridWidth),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.weight(1f))
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                CircleIconButton(
                    icon = VibeIcons.Phone,
                    contentDescription = "Call",
                    onClick = { onCall(digits) },
                    size = 76.dp,
                    iconSize = 28.dp,
                    filled = true,
                )
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (digits.isNotEmpty()) {
                    DialDeleteKey(
                        onDelete = { onDigitsChange(digits.dropLast(1)) },
                        onClear = { onDigitsChange("") },
                    )
                }
            }
        }
    }
}

@Composable
private fun DialMatchRow(onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .topDivider()
            .bottomDivider()
            .vibeClickable(onClick)
            .padding(vertical = VibeTheme.dimens.divider)
            .height(72.dp),
        horizontalArrangement = Arrangement.spacedBy(VibeTheme.dimens.gap),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun DialpadKey(key: String, letters: String, onClick: () -> Unit) {
    CircleButton(
        onClick = onClick,
        contentDescription = if (letters.isEmpty()) key else "$key $letters",
        size = 76.dp,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            VibeText(key, vibeTextStyle(28.sp, FontWeight.Light, 30.sp))
            if (letters.isNotEmpty()) {
                VibeText(letters, vibeTextStyle(10.sp, FontWeight.Light, 12.sp, 1.2.sp), alpha = VibeAlpha.Muted)
            }
        }
    }
}

@Composable
private fun DialDeleteKey(onDelete: () -> Unit, onClear: () -> Unit) {
    val doubleTapMillis = LocalViewConfiguration.current.doubleTapTimeoutMillis
    var lastTap by remember { mutableLongStateOf(0L) }
    CircleIconButton(
        icon = VibeIcons.Backspace,
        contentDescription = "Delete digit",
        onClick = {
            val now = SystemClock.uptimeMillis()
            if (now - lastTap <= doubleTapMillis) onClear() else onDelete()
            lastTap = now
        },
        size = 56.dp,
        iconSize = 26.dp,
        outlined = false,
    )
}

/** Phone › Search (mockup PhoneSearch). */
@Composable
fun PhoneSearchScreen(
    contacts: List<PhoneContactSummary>,
    initialQuery: String = "",
    onBack: () -> Unit,
    onOpenContact: (PhoneContactSummary) -> Unit,
    onCallNumber: (String) -> Unit,
) {
    val query = rememberTextFieldState(initialQuery)
    val q = query.text.toString().trim().lowercase()
    val digits = q.replace(SearchNotDialable, "")
    val results = if (q.isEmpty()) {
        emptyList()
    } else {
        contacts.filter { c ->
            c.displayName.lowercase().contains(q) ||
                (digits.isNotEmpty() && c.primaryPhone.replace(SearchWhitespace, "").contains(digits))
        }
    }
    val count = "${results.size} " + if (results.size == 1) "result" else "results"

    ListScreen(
        header = {
            PhoneSearchHeader(
                query = query,
                status = count,
                onBack = onBack,
            )
        },
    ) {
        if (digits.length >= SearchDialableLength) {
            ListRow(
                height = 72.dp,
                onClick = { onCallNumber(digits) },
                leading = { IconBadge(VibeIcons.Phone) },
            ) {
                VibeTextLine("Call $digits", vibeTextStyle(19.sp, FontWeight.Light))
            }
        }
        if (results.isNotEmpty()) {
            SectionLabel("Contacts", top = 8.dp)
            results.forEach { contact ->
                // PhoneSearch.dc.html result row div omits box-sizing:border-box -> 72 + 1 = 73 dp.
                ListRow(
                    height = 72.dp + VibeTheme.dimens.divider,
                    onClick = { onOpenContact(contact) },
                    leading = { InitialBadge(phoneInitial(contact.displayName)) },
                    trailing = {
                        CircleIconButton(
                            VibeIcons.Phone,
                            "Call ${contact.displayName}",
                            { onCallNumber(contact.primaryPhone) },
                            size = 44.dp,
                            iconSize = 18.dp,
                        )
                    },
                ) {
                    RowTitle(contact.displayName)
                    val detail = if (contact.primaryPhone.isNotBlank()) {
                        "${contact.primaryPhoneLabel} \u00B7 ${contact.primaryPhone}"
                    } else {
                        contact.primaryPhoneLabel
                    }
                    RowSubtitle(detail)
                }
            }
        }
        when {
            q.isEmpty() -> SearchHintText("Search by name or number")
            results.isEmpty() && digits.length < SearchDialableLength -> SearchHintText("No contacts match")
            results.isEmpty() -> SearchHintText("No contacts match")
        }
    }
}

@Composable
private fun PhoneSearchHeader(
    query: TextFieldState,
    status: String,
    onBack: () -> Unit,
) {
    val d = VibeTheme.dimens
    val colors = VibeTheme.colors
    val fieldShape = RoundedCornerShape(24.dp)
    val borderInset = cssBorderInset()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .blackHalo(blur = HaloSize.Header.blur, spread = HaloSize.Header.spread)
            .background(colors.background)
            .windowInsetsPadding(vibeTopExtraInsets())
            .height(d.headerHeight)
            .padding(start = d.pageMargin, end = d.pageMargin, top = d.headerTop, bottom = d.headerBottom),
        horizontalArrangement = Arrangement.spacedBy(d.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(VibeIcons.ArrowLeft, "Back", onBack)
        Row(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .vibeOutline(fieldShape)
                // CSS border-box: 1.5px snapped border (4px at 3x) + 18px start / 4px end padding.
                .padding(start = 18.dp + borderInset, end = 4.dp + borderInset)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    stateDescription = status
                },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeIcon(VibeIcons.Search, 18.dp)
            VibeTextField(
                state = query,
                placeholder = SearchPlaceholder,
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp),
                style = vibeTextStyle(16.sp, FontWeight.Light),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
            CircleIconButton(
                icon = VibeIcons.Close,
                contentDescription = "Clear search",
                onClick = { query.clearText() },
                size = 40.dp,
                iconSize = 18.dp,
                outlined = false,
            )
        }
    }
}

@Composable
private fun SearchHintText(text: String) {
    VibeText(
        text = text,
        style = vibeTextStyle(16.sp, FontWeight.Light, 22.sp),
        alpha = VibeAlpha.Muted,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 40.dp),
    )
}

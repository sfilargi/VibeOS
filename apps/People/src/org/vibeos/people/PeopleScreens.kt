/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.BottomBar
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.FloatingCircleButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.LocalFloatingOverlay
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.interNormalLineHeight
import com.vibeos.ui.theme.vibeTextStyle
import java.time.LocalTime
import java.time.ZoneId

// ---------------------------------------------------------------------------
// 1. PhoneContacts (mockup PhoneContacts) & real People contacts list
// ---------------------------------------------------------------------------

private val PhoneSectionLabels = listOf("Favorites", "Recents", "Contacts", "Voicemail")

/**
 * Contacts list screen (mockup `PhoneContacts`).
 * Serves both the standalone People address book (`title = "People"`, inline search,
 * Deleted & vCard Files sections) and the exact `PhoneContacts` mockup chrome when
 * [showPhoneChrome] is enabled.
 */
@Composable
fun PhoneContactsScreen(
    groups: List<LetterGroup>,
    totalPeopleCount: Int,
    deletedCount: Int,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onOpenPerson: (Person) -> Unit,
    onNewPerson: () -> Unit,
    onOpenDeleted: () -> Unit,
    onClose: () -> Unit,
    pickMode: Boolean = false,
    title: String = if (pickMode) "Choose a person" else "People",
    showPhoneChrome: Boolean = false,
    onOpenDialpad: () -> Unit = {},
    onSelectPhoneTab: (Int) -> Unit = {},
    onOpenMore: () -> Unit = {},
    onImportFromFile: (() -> Unit)? = null,
    onExportToFile: (() -> Unit)? = null,
    transferBanner: String? = null,
    canCancelTransfer: Boolean = false,
    onCancelTransfer: () -> Unit = {},
) {
    val d = VibeTheme.dimens
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val showSearchField = !showPhoneChrome && (pickMode || searchOpen || searchQuery.isNotEmpty())

    ListScreen(
        header = {
            ScreenHeader(
                title = if (showPhoneChrome) "Phone" else title,
                nav = HeaderNav.home(onClose),
            ) {
                CircleIconButton(
                    icon = VibeIcons.Search,
                    contentDescription = "Search contacts and numbers",
                    onClick = {
                        if (showPhoneChrome) {
                            onOpenMore()
                        } else {
                            searchOpen = !searchOpen
                            if (!searchOpen && searchQuery.isNotEmpty()) onSearchChange("")
                        }
                    },
                )
                if (showPhoneChrome || !pickMode) {
                    CircleIconButton(
                        icon = VibeIcons.MoreVertical,
                        contentDescription = if (showPhoneChrome) "Call settings" else "More options",
                        onClick = onOpenMore,
                    )
                }
            }
        },
        bottomPadding = if (showPhoneChrome) 210.dp else d.listBottom,
        overlay = {
            if (showPhoneChrome) {
                BottomFloating {
                    BottomBar(Modifier.semantics { contentDescription = "Phone sections" }) {
                        PeopleSegmentedTabs(
                            items = PhoneSectionLabels,
                            selectedIndex = 2,
                            onSelect = onSelectPhoneTab,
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
            }
        },
    ) {
        if (transferBanner != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeText(
                    text = transferBanner,
                    style = VibeTheme.type.supporting,
                    alpha = VibeAlpha.Muted,
                    modifier = Modifier.weight(1f),
                )
                if (canCancelTransfer) {
                    Chip(text = "Cancel", onClick = onCancelTransfer)
                }
            }
        }

        if (showSearchField) {
            PeopleSearchBar(
                query = searchQuery,
                onQueryChange = onSearchChange,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }

        if (!pickMode && searchQuery.isEmpty()) {
            ListRow(
                title = "Create new contact",
                height = 72.dp,
                leading = { IconBadge(VibeIcons.UserPlus) },
                onClick = onNewPerson,
            )
        }

        if (totalPeopleCount == 0 && searchQuery.isEmpty() && !showPhoneChrome) {
            VibeText(
                text = "No people.",
                style = VibeTheme.type.body,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
            )
        } else if (groups.isEmpty() && searchQuery.isNotEmpty()) {
            VibeText(
                text = "No person matching \u201C${searchQuery.trim()}\u201D.",
                style = VibeTheme.type.body,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
            )
        } else {
            groups.forEach { group ->
                SectionLabel(group.letter, top = 20.dp)
                group.people.forEach { person ->
                    val kindSubtitle = person.preferredPhone?.kind?.ifBlank { "Mobile" }
                        ?: person.emails.firstOrNull()?.kind?.ifBlank { "Email" }
                        ?: if (showPhoneChrome) "Mobile" else null
                    val semanticsLabel = if (kindSubtitle != null) {
                        "${person.name}, ${kindSubtitle.lowercase()}"
                    } else {
                        person.name
                    }
                    ListRow(
                        title = person.name,
                        subtitle = kindSubtitle,
                        height = 72.dp,
                        modifier = Modifier.semantics { contentDescription = semanticsLabel },
                        leading = { InitialBadge(personInitial(person.name)) },
                        onClick = { onOpenPerson(person) },
                    )
                }
            }
        }

        if (!showPhoneChrome && searchQuery.isEmpty() && !pickMode) {
            if (deletedCount > 0) {
                SectionLabel("Deleted", top = 28.dp)
                ListRow(
                    title = "Deleted",
                    subtitle = PeopleFormatting.formatDeletedRowSubtitle(deletedCount),
                    height = 76.dp,
                    leading = { IconBadge(VibeIcons.Trash) },
                    onClick = onOpenDeleted,
                )
            }
            if (onImportFromFile != null || onExportToFile != null) {
                SectionLabel("Files", top = 28.dp)
                if (onImportFromFile != null) {
                    ListRow(
                        title = "Import from file",
                        subtitle = "Add people from a .vcf file",
                        height = 76.dp,
                        leading = { IconBadge(VibeIcons.Download) },
                        onClick = onImportFromFile,
                    )
                }
                if (onExportToFile != null && totalPeopleCount > 0) {
                    ListRow(
                        title = "Export to file",
                        subtitle = "Save all people to a .vcf file",
                        height = 76.dp,
                        leading = { IconBadge(VibeIcons.Share) },
                        onClick = onExportToFile,
                    )
                }
            }
        }
    }
}

@Composable
private fun PeopleSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberTextFieldState(query)
    LaunchedEffect(query) {
        if (state.text.toString() != query) {
            state.edit { replace(0, length, query) }
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { current ->
            if (current != query) onQueryChange(current)
        }
    }
    val shape = RoundedCornerShape(24.dp)
    val borderInset = cssBorderInset()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .vibeOutline(shape)
            .padding(horizontal = 16.dp + borderInset),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(VibeIcons.Search, 18.dp, tint = VibeTheme.colors.content.copy(alpha = VibeAlpha.Muted))
        VibeTextField(
            state = state,
            placeholder = "Search people",
            modifier = Modifier
                .weight(1f)
                .height(44.dp),
            contentDescription = "Search people",
        )
        if (query.isNotEmpty()) {
            CircleIconButton(
                icon = VibeIcons.Close,
                contentDescription = "Clear search",
                onClick = {
                    state.clearText()
                    onQueryChange("")
                },
                size = 32.dp,
                iconSize = 14.dp,
                outlined = false,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 2. PhoneContactDetails (mockup PhoneContactDetails)
// ---------------------------------------------------------------------------

/**
 * Contact detail screen (mockup `PhoneContactDetails`).
 * Displays the 112 dp initial badge, 38 sp name, 4-action bar (Call, Text, Video, Email),
 * optional multi-number selector chips when a contact has multiple phone numbers,
 * Contact info rows, and More actions (Share, Emergency, Call history, Block, Delete).
 */
@Composable
fun PhoneContactDetailsScreen(
    person: Person,
    onBack: () -> Unit,
    onToggleFavorite: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onMoreOptions: () -> Unit,
    onCall: (String) -> Unit,
    onText: (String) -> Unit,
    onVideo: (String) -> Unit,
    onEmail: (String) -> Unit,
    onDirections: (String) -> Unit,
    onChoosePhone: (Int) -> Unit = {},
    onShareContact: () -> Unit = {},
    onAddEmergencyContact: () -> Unit = {},
    onCallHistory: () -> Unit = {},
    onBlockNumbers: () -> Unit = {},
    onDeleteContact: () -> Unit = {},
    statusMessage: String? = null,
) {
    val preferredPhone = person.preferredPhone?.value.orEmpty()
    val primaryEmail = person.emails.firstOrNull()?.value.orEmpty()

    ListScreen(
        header = {
            ScreenHeader(title = "", nav = HeaderNav.back(onBack)) {
                CircleButton(
                    onClick = null,
                    contentDescription = "Favorite",
                    modifier = Modifier.toggleable(
                        value = person.starred,
                        role = Role.Button,
                        onValueChange = onToggleFavorite,
                    ),
                ) {
                    VibeIcon(if (person.starred) VibeIcons.StarFilled else VibeIcons.Star, 20.dp)
                }
                CircleIconButton(VibeIcons.Pen, "Edit contact", onClick = onEdit)
                CircleIconButton(VibeIcons.MoreVertical, "More options", onClick = onMoreOptions)
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InitialBadge(
                personInitial(person.name),
                size = 112.dp,
                style = vibeTextStyle(44.sp, FontWeight.ExtraLight, 1.em),
            )
            VibeText(person.name, vibeTextStyle(38.sp, FontWeight.ExtraLight, 46.sp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(bottom = 20.dp + VibeTheme.dimens.divider),
            horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
        ) {
            PeopleActionItem(VibeIcons.Phone, "Call") {
                if (preferredPhone.isNotBlank()) onCall(preferredPhone)
            }
            PeopleActionItem(VibeIcons.Message, "Text") {
                onText(preferredPhone)
            }
            PeopleActionItem(VibeIcons.Video, "Video") {
                onVideo(preferredPhone)
            }
            PeopleActionItem(VibeIcons.Mail, "Email") {
                onEmail(primaryEmail)
            }
        }

        if (!statusMessage.isNullOrBlank()) {
            VibeText(
                text = statusMessage,
                style = vibeTextStyle(14.sp, lineHeight = 18.sp),
                color = VibeTheme.colors.accent,
                modifier = Modifier.padding(top = 12.dp),
            )
        }

        if (person.phones.size > 1) {
            SectionLabel("Number to call and message", top = 20.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val labels = PeopleFormatting.phoneChoiceLabels(person.phones)
                labels.forEachIndexed { idx, label ->
                    Chip(
                        text = label,
                        selected = idx == person.chosenPhoneIndex,
                        onClick = { onChoosePhone(idx) },
                    )
                }
            }
        }

        SectionLabel("Contact info", top = 20.dp)
        person.phones.forEach { phone ->
            ListRow(
                height = 72.dp,
                onClick = { onCall(phone.value) },
                trailing = {
                    CircleIconButton(
                        icon = VibeIcons.Video,
                        contentDescription = "Video call ${person.name}",
                        onClick = { onVideo(phone.value) },
                        size = 44.dp,
                        iconSize = 18.dp,
                    )
                    CircleIconButton(
                        icon = VibeIcons.Message,
                        contentDescription = "Text ${person.name}",
                        onClick = { onText(phone.value) },
                        size = 44.dp,
                        iconSize = 18.dp,
                    )
                },
            ) {
                RowTitle(phone.value)
                RowSubtitle(phone.kind.ifBlank { "Mobile" })
            }
        }
        person.emails.forEach { email ->
            ListRow(
                height = 72.dp,
                onClick = { onEmail(email.value) },
                trailing = {
                    CircleIconButton(
                        icon = VibeIcons.Mail,
                        contentDescription = "Email ${person.name}",
                        onClick = { onEmail(email.value) },
                        size = 44.dp,
                        iconSize = 18.dp,
                    )
                },
            ) {
                RowTitle(email.value)
                RowSubtitle(email.kind.ifBlank { "Home" })
            }
        }
        person.addresses.forEach { addr ->
            ListRow(
                height = 72.dp,
                onClick = { onDirections(addr.value) },
                trailing = {
                    CircleIconButton(
                        icon = VibeIcons.MapPin,
                        contentDescription = "Directions to ${addr.value}",
                        onClick = { onDirections(addr.value) },
                        size = 44.dp,
                        iconSize = 18.dp,
                    )
                },
            ) {
                RowTitle(addr.value)
                RowSubtitle(addr.kind.ifBlank { "Home" })
            }
        }
        if (person.birthday.isNotBlank()) {
            ListRow(height = 72.dp) {
                RowTitle(person.birthday)
                RowSubtitle("Birthday")
            }
        }
        if (person.company.isNotBlank()) {
            ListRow(height = 72.dp) {
                RowTitle(person.company)
                RowSubtitle("Company")
            }
        }
        if (person.note.isNotBlank()) {
            ListRow(height = 72.dp) {
                RowTitle(person.note)
                RowSubtitle("Note")
            }
        }

        SectionLabel("More")
        ListRow(
            title = "Share contact",
            leading = { IconBadge(VibeIcons.Share) },
            onClick = onShareContact,
        )
        ListRow(
            title = "Add to emergency contacts",
            leading = { IconBadge(VibeIcons.Shield) },
            onClick = onAddEmergencyContact,
        )
        ListRow(
            title = "Call history",
            leading = { IconBadge(VibeIcons.Clock) },
            onClick = onCallHistory,
        )
        ListRow(
            title = "Block numbers",
            leading = { IconBadge(VibeIcons.Ban) },
            onClick = onBlockNumbers,
        )
        ListRow(
            title = "Delete contact",
            leading = { IconBadge(VibeIcons.Trash) },
            onClick = onDeleteContact,
        )
    }
}

// ---------------------------------------------------------------------------
// 3 & 4. PhoneEditContact & PhoneNewContact (mockups PhoneEditContact, PhoneNewContact)
// ---------------------------------------------------------------------------

/** Edit contact screen (mockup `PhoneEditContact`). */
@Composable
fun PhoneEditContactScreen(
    draft: PersonDraft,
    onCancel: () -> Unit,
    onSave: (PersonDraft) -> Unit,
    statusMessage: String? = null,
    onPictureClick: () -> Unit = {},
    onMoreFieldsClick: () -> Unit = {},
) {
    val editor = rememberContactEditorState(draft)
    ListScreen(
        header = {
            ScreenHeader(
                title = "Edit contact",
                nav = HeaderNav.close(onCancel, label = "Cancel"),
            ) {
                PillButton(
                    text = "Save",
                    onClick = { onSave(editor.toDraft()) },
                    filled = true,
                    bordered = false,
                )
            }
        },
    ) {
        PeopleContactFormBody(
            editor = editor,
            pictureLabel = "Change picture",
            dashedPhoto = false,
            statusMessage = statusMessage,
            onPictureClick = onPictureClick,
            onMoreFieldsClick = onMoreFieldsClick,
        )
    }
}

/** New contact screen (mockup `PhoneNewContact`). */
@Composable
fun PhoneNewContactScreen(
    draft: PersonDraft = PersonDraft.empty(),
    onCancel: () -> Unit,
    onSave: (PersonDraft) -> Unit,
    statusMessage: String? = null,
    onPictureClick: () -> Unit = {},
    onMoreFieldsClick: () -> Unit = {},
) {
    val editor = rememberContactEditorState(draft)
    ListScreen(
        header = {
            ScreenHeader(
                title = "New contact",
                nav = HeaderNav.close(onCancel, label = "Cancel"),
            ) {
                PillButton(
                    text = "Save",
                    onClick = { onSave(editor.toDraft()) },
                    filled = true,
                    bordered = false,
                )
            }
        },
    ) {
        PeopleContactFormBody(
            editor = editor,
            pictureLabel = "Add picture",
            dashedPhoto = true,
            statusMessage = statusMessage,
            onPictureClick = onPictureClick,
            onMoreFieldsClick = onMoreFieldsClick,
        )
    }
}

// ---------------------------------------------------------------------------
// 5. Mom (mockup Mom) — person messages & calls timeline + composer
// ---------------------------------------------------------------------------

private val DayStyle = vibeTextStyle(13.sp, FontWeight.Light, 16.sp, 0.4.sp)
private val CallTimeStyle = vibeTextStyle(13.sp, FontWeight.Light, 20.sp, tabularNumbers = true)
private val BubbleStyle = vibeTextStyle(16.sp, FontWeight.Light, 22.sp)
private val BubbleTimeStyle = vibeTextStyle(12.sp, FontWeight.Light, 16.sp, tabularNumbers = true)
private const val ComposerPlaceholderAlpha = VibeAlpha.Faint
private val BubbleMaxWidth = 272.dp
private val IncomingShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 6.dp)
private val OutgoingShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp)

private fun currentStamp12h(): String {
    val now = LocalTime.now()
    val hour = now.hour % 12
    return "${if (hour == 0) 12 else hour}:${now.minute.toString().padStart(2, '0')} " +
        if (now.hour < 12) "AM" else "PM"
}

/**
 * Contact timeline screen: messages and calls with one person plus bottom composer (mockup `Mom`).
 * Ported from handover `earlier/MomScreen.kt`, with exact CSS snapped border-box padding
 * (`cssBorderInset()`) on incoming bubbles and the composer pill.
 */
@Composable
fun MomScreen(
    personName: String,
    entries: List<PersonTimelineEntry>,
    onBack: () -> Unit,
    onOpenDetails: () -> Unit,
    onSendMessage: (String) -> Unit,
    onCall: () -> Unit,
    appendLocalOnSend: Boolean = false,
) {
    val draft = rememberTextFieldState()
    val sent = remember { mutableStateListOf<PersonTimelineEntry>() }
    val scroll = remember { ScrollState(Int.MAX_VALUE) }

    LaunchedEffect(entries.size, sent.size) {
        withFrameNanos { }
        scroll.scrollTo(scroll.maxValue)
    }

    fun send() {
        val text = draft.text.toString().trim()
        if (text.isEmpty()) return
        if (appendLocalOnSend) {
            sent += PersonTimelineEntry(TimelineEntryKind.OutgoingMessage, text, currentStamp12h())
        }
        onSendMessage(text)
        draft.clearText()
    }

    ListScreen(
        header = {
            MomHeader(
                personName = personName,
                onBack = onBack,
                onOpenDetails = onOpenDetails,
            )
        },
        bottomPadding = 132.dp,
        scrollState = scroll,
        overlay = {
            MomComposer(
                personName = personName,
                draft = draft,
                onSend = ::send,
                onCall = onCall,
            )
        },
    ) {
        val combined = entries + sent
        if (combined.isEmpty()) {
            VibeText(
                text = "No calls or messages yet.",
                style = VibeTheme.type.body,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 24.dp),
            )
        } else {
            combined.forEach { TimelineEntryView(it) }
        }
    }
}

@Composable
private fun MomHeader(
    personName: String,
    onBack: () -> Unit,
    onOpenDetails: () -> Unit,
) {
    val d = VibeTheme.dimens
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .blackHalo()
            .background(VibeTheme.colors.background)
            .height(d.headerHeight)
            .padding(start = d.pageMargin, end = d.pageMargin, top = d.headerTop, bottom = d.headerBottom),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(VibeIcons.ArrowLeft, "Back", onBack)
        Box(Modifier.weight(1f)) {
            VibeTextLine(
                text = personName,
                style = VibeTheme.type.titleLarge,
                modifier = Modifier
                    .vibeClickable(onOpenDetails)
                    .semantics { heading() },
            )
        }
        CircleIconButton(VibeIcons.Pen, "Edit contact details", onOpenDetails)
    }
}

@Composable
private fun TimelineEntryView(entry: PersonTimelineEntry) {
    when (entry.kind) {
        TimelineEntryKind.Day -> {
            VibeText(
                text = entry.text,
                style = DayStyle,
                alpha = VibeAlpha.Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp, bottom = 12.dp),
            )
        }
        TimelineEntryKind.Call -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .height(44.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBadge(VibeIcons.Phone, size = 32.dp, iconSize = 14.dp)
                VibeText(entry.text, VibeTheme.type.bodySmall)
                VibeText(entry.time, CallTimeStyle, alpha = VibeAlpha.Muted)
            }
        }
        TimelineEntryKind.IncomingMessage -> {
            val borderInset = cssBorderInset()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                VibeText(
                    text = entry.text,
                    style = BubbleStyle,
                    modifier = Modifier
                        .widthIn(max = BubbleMaxWidth)
                        .vibeOutline(IncomingShape)
                        .padding(horizontal = 16.dp + borderInset, vertical = 12.dp + borderInset),
                )
                Row(
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .clearAndSetSemantics {
                            contentDescription = if (entry.isNew) "${entry.time}, new" else entry.time
                        },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VibeText(entry.time, BubbleTimeStyle, alpha = VibeAlpha.Muted)
                    if (entry.isNew) AccentDot()
                }
            }
        }
        TimelineEntryKind.OutgoingMessage -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.End,
            ) {
                VibeText(
                    text = entry.text,
                    style = BubbleStyle,
                    color = VibeTheme.colors.onContent,
                    modifier = Modifier
                        .widthIn(max = BubbleMaxWidth)
                        .background(VibeTheme.colors.content, OutgoingShape)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
                VibeText(
                    entry.time,
                    BubbleTimeStyle,
                    alpha = VibeAlpha.Muted,
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun BoxScope.MomComposer(
    personName: String,
    draft: TextFieldState,
    onSend: () -> Unit,
    onCall: () -> Unit,
) {
    val colors = VibeTheme.colors
    val borderInset = cssBorderInset()
    val shape = RoundedCornerShape(30.dp)
    BottomFloating(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .blackHalo(shape)
                .background(colors.background, shape),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompositionLocalProvider(LocalFloatingOverlay provides false) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp)
                        .vibeOutline(shape)
                        .padding(start = 22.dp + borderInset, end = 4.5.dp + borderInset),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VibeTextField(
                        state = draft,
                        placeholder = "Message",
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        placeholderAlpha = ComposerPlaceholderAlpha,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        onKeyboardAction = { onSend() },
                        contentDescription = "Message $personName",
                    )
                    CircleIconButton(VibeIcons.ArrowUp, "Send", onSend, filled = true, iconSize = 20.dp)
                }
                CircleIconButton(VibeIcons.Phone, "Call $personName", onClick = onCall, size = 60.dp, iconSize = 22.dp)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 6. MomDetails (mockup MomDetails) — inline-editable quick contact details
// ---------------------------------------------------------------------------

private enum class QuickFieldAction(val icon: ImageVector, val verb: String, val aboutValue: Boolean = false) {
    Call(VibeIcons.Phone, "Call"),
    Email(VibeIcons.Mail, "Email"),
    Directions(VibeIcons.MapPin, "Directions to", aboutValue = true),
}

private data class QuickContactField(
    val key: String,
    val label: String,
    val initial: String,
    val keyboard: KeyboardType = KeyboardType.Text,
    val action: QuickFieldAction? = null,
)

private val QuickFieldLabelStyle = vibeTextStyle(13.sp, FontWeight.Light, 18.sp)
private const val QuickEmptyValueAlpha = 0.45f
private val QuickInputHeight = 30.dp

/**
 * Inline-editable quick contact details screen (mockup `MomDetails`).
 * Ported from handover `earlier/MomDetailsScreen.kt` with CSS `content-box` `77 dp` row height
 * (`76px + 1px border-bottom` in `MomDetails.dc.html:30,52`) so all 7 dividers align to `0 px`.
 */
@Composable
fun MomDetailsScreen(
    person: Person,
    onBack: () -> Unit,
    onCommitChanges: (
        name: String,
        mobile: String,
        work: String,
        email: String,
        address: String,
        birthday: String,
    ) -> Unit = { _, _, _, _, _, _ -> },
    onToggleFavorite: (Boolean) -> Unit = {},
    onCall: (String) -> Unit = {},
    onEmail: (String) -> Unit = {},
    onDirections: (String) -> Unit = {},
    onDelete: () -> Unit = {},
) {
    val mobileInitial = person.phones.firstOrNull { it.kind.equals("Mobile", ignoreCase = true) }?.value
        ?: person.phones.firstOrNull()?.value.orEmpty()
    val workInitial = person.phones.firstOrNull { it.kind.equals("Work", ignoreCase = true) }?.value
        ?: person.phones.getOrNull(1)?.value.orEmpty()
    val emailInitial = person.emails.firstOrNull()?.value.orEmpty()
    val addressInitial = person.addresses.firstOrNull()?.value.orEmpty()

    val fields = remember(person.id, person.name, mobileInitial, workInitial, emailInitial, addressInitial, person.birthday) {
        listOf(
            QuickContactField("name", "Name", person.name),
            QuickContactField("mobile", "Mobile", mobileInitial, KeyboardType.Phone, QuickFieldAction.Call),
            QuickContactField("work", "Work", workInitial, KeyboardType.Phone, QuickFieldAction.Call),
            QuickContactField("email", "Email", emailInitial, KeyboardType.Email, QuickFieldAction.Email),
            QuickContactField("address", "Address", addressInitial, action = QuickFieldAction.Directions),
            QuickContactField("birthday", "Birthday", person.birthday),
        )
    }

    val states = fields.map { rememberTextFieldState(it.initial) }
    var editing by rememberSaveable(person.id) { mutableStateOf<Int?>(null) }
    var favorite by rememberSaveable(person.id, person.starred) { mutableStateOf(person.starred) }
    val name = states[0].text.toString()

    fun commit() {
        onCommitChanges(
            states[0].text.toString(),
            states[1].text.toString(),
            states[2].text.toString(),
            states[3].text.toString(),
            states[4].text.toString(),
            states[5].text.toString(),
        )
    }

    ListScreen(
        header = { ScreenHeader(name.ifEmpty { "Contact" }, HeaderNav.back(onBack)) },
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            fields.forEachIndexed { index, field ->
                QuickFieldRow(
                    field = field,
                    state = states[index],
                    contactName = name,
                    editing = editing == index,
                    onEdit = { editing = index },
                    onDone = {
                        if (editing == index) {
                            editing = null
                            commit()
                        }
                    },
                    onAction = { value ->
                        when (field.action) {
                            QuickFieldAction.Call -> onCall(value)
                            QuickFieldAction.Email -> onEmail(value)
                            QuickFieldAction.Directions -> onDirections(value)
                            null -> Unit
                        }
                    },
                )
            }
            // CSS content-box: 76px height + 1px bottom border = 77dp (MomDetails.dc.html:52).
            SwitchRow(
                title = "Favorite",
                subtitle = if (favorite) "Shown in Favorites" else "Not in Favorites",
                height = 77.dp,
                checked = favorite,
                onCheckedChange = {
                    favorite = it
                    onToggleFavorite(it)
                },
            )
        }
        ListRow(
            modifier = Modifier.padding(top = 48.dp),
            height = 64.dp,
            onClick = onDelete,
            trailing = { IconBadge(VibeIcons.Trash) },
        ) {
            RowTitle(
                "Delete contact",
                style = vibeTextStyle(19.sp, FontWeight.Light, lineHeight = interNormalLineHeight(19.sp)),
            )
        }
    }
}

@Composable
private fun QuickFieldRow(
    field: QuickContactField,
    state: TextFieldState,
    contactName: String,
    editing: Boolean,
    onEdit: () -> Unit,
    onDone: () -> Unit,
    onAction: (String) -> Unit,
) {
    val value = state.text.toString()
    val action = field.action?.takeIf { value.isNotEmpty() && !editing }
    // CSS content-box: 76px height + 1px bottom border = 77dp (MomDetails.dc.html:30).
    ListRow(
        height = 77.dp,
        trailing = if (action != null) {
            {
                CircleIconButton(
                    icon = action.icon,
                    contentDescription = "${action.verb} ${if (action.aboutValue) value else contactName}",
                    onClick = { onAction(value) },
                    size = 44.dp,
                    iconSize = 18.dp,
                )
            }
        } else {
            null
        },
    ) {
        if (editing) {
            QuickFieldEditor(field, state, onDone)
        } else {
            QuickFieldReader(field, value, onEdit)
        }
    }
}

@Composable
private fun QuickFieldReader(field: QuickContactField, value: String, onEdit: () -> Unit) {
    val prompt = "Add " + field.label.lowercase()
    val editLabel = "Edit " + field.label.lowercase() + if (value.isNotEmpty()) ", $value" else ""
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .vibeClickable(onEdit)
            .clearAndSetSemantics { contentDescription = editLabel },
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        VibeText(field.label, QuickFieldLabelStyle, alpha = VibeAlpha.Muted)
        VibeTextLine(
            text = value.ifEmpty { prompt },
            style = VibeTheme.type.body,
            alpha = if (value.isNotEmpty()) 1f else QuickEmptyValueAlpha,
        )
    }
}

@Composable
private fun QuickFieldEditor(field: QuickContactField, state: TextFieldState, onDone: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        VibeText(field.label, QuickFieldLabelStyle, alpha = VibeAlpha.Muted)
        PeopleUnderlineInput(
            state = state,
            label = field.label,
            height = QuickInputHeight,
            placeholder = "Add " + field.label.lowercase(),
            keyboardType = field.keyboard,
            imeAction = ImeAction.Done,
            onImeAction = onDone,
            onEscape = onDone,
            onFocusLost = onDone,
            autoFocus = true,
        )
    }
}

// ---------------------------------------------------------------------------
// 7. Native People screens without mockups (styled in VibeOS v5)
// ---------------------------------------------------------------------------

/** Deleted contacts list (v5 look, no HTML mockup). */
@Composable
fun PeopleDeletedScreen(
    deletedPeople: List<Person>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit,
    onOpenDeletedPerson: (Person) -> Unit,
    onOpenErase: () -> Unit,
) {
    ListScreen(
        header = { ScreenHeader(title = "Deleted", nav = HeaderNav.back(onBack)) },
    ) {
        if (deletedPeople.isEmpty()) {
            VibeText(
                text = "No deleted people.",
                style = VibeTheme.type.body,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 24.dp),
            )
            return@ListScreen
        }
        deletedPeople.forEach { person ->
            ListRow(
                title = person.name,
                subtitle = PeopleFormatting.formatDeletedAt(
                    deletedAtMillis = person.deletedAtMillis ?: nowMillis,
                    nowMillis = nowMillis,
                    zone = zone,
                ),
                height = 76.dp,
                leading = { InitialBadge(personInitial(person.name)) },
                onClick = { onOpenDeletedPerson(person) },
            )
        }
        SectionLabel("Erase")
        ListRow(
            title = "Erase deleted people",
            subtitle = PeopleFormatting.formatEraseRowSubtitle(deletedPeople.size),
            height = 76.dp,
            leading = { IconBadge(VibeIcons.Trash) },
            onClick = onOpenErase,
        )
    }
}

/** Read-only deleted person page with Put back button (v5 look, no HTML mockup). */
@Composable
fun PeopleDeletedPersonScreen(
    person: Person,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit,
    onPutBack: () -> Unit,
) {
    ListScreen(
        header = {
            ScreenHeader(title = "", nav = HeaderNav.back(onBack)) {
                PillButton(text = "Put back", onClick = onPutBack, filled = true, bordered = false)
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InitialBadge(
                personInitial(person.name),
                size = 96.dp,
            )
            VibeText(person.name, vibeTextStyle(32.sp, FontWeight.ExtraLight, 40.sp))
            VibeText(
                text = PeopleFormatting.formatDeletedBanner(
                    deletedAtMillis = person.deletedAtMillis ?: nowMillis,
                    nowMillis = nowMillis,
                    zone = zone,
                ),
                style = VibeTheme.type.supporting,
                alpha = VibeAlpha.Muted,
                textAlign = TextAlign.Center,
            )
        }
        SectionLabel("Contact info", top = 12.dp)
        person.phones.forEach { phone ->
            ListRow(title = phone.value, subtitle = phone.kind.ifBlank { "Mobile" }, height = 72.dp)
        }
        person.emails.forEach { email ->
            ListRow(title = email.value, subtitle = email.kind.ifBlank { "Home" }, height = 72.dp)
        }
        person.addresses.forEach { addr ->
            ListRow(title = addr.value, subtitle = addr.kind.ifBlank { "Home" }, height = 72.dp)
        }
        if (person.birthday.isNotBlank()) {
            ListRow(title = person.birthday, subtitle = "Birthday", height = 72.dp)
        }
        if (person.company.isNotBlank()) {
            ListRow(title = person.company, subtitle = "Company", height = 72.dp)
        }
        if (person.note.isNotBlank()) {
            ListRow(title = person.note, subtitle = "Note", height = 72.dp)
        }
    }
}

/** Step-2 permanent erase confirmation (v5 look, no HTML mockup). */
@Composable
fun PeopleEraseScreen(
    deletedPeople: List<Person>,
    onBack: () -> Unit,
    onConfirmErase: () -> Unit,
) {
    ListScreen(
        header = { ScreenHeader(title = "Erase", nav = HeaderNav.back(onBack)) },
        bottomPadding = 120.dp,
        overlay = {
            BottomFloating(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillButton(text = "Cancel", onClick = onBack, filled = false)
                    PillButton(
                        text = PeopleFormatting.formatEraseButton(deletedPeople.size),
                        onClick = onConfirmErase,
                        filled = true,
                        bordered = false,
                    )
                }
            }
        },
    ) {
        VibeText(
            text = PeopleFormatting.formatEraseMessage(deletedPeople),
            style = VibeTheme.type.body,
            modifier = Modifier.padding(top = 12.dp),
        )
        Spacer(Modifier.height(12.dp))
        VibeText(
            text = "Back keeps them in Deleted.",
            style = VibeTheme.type.bodySmall,
            alpha = VibeAlpha.Muted,
        )
    }
}

/** Confirmation screen shown before importing contacts from a .vcf file (v5 look). */
@Composable
fun VCardImportConfirmContent(
    displayName: String,
    entryCount: Int,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    ListScreen(
        header = { ScreenHeader(title = "Import", nav = HeaderNav.close(onCancel, label = "Cancel")) },
        bottomPadding = 120.dp,
        overlay = {
            BottomFloating(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillButton(text = "Cancel", onClick = onCancel, filled = false)
                    PillButton(text = "Import", onClick = onConfirm, filled = true, bordered = false)
                }
            }
        },
    ) {
        VibeText(
            text = VCardAppleMapper.formatImportConfirmMessage(entryCount, displayName),
            style = VibeTheme.type.body,
            modifier = Modifier.padding(top = 12.dp),
        )
        Spacer(Modifier.height(12.dp))
        VibeText(
            text = "Imported people are added to this phone. Existing people are not changed.",
            style = VibeTheme.type.bodySmall,
            alpha = VibeAlpha.Muted,
        )
    }
}

/** Live progress screen for Open-with vCard import (v5 look). */
@Composable
fun VCardTransferProgressContent(
    title: String,
    displayName: String,
    detail: String,
    onCancel: () -> Unit,
    onContinueInBackground: () -> Unit,
) {
    ListScreen(
        header = { ScreenHeader(title = title, nav = HeaderNav.close(onContinueInBackground)) },
        bottomPadding = 120.dp,
        overlay = {
            BottomFloating(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillButton(text = "Cancel", onClick = onCancel, filled = false)
                    PillButton(text = "Close", onClick = onContinueInBackground, filled = true, bordered = false)
                }
            }
        },
    ) {
        VibeText(text = displayName, style = VibeTheme.type.body, modifier = Modifier.padding(top = 12.dp))
        Spacer(Modifier.height(8.dp))
        VibeText(text = detail, style = VibeTheme.type.bodySmall, alpha = VibeAlpha.Muted)
        Spacer(Modifier.height(12.dp))
        VibeText(
            text = "You can close this window; progress stays in your notifications.",
            style = VibeTheme.type.supporting,
            alpha = VibeAlpha.Muted,
        )
    }
}

/** Completion screen for Open-with vCard import (v5 look). */
@Composable
fun VCardImportResultContent(
    message: String,
    onClose: () -> Unit,
    onOpenPeople: () -> Unit,
) {
    ListScreen(
        header = { ScreenHeader(title = "Import", nav = HeaderNav.close(onClose)) },
        bottomPadding = 120.dp,
        overlay = {
            BottomFloating(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillButton(text = "Close", onClick = onClose, filled = false)
                    PillButton(text = "Open People", onClick = onOpenPeople, filled = true, bordered = false)
                }
            }
        },
    ) {
        VibeText(text = message, style = VibeTheme.type.body, modifier = Modifier.padding(top = 12.dp))
    }
}

/** Loading screen while scanning a .vcf file (v5 look). */
@Composable
fun VCardImportLoadingContent(onClose: () -> Unit) {
    ListScreen(
        header = { ScreenHeader(title = "Import", nav = HeaderNav.close(onClose)) },
    ) {
        VibeText(
            text = "Reading contact file\u2026",
            style = VibeTheme.type.body,
            alpha = VibeAlpha.Muted,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

/** Error or missing-permission screen for vCard import (v5 look). */
@Composable
fun VCardImportErrorContent(
    message: String,
    primaryAction: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    onClose: () -> Unit,
) {
    ListScreen(
        header = { ScreenHeader(title = "Import", nav = HeaderNav.close(onClose)) },
        bottomPadding = 120.dp,
        overlay = {
            BottomFloating(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillButton(text = "Close", onClick = onClose, filled = false)
                    if (primaryAction != null && onPrimaryAction != null) {
                        PillButton(
                            text = primaryAction,
                            onClick = onPrimaryAction,
                            filled = true,
                            bordered = false,
                        )
                    }
                }
            }
        },
    ) {
        VibeText(text = message, style = VibeTheme.type.body, modifier = Modifier.padding(top = 12.dp))
    }
}

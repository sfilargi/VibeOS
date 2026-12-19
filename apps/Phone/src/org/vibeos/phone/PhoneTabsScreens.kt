/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.dashedCircleOutline
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

private const val FavoritesGridColumns = 3
private val RecentsFilters = listOf("All" to false, "Missed" to true)

private const val VoicemailPlaybackStep = 0.25f
private const val VoicemailTickMillis = 250L
private const val TranscriptAlpha = 0.85f
private val RulerStart = 12.dp
private val RulerWidth = 292.dp
private const val RulerTicks = 16

private val recentsTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val recentsWeekdayFormatter = DateTimeFormatter.ofPattern("EEEE", Locale.US)
private val recentsMonthDayFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)

/** Phone › Favorites (mockup PhoneFavorites). */
@Composable
fun PhoneFavoritesScreen(
    favorites: List<PhoneContactSummary>,
    frequents: List<PhoneContactSummary>,
    onHome: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectTab: (PhoneTab) -> Unit,
    onOpenDialpad: () -> Unit,
    onOpenContact: (PhoneContactSummary) -> Unit,
    onAddFavorite: () -> Unit,
    onMessageContact: (PhoneContactSummary) -> Unit,
    onCallContact: (PhoneContactSummary) -> Unit,
    errorMessage: String? = null,
) {
    PhoneTabsScreen(
        currentTab = PhoneTab.FAVORITES,
        onHome = onHome,
        onOpenSearch = onOpenSearch,
        onOpenSettings = onOpenSettings,
        onSelectTab = onSelectTab,
        onOpenDialpad = onOpenDialpad,
    ) {
        SectionLabel("Favorites", top = 8.dp)
        FavoritesGrid(
            favorites = favorites,
            onOpenContact = onOpenContact,
            onAddFavorite = onAddFavorite,
        )
        if (!errorMessage.isNullOrBlank()) {
            // Same error line as the contact form (PhoneV5Parts.kt PhoneFormContactEditor).
            VibeText(
                text = errorMessage,
                style = vibeTextStyle(14.sp, lineHeight = 18.sp),
                color = VibeTheme.colors.accent,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
        if (frequents.isNotEmpty()) {
            SectionLabel("Frequents", top = 32.dp)
            frequents.forEach { contact ->
                ListRow(
                    title = contact.displayName,
                    subtitle = contact.primaryPhoneLabel,
                    height = 72.dp,
                    onClick = { onOpenContact(contact) },
                    leading = { InitialBadge(phoneInitial(contact.displayName)) },
                    trailing = {
                        CircleIconButton(
                            VibeIcons.Message,
                            "Message ${contact.displayName}",
                            { onMessageContact(contact) },
                            size = 44.dp,
                            iconSize = 18.dp,
                        )
                        CircleIconButton(
                            VibeIcons.Phone,
                            "Call ${contact.displayName}",
                            { onCallContact(contact) },
                            size = 44.dp,
                            iconSize = 18.dp,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun FavoritesGrid(
    favorites: List<PhoneContactSummary>,
    onOpenContact: (PhoneContactSummary) -> Unit,
    onAddFavorite: () -> Unit,
) {
    val totalTiles = favorites.size + 1
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        (0 until totalTiles).chunked(FavoritesGridColumns).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { idx ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                        val fav = favorites.getOrNull(idx)
                        if (fav != null) {
                            FavoriteTile(fav) { onOpenContact(fav) }
                        } else {
                            AddFavoriteTile(onAddFavorite)
                        }
                    }
                }
                repeat(FavoritesGridColumns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun FavoriteTile(contact: PhoneContactSummary, onClick: () -> Unit) {
    Column(
        modifier = Modifier.vibeClickable(onClick, label = contact.displayName),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        InitialBadge(phoneInitial(contact.displayName), size = 80.dp)
        VibeText(contact.displayName, VibeTheme.type.bodySmall)
    }
}

@Composable
private fun AddFavoriteTile(onClick: () -> Unit) {
    Column(
        modifier = Modifier.vibeClickable(onClick = onClick, label = "Add"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(80.dp).dashedCircleOutline(width = cssBorderInset()),
            contentAlignment = Alignment.Center,
        ) {
            VibeIcon(VibeIcons.Plus, 26.dp)
        }
        VibeText("Add", VibeTheme.type.bodySmall, alpha = VibeAlpha.Muted)
    }
}

/**
 * Phone › Recents (mockup PhoneRecents).
 * Single-tapping a row opens Call details and NEVER dials; the trailing phone button places a call.
 */
@Composable
fun PhoneRecentsScreen(
    dayGroups: List<RecentDayGroup>,
    deletedCallCount: Int = 0,
    onHome: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectTab: (PhoneTab) -> Unit,
    onOpenDialpad: () -> Unit,
    onOpenCallDetails: (CallEntry) -> Unit,
    onCallEntry: (CallEntry) -> Unit,
    onOpenDeleted: () -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
) {
    var missedOnly by rememberSaveable { mutableStateOf(false) }

    PhoneTabsScreen(
        currentTab = PhoneTab.RECENTS,
        onHome = onHome,
        onOpenSearch = onOpenSearch,
        onOpenSettings = onOpenSettings,
        onSelectTab = onSelectTab,
        onOpenDialpad = onOpenDialpad,
        pinned = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RecentsFilters.forEach { (label, missed) ->
                    val on = missedOnly == missed
                    PhonePillButton(
                        text = label,
                        onClick = { missedOnly = missed },
                        modifier = Modifier.semantics { selected = on },
                        filled = on,
                        bordered = true,
                        height = 40.dp,
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        textStyle = vibeTextStyle(15.sp, FontWeight.Light, lineHeight = interNormalLineHeight(15f)),
                    )
                }
            }
        },
        pinnedBottomGap = 8.dp,
        scrollState = scrollState,
    ) {
        val visibleGroups = dayGroups.mapNotNull { group ->
            val shown = group.items.filter { !missedOnly || it.primaryEntry.kind == CallKind.MISSED }
            if (shown.isEmpty()) null else group.copy(items = shown)
        }

        if (visibleGroups.isEmpty()) {
            VibeText(
                text = if (missedOnly) "No missed calls" else "No calls",
                style = vibeTextStyle(16.sp, FontWeight.Light, 22.sp),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 24.dp),
            )
        } else {
            visibleGroups.forEach { group ->
                SectionLabel(group.dayTitle, top = 20.dp, bottom = 4.dp)
                group.items.forEach { item ->
                    RecentCallV5Row(
                        item = item,
                        onOpenDetails = { onOpenCallDetails(item.primaryEntry) },
                        onCall = { onCallEntry(item.primaryEntry) },
                    )
                }
            }
        }

        if (deletedCallCount > 0) {
            SectionLabel("Deleted", top = 28.dp)
            ListRow(
                title = "Deleted calls",
                subtitle = PhoneFormatting.formatDeletedRowSubtitle(deletedCallCount),
                height = 72.dp,
                leading = { IconBadge(VibeIcons.Trash) },
                onClick = onOpenDeleted,
            )
        }
    }
}

@Composable
private fun RecentCallV5Row(
    item: RecentCallDisplayItem,
    onOpenDetails: () -> Unit,
    onCall: () -> Unit,
) {
    val label = item.nameWithCount + ", " + item.detailLine + if (item.isNew) ", new" else ""
    // PhoneRecents.dc.html row div omits box-sizing:border-box -> 72 content + 1 border = 73 dp.
    ListRow(
        modifier = Modifier.semantics { contentDescription = label },
        height = 72.dp + VibeTheme.dimens.divider,
        onClick = onOpenDetails,
        leading = { InitialBadge(phoneInitial(item.nameWithCount)) },
        trailing = {
            CircleIconButton(
                icon = VibeIcons.Phone,
                contentDescription = "Call ${item.callTargetName}",
                onClick = onCall,
                size = 44.dp,
                iconSize = 18.dp,
            )
        },
    ) {
        PhoneTitleWithDot(item.nameWithCount, item.isNew)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeIcon(
                callKindIcon(item.primaryEntry.kind),
                14.dp,
                tint = VibeTheme.colors.content.copy(alpha = VibeAlpha.Muted),
            )
            VibeTextLine(item.detailLine, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
        }
    }
}

/** Builds day-grouped v5 recent call items from real [CallEntry] records. */
fun buildRecentDayGroups(
    calls: List<CallEntry>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): List<RecentDayGroup> {
    if (calls.isEmpty()) return emptyList()
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val grouped = LinkedHashMap<String, MutableList<CallEntry>>()
    for (call in calls.sortedByDescending { it.timestampMillis }) {
        val callDate = Instant.ofEpochMilli(call.timestampMillis).atZone(zone).toLocalDate()
        val daysAgo = ChronoUnit.DAYS.between(callDate, today)
        val dayTitle = when {
            daysAgo <= 0L -> "Today"
            daysAgo == 1L -> "Yesterday"
            daysAgo in 2L..6L -> recentsWeekdayFormatter.format(callDate)
            else -> "Earlier"
        }
        grouped.getOrPut(dayTitle) { mutableListOf() }.add(call)
    }

    return grouped.map { (dayTitle, dayCalls) ->
        val items = mutableListOf<RecentCallDisplayItem>()
        var i = 0
        while (i < dayCalls.size) {
            val first = dayCalls[i]
            var count = 1
            var anyNew = first.isUnseenMissed
            while (
                i + count < dayCalls.size &&
                dayCalls[i + count].callerKey == first.callerKey &&
                dayCalls[i + count].kind == first.kind
            ) {
                if (dayCalls[i + count].isUnseenMissed) anyNew = true
                count++
            }
            val baseName = first.displayWho
            val displayName = if (count > 1) "$baseName ($count)" else baseName
            val timeStr = formatV5CallTime(first.timestampMillis, nowMillis, zone)
            val durStr = if (first.durationSeconds > 0L && first.kind != CallKind.MISSED) {
                PhoneFormatting.formatDuration(first.durationSeconds)
            } else {
                ""
            }
            val detail = listOf(callKindWord(first.kind), timeStr, durStr)
                .filter { it.isNotEmpty() }
                .joinToString(" \u00B7 ")
            items.add(
                RecentCallDisplayItem(
                    primaryEntry = first,
                    nameWithCount = displayName,
                    detailLine = detail,
                    callTargetName = baseName,
                    isNew = anyNew,
                ),
            )
            i += count
        }
        RecentDayGroup(dayTitle = dayTitle, items = items)
    }
}

internal fun callKindWord(kind: CallKind): String = when (kind) {
    CallKind.MISSED -> "Missed"
    CallKind.OUTGOING -> "Outgoing"
    CallKind.INCOMING -> "Incoming"
    CallKind.DECLINED -> "Declined"
    CallKind.VOICEMAIL -> "Voicemail"
    CallKind.ANSWERED_EXTERNALLY -> "Answered elsewhere"
}

internal fun callKindIcon(kind: CallKind): ImageVector = when (kind) {
    CallKind.MISSED, CallKind.DECLINED -> VibeIcons.PhoneMissed
    CallKind.OUTGOING -> VibeIcons.PhoneOutgoing
    CallKind.INCOMING, CallKind.VOICEMAIL, CallKind.ANSWERED_EXTERNALLY -> VibeIcons.PhoneIncoming
}

internal fun formatV5CallTime(timestampMillis: Long, nowMillis: Long, zone: ZoneId): String {
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val zdt = Instant.ofEpochMilli(timestampMillis).atZone(zone)
    val daysAgo = ChronoUnit.DAYS.between(zdt.toLocalDate(), today)
    return if (daysAgo <= 6L) {
        recentsTimeFormatter.format(zdt)
    } else {
        recentsMonthDayFormatter.format(zdt)
    }
}

/** Phone › Contacts (mockup PhoneContacts). */
@Composable
fun PhoneContactsScreen(
    contacts: List<PhoneContactSummary>,
    displayOptions: PhoneDisplayOptions,
    onHome: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectTab: (PhoneTab) -> Unit,
    onOpenDialpad: () -> Unit,
    onCreateContact: () -> Unit,
    onOpenContact: (PhoneContactSummary) -> Unit,
) {
    val sorted = contacts.sortedBy { it.sortKey(displayOptions.sortBy).lowercase(Locale.ROOT) }
    val grouped = sorted.groupBy { contact ->
        val key = contact.sortKey(displayOptions.sortBy)
        val first = key.firstOrNull()?.uppercaseChar()
        if (first != null && first.isLetter()) first.toString() else "#"
    }

    PhoneTabsScreen(
        currentTab = PhoneTab.CONTACTS,
        onHome = onHome,
        onOpenSearch = onOpenSearch,
        onOpenSettings = onOpenSettings,
        onSelectTab = onSelectTab,
        onOpenDialpad = onOpenDialpad,
    ) {
        ListRow(
            title = "Create new contact",
            height = 72.dp,
            leading = { IconBadge(VibeIcons.UserPlus) },
            onClick = onCreateContact,
        )
        if (grouped.isEmpty()) {
            VibeText(
                text = "No contacts",
                style = vibeTextStyle(16.sp, FontWeight.Light, 22.sp),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 24.dp),
            )
        } else {
            grouped.forEach { (letter, groupContacts) ->
                SectionLabel(letter, top = 20.dp)
                groupContacts.forEach { contact ->
                    val name = contact.formattedName(displayOptions.nameFormat)
                    val label = contact.primaryPhoneLabel
                    ListRow(
                        title = name,
                        subtitle = label,
                        height = 72.dp,
                        modifier = Modifier.semantics {
                            contentDescription = "$name, ${label.lowercase(Locale.ROOT)}"
                        },
                        leading = { InitialBadge(phoneInitial(name)) },
                        onClick = { onOpenContact(contact) },
                    )
                }
            }
        }
    }
}

/** Phone › Voicemail (mockup PhoneVoicemail). */
@Composable
fun PhoneVoicemailScreen(
    voicemails: List<VoicemailEntry>,
    onHome: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectTab: (PhoneTab) -> Unit,
    onOpenDialpad: () -> Unit,
    onCallBack: (VoicemailEntry) -> Unit,
    onMessage: (VoicemailEntry) -> Unit,
    onDeleteVoicemail: (VoicemailEntry) -> Unit,
    onTogglePlayback: (VoicemailEntry, Boolean) -> Unit = { _, _ -> },
) {
    var selectedId by rememberSaveable(voicemails.firstOrNull()?.id) {
        mutableStateOf(voicemails.firstOrNull()?.id)
    }
    var playing by rememberSaveable { mutableStateOf(false) }
    var position by rememberSaveable { mutableFloatStateOf(0f) }
    var speaker by rememberSaveable { mutableStateOf(false) }

    val open = voicemails.firstOrNull { it.id == selectedId } ?: voicemails.firstOrNull()
    val openLength = (open?.durationSeconds ?: 32).coerceAtLeast(1).toFloat()

    LaunchedEffect(playing, open?.id) {
        while (playing && open != null) {
            delay(VoicemailTickMillis)
            val next = min(openLength, position + VoicemailPlaybackStep)
            position = next
            if (next >= openLength) {
                playing = false
                onTogglePlayback(open, false)
            }
        }
    }

    PhoneTabsScreen(
        currentTab = PhoneTab.VOICEMAIL,
        onHome = onHome,
        onOpenSearch = onOpenSearch,
        onOpenSettings = onOpenSettings,
        onSelectTab = onSelectTab,
        onOpenDialpad = onOpenDialpad,
    ) {
        if (open == null) {
            VibeText(
                text = "No voicemails",
                style = vibeTextStyle(16.sp, FontWeight.Light, 22.sp),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 24.dp),
            )
            VibeText(
                text = "Voicemails are transcribed on this phone.",
                style = vibeTextStyle(13.sp, FontWeight.Light, 18.sp),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 24.dp),
            )
        } else {
            // Open voicemail card: CSS content-box 1px bottom border adds 1 dp below controls.
            Column(
                Modifier
                    .fillMaxWidth()
                    .bottomDivider()
                    .padding(bottom = VibeTheme.dimens.divider),
            ) {
                ListRow(
                    height = 72.dp,
                    divider = false,
                    leading = { InitialBadge(phoneInitial(open.displayName)) },
                ) {
                    PhoneTitleWithDot(open.displayName, dot = open.isNew, dotLabel = "new")
                    RowSubtitle(open.detailLine)
                }
                if (!open.transcription.isNullOrBlank()) {
                    VibeText(
                        text = open.transcription,
                        style = vibeTextStyle(16.sp, FontWeight.Light, 24.sp),
                        alpha = TranscriptAlpha,
                    )
                }
                VoicemailPlaybackRuler(
                    position = position,
                    lengthSeconds = openLength,
                    onSeek = { position = it },
                    modifier = Modifier.padding(top = 8.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(VibeTheme.dimens.gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircleIconButton(
                        icon = if (playing) VibeIcons.Pause else VibeIcons.Play,
                        contentDescription = if (playing) "Pause" else "Play",
                        onClick = {
                            if (playing) {
                                playing = false
                                onTogglePlayback(open, false)
                            } else {
                                if (position >= openLength) position = 0f
                                playing = true
                                onTogglePlayback(open, true)
                            }
                        },
                        size = 56.dp,
                        iconSize = 22.dp,
                        filled = true,
                    )
                    CircleButton(
                        onClick = { speaker = !speaker },
                        contentDescription = "Speaker",
                        modifier = Modifier.semantics { toggleableState = ToggleableState(speaker) },
                    ) {
                        VibeIcon(VibeIcons.Volume, 20.dp)
                        if (speaker) {
                            AccentDot(
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 5.dp + cssBorderInset()),
                                size = 6.dp,
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    CircleIconButton(VibeIcons.Phone, "Call back ${open.displayName}", { onCallBack(open) })
                    CircleIconButton(VibeIcons.Message, "Message ${open.displayName}", { onMessage(open) })
                    CircleIconButton(VibeIcons.Trash, "Delete voicemail", { onDeleteVoicemail(open) })
                }
            }

            voicemails.filter { it.id != open.id }.forEach { v ->
                ListRow(
                    height = 72.dp,
                    onClick = {
                        selectedId = v.id
                        position = 0f
                        playing = false
                    },
                    leading = { InitialBadge(phoneInitial(v.displayName)) },
                    trailing = {
                        CircleIconButton(
                            VibeIcons.Play,
                            "Play voicemail from ${v.displayName}",
                            {
                                selectedId = v.id
                                position = 0f
                                playing = true
                                onTogglePlayback(v, true)
                            },
                            size = 44.dp,
                            iconSize = 18.dp,
                        )
                    },
                ) {
                    PhoneTitleWithDot(v.displayName, dot = v.isNew, dotLabel = "new")
                    RowSubtitle(v.detailLine)
                }
            }

            VibeText(
                text = "Voicemails are transcribed on this phone.",
                style = vibeTextStyle(13.sp, FontWeight.Light, 18.sp),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
    }
}

@Composable
private fun VoicemailPlaybackRuler(
    position: Float,
    lengthSeconds: Float,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VibeTheme.colors
    val seek by rememberUpdatedState(onSeek)
    val safeLen = lengthSeconds.coerceAtLeast(1f)
    fun xAt(seconds: Float): Dp = RulerStart + RulerWidth * (seconds / safeLen)
    fun secondsAt(px: Float, density: Float): Float {
        val raw = (px / density - RulerStart.value) / RulerWidth.value * safeLen
        return ((raw / VoicemailPlaybackStep).roundToInt() * VoicemailPlaybackStep).coerceIn(0f, safeLen)
    }
    val x = xAt(position.coerceIn(0f, safeLen))
    val elapsed = position.toInt()
    val total = safeLen.roundToInt()
    val labels = List(5) { idx -> (total * idx) / 4 }

    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .semantics {
                contentDescription = "Playback position"
                stateDescription = formatMinSec(elapsed) + " of " + formatMinSec(total)
                progressBarRangeInfo = ProgressBarRangeInfo(position, 0f..safeLen)
                setProgress { target ->
                    seek(target.coerceIn(0f, safeLen))
                    true
                }
            }
            .pointerInput(safeLen) {
                detectTapGestures { seek(secondsAt(it.x, density)) }
            }
            .pointerInput(safeLen) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    seek(secondsAt(change.position.x, density))
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawRoundRect(
                color = colors.content.copy(alpha = VibeAlpha.Tint),
                topLeft = Offset(11.dp.toPx(), 28.dp.toPx()),
                size = Size((x - 11.dp).toPx().coerceAtLeast(0f), 26.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
            for (i in 0..RulerTicks) {
                val h = when {
                    i % 4 == 0 -> 20.dp
                    i % 2 == 0 -> 13.dp
                    else -> 7.dp
                }
                drawRect(
                    color = colors.content,
                    topLeft = Offset(xAt(i * safeLen / RulerTicks).toPx().roundToInt().toFloat(), (52.dp - h).toPx()),
                    size = Size(1.dp.toPx(), h.toPx()),
                )
            }
        }
        labels.forEach { s ->
            VibeText(
                text = formatMinSec(s),
                style = VibeTheme.type.scale,
                alpha = VibeAlpha.Soft,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .offset(x = xAt(s.toFloat()) - 16.dp, y = 2.dp)
                    .width(32.dp),
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            drawRoundRect(
                color = colors.accent,
                topLeft = Offset((x - 8.dp).toPx(), 52.dp.toPx()),
                size = Size(16.dp.toPx(), 5.dp.toPx()),
                cornerRadius = CornerRadius(2.5.dp.toPx()),
            )
            drawRoundRect(
                color = colors.accent,
                topLeft = Offset((x - 1.dp).toPx(), 22.dp.toPx()),
                size = Size(2.dp.toPx(), 33.dp.toPx()),
                cornerRadius = CornerRadius(1.dp.toPx()),
            )
        }
    }
}

private fun formatMinSec(seconds: Int): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

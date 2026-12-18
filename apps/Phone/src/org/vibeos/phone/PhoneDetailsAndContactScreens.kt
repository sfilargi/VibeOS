/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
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
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import java.time.ZoneId

/** One rendered history entry on PhoneCallDetails. */
data class CallDetailsHistoryItem(
    val icon: ImageVector,
    val title: String,
    val detail: String,
    val isNew: Boolean = false,
)

/** Phone › Call details (mockup PhoneCallDetails). */
@Composable
fun PhoneCallDetailsScreen(
    callerName: String,
    callerSubtitle: String,
    historyItems: List<CallDetailsHistoryItem>,
    onBack: () -> Unit,
    onMoreOptions: () -> Unit,
    onCall: () -> Unit,
    onMessage: () -> Unit,
    onVideo: () -> Unit,
    onOpenContact: () -> Unit,
    onCopyNumber: () -> Unit,
    onEditBeforeCall: () -> Unit,
    onBlockNumber: () -> Unit,
    onDeleteCallHistory: () -> Unit,
    statusMessage: String? = null,
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Call details", nav = HeaderNav.back(onBack)) {
                CircleIconButton(VibeIcons.MoreVertical, "More options", onClick = onMoreOptions)
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            InitialBadge(phoneInitial(callerName), size = 96.dp)
            VibeText(callerName, vibeTextStyle(32.sp, FontWeight.ExtraLight, 40.sp))
            VibeText(
                callerSubtitle,
                vibeTextStyle(15.sp, lineHeight = interNormalLineHeight(15f)),
                alpha = VibeAlpha.Muted,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(bottom = 16.dp + VibeTheme.dimens.divider),
            horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
        ) {
            PhoneFormActionItem(VibeIcons.Phone, "Call", onCall)
            PhoneFormActionItem(VibeIcons.Message, "Message", onMessage)
            PhoneFormActionItem(VibeIcons.Video, "Video", onVideo)
            PhoneFormActionItem(VibeIcons.UserPlus, "Contact", onOpenContact)
        }

        if (!statusMessage.isNullOrBlank()) {
            VibeText(
                text = statusMessage,
                style = vibeTextStyle(14.sp, lineHeight = 18.sp),
                color = VibeTheme.colors.accent,
                modifier = Modifier.padding(top = 12.dp),
            )
        }

        SectionLabel("History", top = 20.dp)
        historyItems.forEach { entry ->
            ListRow(height = 64.dp, leading = { PhoneFormIconSlot(entry.icon) }) {
                Row(
                    modifier = if (entry.isNew) {
                        Modifier.clearAndSetSemantics { contentDescription = "${entry.title}, new" }
                    } else {
                        Modifier
                    },
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RowTitle(entry.title, Modifier.weight(1f, fill = false))
                    if (entry.isNew) AccentDot()
                }
                RowSubtitle(entry.detail)
            }
        }

        SectionLabel("Number")
        ListRow(
            title = "Copy number",
            leading = { IconBadge(VibeIcons.Copy) },
            onClick = onCopyNumber,
        )
        ListRow(
            title = "Edit number before call",
            leading = { IconBadge(VibeIcons.Pen) },
            onClick = onEditBeforeCall,
        )
        ListRow(
            title = "Block or report spam",
            leading = { IconBadge(VibeIcons.Ban) },
            onClick = onBlockNumber,
        )
        ListRow(
            title = "Delete call history",
            leading = { IconBadge(VibeIcons.Trash) },
            onClick = onDeleteCallHistory,
        )
    }
}

/** Builds [CallDetailsHistoryItem] rows from real [CallEntry] history for one caller. */
fun buildCallDetailsHistory(
    calls: List<CallEntry>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): List<CallDetailsHistoryItem> = calls.map { entry ->
    val title = when (entry.kind) {
        CallKind.MISSED -> "Missed call"
        CallKind.OUTGOING -> "Outgoing"
        CallKind.INCOMING -> "Incoming"
        CallKind.DECLINED -> "Declined"
        CallKind.VOICEMAIL -> "Voicemail"
        CallKind.ANSWERED_EXTERNALLY -> "Answered elsewhere"
    }
    val whenStr = AndroidPhoneAuxRepository.formatVoicemailWhen(entry.timestampMillis, nowMillis, zone)
    val durStr = if (entry.durationSeconds > 0L && entry.kind != CallKind.MISSED) {
        PhoneFormatting.formatDuration(entry.durationSeconds)
    } else {
        ""
    }
    val detail = listOf(whenStr, durStr).filter { it.isNotEmpty() }.joinToString(" \u00B7 ")
    CallDetailsHistoryItem(
        icon = callKindIcon(entry.kind),
        title = title,
        detail = detail,
        isNew = entry.isUnseenMissed,
    )
}

/** Phone › Contact details (mockup PhoneContactDetails). */
@Composable
fun PhoneContactDetailsScreen(
    contact: PhoneContactDetail,
    onBack: () -> Unit,
    onToggleFavorite: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onMoreOptions: () -> Unit,
    onCall: (String) -> Unit,
    onMessage: (String) -> Unit,
    onVideo: (String) -> Unit,
    onEmail: (String) -> Unit,
    onDirections: (String) -> Unit,
    onShareContact: () -> Unit,
    onAddEmergencyContact: () -> Unit,
    onCallHistory: () -> Unit,
    onBlockNumbers: () -> Unit,
    onDeleteContact: () -> Unit,
    statusMessage: String? = null,
) {
    val name = contact.resolvedName
    val primaryPhone = contact.phones.firstOrNull()?.value.orEmpty()
    val primaryEmail = contact.emails.firstOrNull()?.value.orEmpty()

    ListScreen(
        header = {
            ScreenHeader(title = "", nav = HeaderNav.back(onBack)) {
                CircleButton(
                    onClick = null,
                    contentDescription = "Favorite",
                    modifier = Modifier.toggleable(
                        value = contact.starred,
                        role = Role.Button,
                        onValueChange = onToggleFavorite,
                    ),
                ) {
                    VibeIcon(if (contact.starred) VibeIcons.StarFilled else VibeIcons.Star, 20.dp)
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
                phoneInitial(name),
                size = 112.dp,
                style = vibeTextStyle(44.sp, FontWeight.ExtraLight, 1.em),
            )
            VibeText(name, vibeTextStyle(38.sp, FontWeight.ExtraLight, 46.sp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(bottom = 20.dp + VibeTheme.dimens.divider),
            horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
        ) {
            PhoneFormActionItem(VibeIcons.Phone, "Call") { onCall(primaryPhone) }
            PhoneFormActionItem(VibeIcons.Message, "Text") { onMessage(primaryPhone) }
            PhoneFormActionItem(VibeIcons.Video, "Video") { onVideo(primaryPhone) }
            PhoneFormActionItem(VibeIcons.Mail, "Email") { onEmail(primaryEmail) }
        }

        if (!statusMessage.isNullOrBlank()) {
            VibeText(
                text = statusMessage,
                style = vibeTextStyle(14.sp, lineHeight = 18.sp),
                color = VibeTheme.colors.accent,
                modifier = Modifier.padding(top = 12.dp),
            )
        }

        SectionLabel("Contact info", top = 20.dp)
        contact.phones.forEach { phone ->
            ListRow(
                height = 72.dp,
                onClick = { onCall(phone.value) },
                trailing = {
                    CircleIconButton(
                        icon = VibeIcons.Video,
                        contentDescription = "Video call $name",
                        onClick = { onVideo(phone.value) },
                        size = 44.dp,
                        iconSize = 18.dp,
                    )
                    CircleIconButton(
                        icon = VibeIcons.Message,
                        contentDescription = "Text $name",
                        onClick = { onMessage(phone.value) },
                        size = 44.dp,
                        iconSize = 18.dp,
                    )
                },
            ) {
                RowTitle(phone.value)
                RowSubtitle(phone.label)
            }
        }
        contact.emails.forEach { email ->
            ListRow(
                height = 72.dp,
                onClick = { onEmail(email.value) },
                trailing = {
                    CircleIconButton(
                        icon = VibeIcons.Mail,
                        contentDescription = "Email $name",
                        onClick = { onEmail(email.value) },
                        size = 44.dp,
                        iconSize = 18.dp,
                    )
                },
            ) {
                RowTitle(email.value)
                RowSubtitle(email.label)
            }
        }
        contact.addresses.forEach { addr ->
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
                RowSubtitle(addr.label)
            }
        }
        if (contact.birthday.isNotBlank()) {
            ListRow(height = 72.dp) {
                RowTitle(contact.birthday)
                RowSubtitle("Birthday")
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

/** Phone › Edit contact (mockup PhoneEditContact). */
@Composable
fun PhoneEditContactScreen(
    initial: ContactFormDraft,
    onCancel: () -> Unit,
    onSave: (ContactFormDraft) -> Unit,
    errorMessage: String? = null,
) {
    val values = rememberPhoneFormContact(
        mapOf(
            "first" to initial.firstName,
            "last" to initial.lastName,
            "company" to initial.company,
            "phone" to initial.phone,
            "email" to initial.email,
            "address" to initial.address,
            "birthday" to initial.birthday,
            "notes" to initial.notes,
        ),
    )

    ListScreen(
        header = {
            ScreenHeader(
                title = "Edit contact",
                nav = HeaderNav.close(onCancel, label = "Cancel"),
            ) {
                PhonePillButton(
                    text = "Save",
                    onClick = {
                        onSave(
                            initial.copy(
                                firstName = values[0].text.toString(),
                                lastName = values[1].text.toString(),
                                company = values[2].text.toString(),
                                phone = values[3].text.toString(),
                                email = values[4].text.toString(),
                                address = values[5].text.toString(),
                                birthday = values[6].text.toString(),
                                notes = values[7].text.toString(),
                            ),
                        )
                    },
                    filled = true,
                    bordered = false,
                )
            }
        },
    ) {
        PhoneFormContactEditor(
            values = values,
            pictureLabel = "Change picture",
            dashedPhoto = false,
            errorMessage = errorMessage,
        )
    }
}

/** Phone › New contact (mockup PhoneNewContact). */
@Composable
fun PhoneNewContactScreen(
    initialPhone: String = "",
    onCancel: () -> Unit,
    onSave: (ContactFormDraft) -> Unit,
    errorMessage: String? = null,
) {
    val values = rememberPhoneFormContact(
        if (initialPhone.isNotBlank()) mapOf("phone" to initialPhone) else emptyMap(),
    )

    ListScreen(
        header = {
            ScreenHeader(
                title = "New contact",
                nav = HeaderNav.close(onCancel, label = "Cancel"),
            ) {
                PhonePillButton(
                    text = "Save",
                    onClick = {
                        onSave(
                            ContactFormDraft(
                                firstName = values[0].text.toString(),
                                lastName = values[1].text.toString(),
                                company = values[2].text.toString(),
                                phone = values[3].text.toString(),
                                email = values[4].text.toString(),
                                address = values[5].text.toString(),
                                birthday = values[6].text.toString(),
                                notes = values[7].text.toString(),
                            ),
                        )
                    },
                    filled = true,
                    bordered = false,
                )
            }
        },
    ) {
        PhoneFormContactEditor(
            values = values,
            pictureLabel = "Add picture",
            dashedPhoto = true,
            errorMessage = errorMessage,
        )
    }
}

/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.systemui.notifications

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.LocalFloatingOverlay
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.floatingSurface
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import com.vibeos.ui.theme.vibeTopExtraInsets
import org.vibeos.systemui.controls.PanelTextAlpha
import org.vibeos.systemui.controls.VibePanelMedia
import org.vibeos.systemui.controls.VibePanelStatus
import org.vibeos.systemui.controls.snappedOutlineInset

/** Semantics test tags for VibeOS v5 Notifications Shade chrome and cards. */
object VibeNotificationsShadeTags {
    const val HEADER = "vibe_notifications_shade_header"
    const val FOOTER = "vibe_notifications_shade_footer"
    const val MANAGE_BUTTON = "vibe_notifications_manage"
    const val CLEAR_ALL_BUTTON = "vibe_notifications_clear_all"
    const val EMPTY_STATE = "vibe_notifications_empty"
    const val MEDIA_CARD = "vibe_notifications_media_card"
}

/**
 * Top floating opaque haloed header of the Dual Shade Notifications overlay.
 *
 * Mounted above AOSP's `SharedNotificationContainer` (`NotificationStackScrollLayout`) so real
 * notification cards scroll smoothly beneath the opaque black surface and its 20/14 black halo.
 */
@Composable
fun VibeNotificationsShadeHeader(
    timeText: String,
    dateText: String,
    batteryPercent: Int,
    wifiConnected: Boolean,
    onClockClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    VibeTheme {
        val margin = VibeTheme.dimens.pageMargin
        val topOffset = VibeTheme.dimens.headerTop
        val headerHeight = VibeNotificationsStyle.FLOATING_HEADER_HEIGHT_DP.dp

        Box(
            modifier = modifier
                .fillMaxWidth()
                .semantics { testTag = VibeNotificationsShadeTags.HEADER }
                .floatingSurface()
                .windowInsetsPadding(vibeTopExtraInsets())
                .height(headerHeight),
        ) {
            CompositionLocalProvider(LocalFloatingOverlay provides false) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = topOffset, start = margin, end = margin),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column(
                            modifier = Modifier.vibeClickable(onClockClick, label = "Open Clock"),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            VibeText(
                                text = timeText,
                                style = vibeTextStyle(
                                    52.sp,
                                    FontWeight.ExtraLight,
                                    1.em,
                                    tabularNumbers = true,
                                ),
                            )
                            VibeText(
                                text = dateText,
                                style = vibeTextStyle(15.sp),
                                alpha = VibeAlpha.Quiet,
                            )
                        }
                        VibePanelStatus(
                            batteryPercent = batteryPercent,
                            wifiConnected = wifiConnected,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Bottom floating opaque haloed `"Manage"` and `"Clear all"` pills for the Dual Shade
 * Notifications overlay (`PanelShade.dc.html`).
 *
 * Mounted above `SharedNotificationContainer` so scrolling cards pass beneath the opaque pills
 * with zero bleed-through and clicks always land on the buttons.
 */
@Composable
fun VibeNotificationsShadeFooter(
    hasClearableNotifications: Boolean,
    onManage: () -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    VibeTheme {
        Box(modifier = modifier.fillMaxWidth()) {
            BottomFloating(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { testTag = VibeNotificationsShadeTags.FOOTER },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillButton(
                        text = "Manage",
                        onClick = onManage,
                        modifier = Modifier.semantics { testTag = VibeNotificationsShadeTags.MANAGE_BUTTON },
                    )
                    if (hasClearableNotifications) {
                        PillButton(
                            text = "Clear all",
                            onClick = onClearAll,
                            filled = true,
                            modifier = Modifier.semantics { testTag = VibeNotificationsShadeTags.CLEAR_ALL_BUTTON },
                        )
                    }
                }
            }
        }
    }
}

/** Empty state shown inside the Dual Shade Notifications overlay when no notifications exist. */
@Composable
fun VibeNotificationsEmptyShade(modifier: Modifier = Modifier) {
    VibeTheme {
        VibeText(
            text = "No notifications",
            style = vibeTextStyle(16.sp, lineHeight = 1.45.em),
            alpha = VibeAlpha.Muted,
            modifier = modifier
                .padding(horizontal = VibeTheme.dimens.pageMargin, vertical = 40.dp)
                .semantics { testTag = VibeNotificationsShadeTags.EMPTY_STATE },
        )
    }
}

// ---------------------------------------------------------------------------
// Structured v5 notification card models & showcase screen (for Robolectric
// visual verification of standard, grouped, conversation, and media cards).
// ---------------------------------------------------------------------------

/** A message line inside a MessagingStyle conversation notification card. */
@Immutable
data class VibeConversationMessage(
    val sender: String,
    val text: String,
)

/** A child notification inside a grouped notification card. */
@Immutable
data class VibeGroupedChild(
    val title: String,
    val body: String,
    val time: String,
)

/** Notification card variants rendered in [VibeThemedNotificationShadePreview]. */
sealed interface VibeShadeNotificationItem {
    val id: String

    @Immutable
    data class Standard(
        override val id: String,
        val icon: ImageVector,
        val source: String,
        val fresh: Boolean,
        val title: String,
        val body: String,
        val actions: List<String> = emptyList(),
        val snoozeable: Boolean = false,
    ) : VibeShadeNotificationItem

    @Immutable
    data class Group(
        override val id: String,
        val icon: ImageVector,
        val appName: String,
        val time: String,
        val fresh: Boolean,
        val children: List<VibeGroupedChild>,
        val expanded: Boolean = true,
    ) : VibeShadeNotificationItem

    @Immutable
    data class Conversation(
        override val id: String,
        val icon: ImageVector,
        val appName: String,
        val time: String,
        val fresh: Boolean,
        val senderInitial: String,
        val conversationTitle: String,
        val messages: List<VibeConversationMessage>,
        val actions: List<String> = listOf("Reply", "Mark as read"),
    ) : VibeShadeNotificationItem
}

/**
 * Full VibeOS v5 themed Notifications Shade composition used to verify the visual design
 * (header, media card, grouped notifications, conversation notification with inline reply
 * actions, standard cards, and floating opaque haloed Manage / Clear all pills) in host
 * Robolectric Native Graphics tests.
 *
 * On device, the notification cards themselves are rendered by AOSP's real
 * `NotificationStackScrollLayout` styled identically with [VibeNotificationsStyle] while
 * [VibeNotificationsShadeHeader] and [VibeNotificationsShadeFooter] float above it.
 */
@Composable
fun VibeThemedNotificationShade(
    timeText: String,
    dateText: String,
    batteryPercent: Int,
    wifiConnected: Boolean,
    items: List<VibeShadeNotificationItem>,
    media: VibePanelMedia? = null,
    onClockClick: () -> Unit = {},
    onToggleMediaPlay: () -> Unit = {},
    onManage: () -> Unit = {},
    onClearAll: () -> Unit = {},
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
) {
    val margin = VibeTheme.dimens.pageMargin

    VibeTheme {
        VibeScreen(modifier = modifier) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = margin)
                    .verticalScroll(scrollState)
                    .padding(
                        top = VibeNotificationsStyle.STACK_TOP_PADDING_DP.dp,
                        bottom = VibeNotificationsStyle.STACK_BOTTOM_PADDING_DP.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(VibeNotificationsStyle.CARD_GAP_DP.dp),
            ) {
                if (media != null) {
                    VibeShadeMediaCard(
                        media = media,
                        onTogglePlay = onToggleMediaPlay,
                    )
                }
                if (items.isEmpty() && media == null) {
                    VibeNotificationsEmptyShade()
                } else {
                    if (items.isNotEmpty()) {
                        SectionLabel("Notifications", top = 0.dp, bottom = 0.dp)
                    }
                    items.forEach { item ->
                        when (item) {
                            is VibeShadeNotificationItem.Standard -> VibeStandardCard(item)
                            is VibeShadeNotificationItem.Group -> VibeGroupCard(item)
                            is VibeShadeNotificationItem.Conversation -> VibeConversationCard(item)
                        }
                    }
                }
            }

            VibeNotificationsShadeHeader(
                timeText = timeText,
                dateText = dateText,
                batteryPercent = batteryPercent,
                wifiConnected = wifiConnected,
                onClockClick = onClockClick,
                modifier = Modifier.align(Alignment.TopStart),
            )

            VibeNotificationsShadeFooter(
                hasClearableNotifications = items.isNotEmpty(),
                onManage = onManage,
                onClearAll = onClearAll,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun VibeStandardCard(item: VibeShadeNotificationItem.Standard) {
    val snapped = snappedOutlineInset()
    val shape = RoundedCornerShape(VibeNotificationsStyle.CARD_CORNER_RADIUS_DP.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(VibeTheme.colors.background)
            .vibeOutline(shape)
            .padding(horizontal = 18.dp + snapped, vertical = 16.dp + snapped),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconBadge(item.icon, size = 40.dp, iconSize = 18.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.alpha(VibeAlpha.Quiet),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VibeText(item.source, VibeTheme.type.meta)
                        if (item.fresh) AccentDot(size = 6.dp)
                    }
                    if (item.snoozeable) {
                        VibeIcon(
                            VibeIcons.Clock,
                            size = 16.dp,
                            tint = VibeTheme.colors.content.copy(alpha = VibeAlpha.Muted),
                        )
                    }
                }
                VibeText(item.title, VibeTheme.type.bodyMedium)
                VibeText(item.body, vibeTextStyle(15.sp), alpha = PanelTextAlpha)
            }
        }
        if (item.actions.isNotEmpty()) {
            Row(
                modifier = Modifier.padding(start = 54.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item.actions.forEach { action ->
                    Chip(text = action, selected = false, onClick = {})
                }
            }
        }
    }
}

@Composable
private fun VibeGroupCard(item: VibeShadeNotificationItem.Group) {
    val snapped = snappedOutlineInset()
    val shape = RoundedCornerShape(VibeNotificationsStyle.CARD_CORNER_RADIUS_DP.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(VibeTheme.colors.background)
            .vibeOutline(shape)
            .padding(horizontal = 18.dp + snapped, vertical = 16.dp + snapped),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBadge(item.icon, size = 36.dp, iconSize = 16.dp)
                Row(
                    modifier = Modifier.alpha(VibeAlpha.Quiet),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VibeText("${item.appName} · ${item.time}", VibeTheme.type.meta)
                    if (item.fresh) AccentDot(size = 6.dp)
                }
            }
            // Group child count badge + expand/collapse chevron (VibeOS v5 pill outline).
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .vibeOutline(RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeText(
                    text = item.children.size.toString(),
                    style = vibeTextStyle(13.sp, FontWeight.Light, tabularNumbers = true),
                )
                VibeIcon(
                    VibeIcons.ChevronLeft,
                    size = 14.dp,
                    modifier = Modifier.rotate(if (item.expanded) 90f else -90f),
                )
            }
        }

        val visibleChildren = if (item.expanded) item.children else item.children.take(1)
        visibleChildren.forEachIndexed { index, child ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (index < visibleChildren.lastIndex) {
                            Modifier.bottomDivider().padding(bottom = 10.dp)
                        } else {
                            Modifier
                        },
                    ),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VibeTextLine(child.title, VibeTheme.type.bodyMedium, modifier = Modifier.weight(1f))
                    VibeText(child.time, VibeTheme.type.meta, alpha = VibeAlpha.Muted)
                }
                VibeTextLine(child.body, vibeTextStyle(15.sp), alpha = PanelTextAlpha)
            }
        }
    }
}

@Composable
private fun VibeConversationCard(item: VibeShadeNotificationItem.Conversation) {
    val snapped = snappedOutlineInset()
    val shape = RoundedCornerShape(VibeNotificationsStyle.CARD_CORNER_RADIUS_DP.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(VibeTheme.colors.background)
            .vibeOutline(shape)
            .padding(horizontal = 18.dp + snapped, vertical = 16.dp + snapped),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .vibeOutline(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                VibeText(item.senderInitial, vibeTextStyle(18.sp, FontWeight.Light))
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier
                        .alpha(VibeAlpha.Quiet)
                        .clearAndSetSemantics {
                            contentDescription = "${item.appName} ${item.time}"
                        },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VibeText("${item.appName} · ${item.time}", VibeTheme.type.meta)
                    if (item.fresh) AccentDot(size = 6.dp)
                }
                VibeText(item.conversationTitle, VibeTheme.type.bodyMedium)
                item.messages.forEach { msg ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        VibeText(msg.sender, vibeTextStyle(15.sp, FontWeight.Light))
                        VibeTextLine(msg.text, vibeTextStyle(15.sp), alpha = PanelTextAlpha)
                    }
                }
            }
        }
        if (item.actions.isNotEmpty()) {
            Row(
                modifier = Modifier.padding(start = 58.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item.actions.forEach { action ->
                    Chip(text = action, selected = false, onClick = {})
                }
            }
        }
    }
}

@Composable
private fun VibeShadeMediaCard(
    media: VibePanelMedia,
    onTogglePlay: () -> Unit,
) {
    val snapped = snappedOutlineInset()
    val shape = RoundedCornerShape(VibeNotificationsStyle.CARD_CORNER_RADIUS_DP.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(VibeTheme.colors.background)
            .vibeOutline(shape)
            .padding(horizontal = 18.dp + snapped, vertical = 16.dp + snapped)
            .semantics { testTag = VibeNotificationsShadeTags.MEDIA_CARD },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(VibeIcons.Music, size = 44.dp, iconSize = 20.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            VibeTextLine(media.title, VibeTheme.type.bodyMedium)
            VibeTextLine(media.subtitle, VibeTheme.type.meta, alpha = VibeAlpha.Quiet)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton(
                icon = VibeIcons.SkipBack,
                contentDescription = "Previous track",
                onClick = {},
                size = 40.dp,
                iconSize = 16.dp,
            )
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(VibeTheme.colors.content)
                    .vibeClickable(
                        onClick = onTogglePlay,
                        label = if (media.playing) "Pause" else "Play",
                    ),
                contentAlignment = Alignment.Center,
            ) {
                VibeIcon(
                    if (media.playing) VibeIcons.Pause else VibeIcons.Play,
                    size = 18.dp,
                    tint = VibeTheme.colors.onContent,
                )
            }
            CircleIconButton(
                icon = VibeIcons.SkipForward,
                contentDescription = "Next track",
                onClick = {},
                size = 40.dp,
                iconSize = 16.dp,
            )
        }
    }
}

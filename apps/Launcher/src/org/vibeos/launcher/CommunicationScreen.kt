/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.BottomBar
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** One person row displayed on [CommunicationScreen] (mockup `Communication.dc.html`). */
@Immutable
data class CommunicationPerson(
    val id: String,
    val name: String,
    val detail: String,
    val isNew: Boolean = false,
    val phoneNumber: String? = null,
    val contactUri: Uri? = null,
    val clickable: Boolean = contactUri != null,
)

/** One tab (`Recent`, `Favorites`, `Everyone`) of [CommunicationScreen]. */
@Immutable
data class CommunicationTab(
    val label: String,
    val people: List<CommunicationPerson>,
    val emptyMessage: String = "No people yet.",
)

/** Tab labels: 16 sp, 300, line-height 1 (`Communication.dc.html:29`). */
private val CommTabText = vibeTextStyle(16.sp, FontWeight.Light, 1.em)

/**
 * VibeOS v5 Communication category screen (`Communication.dc.html`, ported from handover
 * `CommunicationScreen.kt`).
 *
 * Displays real contacts and activity across three tabs (`Recent`, `Favorites`, `Everyone`)
 * with direct Call and Message actions on every person row.
 */
@Composable
fun CommunicationScreen(
    tabs: List<CommunicationTab>,
    onBack: () -> Unit,
    onCall: (CommunicationPerson) -> Unit,
    onMessage: (CommunicationPerson) -> Unit,
    onOpenPerson: (CommunicationPerson) -> Unit,
    modifier: Modifier = Modifier,
    initialTab: Int = 0,
    initialScrollDp: Dp = 0.dp,
) {
    BackHandler(onBack = onBack)

    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))) }
    val initialScrollPx = with(LocalDensity.current) { initialScrollDp.roundToPx() }
    val scrollState = rememberScrollState(initialScrollPx)
    val activeTab = tabs.getOrNull(selectedTab)

    ListScreen(
        modifier = modifier.pointerInput(Unit) {},
        header = { ScreenHeader("Communication", HeaderNav.back(onBack)) },
        bottomPadding = 132.dp,
        scrollState = scrollState,
        overlay = {
            if (tabs.isNotEmpty()) {
                BottomFloating {
                    BottomBar {
                        CommTabStrip(
                            labels = tabs.map { it.label },
                            selected = selectedTab,
                            onSelect = { selectedTab = it },
                        )
                    }
                }
            }
        },
    ) {
        val people = activeTab?.people.orEmpty()
        if (people.isEmpty()) {
            VibeText(
                text = activeTab?.emptyMessage ?: "No people yet.",
                style = VibeTheme.type.bodyMedium,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 24.dp),
            )
        } else {
            people.forEach { person ->
                CommunicationPersonRow(
                    person = person,
                    onOpen = if (person.clickable) ({ onOpenPerson(person) }) else null,
                    onCall = { onCall(person) },
                    onMessage = { onMessage(person) },
                )
            }
        }
    }
}

/**
 * 72 dp content + 1 dp divider row (`Communication.dc.html:34`): name (orange dot when new)
 * over the detail line, with 44 dp Call and Message buttons (`18 dp` icons).
 */
@Composable
private fun CommunicationPersonRow(
    person: CommunicationPerson,
    onOpen: (() -> Unit)?,
    onCall: () -> Unit,
    onMessage: () -> Unit,
) {
    ListRow(
        // CSS content-box: 72 dp of content plus the 1 dp hairline below it.
        height = 72.dp + VibeTheme.dimens.divider,
        trailing = {
            OutlinedCircleIconButton(
                icon = VibeIcons.Phone,
                contentDescription = "Call ${person.name}",
                onClick = onCall,
                size = 44.dp,
                iconSize = 18.dp,
            )
            OutlinedCircleIconButton(
                icon = VibeIcons.Message,
                contentDescription = "Message ${person.name}",
                onClick = onMessage,
                size = 44.dp,
                iconSize = 18.dp,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .vibeClickable(onOpen),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.clearAndSetSemantics {
                    contentDescription = if (person.isNew) "${person.name}, new" else person.name
                },
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RowTitle(person.name)
                if (person.isNew) AccentDot()
            }
            RowSubtitle(person.detail)
        }
    }
}

/**
 * Outlined circular icon button without redundant `.clip(CircleShape)` before
 * `.vibeOutline(CircleShape)` (which caused double-antialiasing on the outer stroke edge in Skia).
 * Reported to `v5-design` for upstream `CircleButton` follow-up.
 */
@Composable
internal fun OutlinedCircleIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    size: Dp = VibeTheme.dimens.button,
    iconSize: Dp = 20.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .vibeOutline(CircleShape)
            .vibeClickable(onClick, label = contentDescription),
        contentAlignment = Alignment.Center,
    ) {
        VibeIcon(icon, iconSize, tint = VibeTheme.colors.content)
    }
}

/**
 * Floating 60 dp pill tab strip (`Communication.dc.html:27-31`):
 * `box-sizing: border-box` with `1.5 dp` border + `4.5 dp` padding = `6 dp` inner inset so the
 * `48 dp` filled tab pill centres exactly inside the `60 dp` track (`48 + 2*(4.5 + 1.5) = 60`).
 */
@Composable
private fun RowScope.CommTabStrip(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(30.dp)
    Row(
        modifier = Modifier
            .weight(1f)
            .height(60.dp)
            .vibeOutline(shape)
            .padding(4.5.dp + VibeTheme.dimens.outline)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val on = index == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .then(if (on) Modifier.background(colors.content) else Modifier)
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(index) }),
                contentAlignment = Alignment.Center,
            ) {
                VibeTextLine(label, CommTabText, color = if (on) colors.onContent else colors.content)
            }
        }
    }
}

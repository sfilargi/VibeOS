/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import java.time.ZoneId

/**
 * Native v5 screens with no HTML mockup: reversible soft-deleted call history (`Deleted`,
 * `DeletedBatch`, and 2-step `Erase`), styled with VibeTheme and shared v5 components.
 */

@Composable
fun PhoneDeletedScreen(
    deletedBatches: List<DeletedCallBatch>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit,
    onOpenBatch: (DeletedCallBatch) -> Unit,
    onOpenErase: () -> Unit,
) {
    val totalCalls = deletedBatches.sumOf { it.calls.size }
    ListScreen(
        header = {
            ScreenHeader(title = "Deleted", nav = HeaderNav.back(onBack))
        },
    ) {
        if (deletedBatches.isEmpty() || totalCalls == 0) {
            VibeText(
                text = "No deleted calls.",
                style = vibeTextStyle(16.sp, FontWeight.Light, 22.sp),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 24.dp),
            )
            return@ListScreen
        }

        deletedBatches.forEach { batch ->
            ListRow(
                height = 72.dp,
                onClick = { onOpenBatch(batch) },
                leading = { InitialBadge(phoneInitial(batch.callerName)) },
            ) {
                RowTitle(batch.callerName)
                RowSubtitle(PhoneFormatting.formatBatchSubtitle(batch, nowMillis, zone))
            }
        }

        SectionLabel("Erase", top = 28.dp)
        ListRow(
            title = "Erase deleted calls",
            subtitle = PhoneFormatting.formatEraseRowSubtitle(totalCalls),
            height = 72.dp,
            leading = { IconBadge(VibeIcons.Trash) },
            onClick = onOpenErase,
        )
    }
}

@Composable
fun PhoneDeletedBatchScreen(
    batch: DeletedCallBatch,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit,
    onPutBack: () -> Unit,
) {
    val history = buildCallDetailsHistory(batch.calls, nowMillis, zone)
    ListScreen(
        header = {
            ScreenHeader(title = batch.callerName, nav = HeaderNav.back(onBack)) {
                PhonePillButton(
                    text = "Put back",
                    onClick = onPutBack,
                    filled = true,
                    bordered = false,
                )
            }
        },
    ) {
        VibeText(
            text = PhoneFormatting.formatDeletedAt(batch.deletedAtMillis, nowMillis, zone),
            style = vibeTextStyle(15.sp, lineHeight = 20.sp),
            alpha = VibeAlpha.Muted,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
        )
        SectionLabel("History", top = 12.dp)
        history.forEach { entry ->
            ListRow(height = 64.dp, leading = { PhoneFormIconSlot(entry.icon) }) {
                RowTitle(entry.title)
                RowSubtitle(entry.detail)
            }
        }
    }
}

@Composable
fun PhoneEraseScreen(
    totalDeletedCalls: Int,
    onBack: () -> Unit,
    onConfirmErase: () -> Unit,
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Erase", nav = HeaderNav.back(onBack))
        },
        bottomPadding = 140.dp,
        overlay = {
            BottomFloating {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                ) {
                    PhonePillButton(text = "Cancel", onClick = onBack, filled = false)
                    Spacer(Modifier.weight(1f))
                    PhonePillButton(
                        text = PhoneFormatting.formatEraseButton(totalDeletedCalls),
                        onClick = onConfirmErase,
                        filled = true,
                        bordered = false,
                    )
                }
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            VibeText(
                text = PhoneFormatting.formatEraseMessage(totalDeletedCalls),
                style = VibeTheme.type.body,
                modifier = Modifier.padding(top = 8.dp),
            )
            VibeText(
                text = "Back keeps them in Deleted.",
                style = vibeTextStyle(15.sp, lineHeight = 22.sp),
                alpha = VibeAlpha.Muted,
            )
        }
    }
}

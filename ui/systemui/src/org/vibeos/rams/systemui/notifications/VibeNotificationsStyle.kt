/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.notifications

import kotlin.math.floor

/**
 * Shared VibeOS v5 notification card and shade geometry/colour tokens.
 *
 * Pure JVM so both Compose surfaces (`RamsSystemUILib`) and AOSP SystemUI view hooks
 * (`NotificationBackgroundView`, `ActivatableNotificationView`, `NotificationListViewBinder`)
 * share one source of truth with zero duplicated magic constants.
 */
object VibeNotificationsStyle {
    /** Pure black card and shade canvas (`VibePalette.Black`). */
    const val CARD_BACKGROUND_ARGB: Int = 0xFF000000.toInt()

    /** Cream card outline and primary ink (`VibePalette.Cream`). */
    const val CARD_OUTLINE_ARGB: Int = 0xFFF4ECDB.toInt()

    /** Muted cream secondary ink (`70%` alpha). */
    const val CARD_SECONDARY_ARGB: Int = 0xB3F4ECDB.toInt()

    /** Hairline divider ink (`35%` alpha). */
    const val CARD_DIVIDER_ARGB: Int = 0x59F4ECDB.toInt()

    /** VibeOS orange accent (`VibePalette.Orange`). */
    const val ACCENT_ARGB: Int = 0xFFF26B1F.toInt()

    /** Card corner radius matching `PanelShade.dc.html` (`24 dp`). */
    const val CARD_CORNER_RADIUS_DP: Float = 24f

    /** Card outline stroke width (`1.5 dp`, CSS-snapped to `4 px` at 480 dpi / DPR 3). */
    const val CARD_OUTLINE_WIDTH_DP: Float = 1.5f

    /** Horizontal shade margin matching `VibeTheme.dimens.pageMargin` (`24 dp`). */
    const val SHADE_HORIZONTAL_MARGIN_DP: Float = 24f

    /** Vertical gap between notification cards (`12 dp`). */
    const val CARD_GAP_DP: Float = 12f

    /** Top floating header height in the notifications-only Dual Shade (`156 dp` base + status inset). */
    const val FLOATING_HEADER_HEIGHT_DP: Float = 156f

    /** Top resting padding of the scrolling notification stack beneath the floating header. */
    const val STACK_TOP_PADDING_DP: Float = 168f

    /** Bottom resting padding of the scrolling stack above the floating Manage / Clear all pills. */
    const val STACK_BOTTOM_PADDING_DP: Float = 120f

    /**
     * Exact CSS Values 4 snapped border width in physical pixels (`floor(px)` for `px >= 1f`,
     * `1` for `0 < px < 1f`), matching `Modifier.vibeOutline` (`4 px` at DPR 3 for `1.5 dp`).
     */
    @JvmStatic
    fun snappedOutlinePx(density: Float, widthDp: Float = CARD_OUTLINE_WIDTH_DP): Int {
        val raw = widthDp * density
        return when {
            raw <= 0f -> 0
            raw < 1f -> 1
            else -> floor(raw).toInt()
        }
    }
}

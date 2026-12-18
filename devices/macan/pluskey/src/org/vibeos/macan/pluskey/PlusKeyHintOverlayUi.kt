/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.pluskey

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.theme.VibeTheme
import org.vibeos.rams.design.ComposeViewOwner

/**
 * Top status capsule for a Plus key short tap, styled in VibeOS v5: `#000000` pill with a
 * CSS-snapped `1.5 dp` cream [vibeOutline] and Inter Light `16 sp` cream label. No hard-coded
 * colours, no drop shadow, no glow.
 */
@Composable
fun PlusKeyStatusCard(
    text: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(22.dp)
    val borderInset = cssBorderInset()
    Box(
        modifier = modifier
            .clip(shape)
            .background(VibeTheme.colors.background, shape)
            .vibeOutline(shape)
            .padding(borderInset)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        VibeTextLine(
            text = text,
            style = VibeTheme.type.label,
        )
    }
}

/**
 * Physical-edge instruction hint shown on a second short tap within 5 s, styled in VibeOS v5:
 * a crisp `4 dp` orange (`VibeTheme.colors.accent`) ready-signal edge bar paired with a `#000000`
 * `16 dp` rounded card wearing a CSS-snapped `1.5 dp` cream [vibeOutline] and Inter Light `14 sp`
 * instruction text.
 */
@Composable
fun PlusKeyEdgeHintCard(
    text: String,
    right: Boolean,
    keyHeight: Dp,
    maxCardWidth: Dp,
    modifier: Modifier = Modifier,
) {
    val barShape = RoundedCornerShape(2.dp)
    val cardShape = RoundedCornerShape(16.dp)
    val borderInset = cssBorderInset()

    val edgeBar: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(keyHeight.coerceAtLeast(36.dp))
                .background(VibeTheme.colors.accent, barShape),
        )
    }
    val card: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .widthIn(max = maxCardWidth)
                .clip(cardShape)
                .background(VibeTheme.colors.background, cardShape)
                .vibeOutline(cardShape)
                .padding(borderInset)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            VibeText(
                text = text,
                style = VibeTheme.type.supporting,
            )
        }
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (right) {
            card()
            edgeBar()
        } else {
            edgeBar()
            card()
        }
    }
}

/**
 * Full-frame overlay layout mirroring [HintOverlay]'s exact macan placement (top status card
 * below the `56 dp` camera punch-hole clearance, and optional edge hint anchored at the Plus key's
 * physical span `y = 475..615 / 2376`), used by host Robolectric screenshot tests.
 */
@Composable
fun PlusKeyHintOverlayPreview(
    capsuleText: String,
    sideText: String? = null,
    right: Boolean = false,
    topClearance: Dp = HintOverlay.MIN_TOP_OFFSET_DP.dp,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(VibeTheme.colors.background),
    ) {
        PlusKeyStatusCard(
            text = capsuleText,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = topClearance),
        )
        if (sideText != null) {
            val keyTop = maxHeight * HintOverlay.KEY_TOP
            val keyHeight = maxHeight * (HintOverlay.KEY_BOTTOM - HintOverlay.KEY_TOP)
            val maxCardWidth = (maxWidth * 0.78f - 16.dp).coerceAtLeast(120.dp)
            PlusKeyEdgeHintCard(
                text = sideText,
                right = right,
                keyHeight = keyHeight,
                maxCardWidth = maxCardWidth,
                modifier = Modifier
                    .align(if (right) Alignment.TopEnd else Alignment.TopStart)
                    .offset(y = keyTop.coerceAtLeast(topClearance)),
            )
        }
    }
}

/**
 * View factory for [HintOverlay] non-Activity `WindowManager` overlays, using [ComposeViewOwner]
 * (same lifecycle pattern as `RamsVolumeDialogViewFactory`).
 */
object PlusKeyHintViewFactory {

    class Handle(
        val view: ComposeView,
        private val owner: ComposeViewOwner,
    ) {
        fun onShow() = owner.onResume()

        fun onDestroy() {
            owner.detachFrom(view)
            owner.onDestroy()
        }
    }

    @JvmStatic
    fun createStatusCard(context: Context, text: String): Handle {
        val owner = ComposeViewOwner().apply { onCreate() }
        val view = owner.createComposeView(
            context = context,
            strategy = ViewCompositionStrategy.DisposeOnDetachedFromWindow,
        ) {
            VibeTheme {
                PlusKeyStatusCard(text = text)
            }
        }
        return Handle(view = view, owner = owner)
    }

    @JvmStatic
    fun createEdgeHint(
        context: Context,
        text: String,
        right: Boolean,
        keyHeightDp: Float,
        maxCardWidthDp: Float,
    ): Handle {
        val owner = ComposeViewOwner().apply { onCreate() }
        val view = owner.createComposeView(
            context = context,
            strategy = ViewCompositionStrategy.DisposeOnDetachedFromWindow,
        ) {
            VibeTheme {
                PlusKeyEdgeHintCard(
                    text = text,
                    right = right,
                    keyHeight = keyHeightDp.dp,
                    maxCardWidth = maxCardWidthDp.dp,
                )
            }
        }
        return Handle(view = view, owner = owner)
    }
}

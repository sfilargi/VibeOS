package com.vibeos.ui.components

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.resolveBlinkLineHeight

/**
 * Text in the theme's ink. [alpha] dims the colour the way the mockups use CSS `opacity`
 * (see [com.vibeos.ui.theme.VibeAlpha]).
 */
@Composable
fun VibeText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = VibeTheme.colors.content,
    alpha: Float = 1f,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
) {
    val resolvedStyle = resolveBlinkLineHeight(style, LocalDensity.current)
    BasicText(
        text = text,
        modifier = modifier,
        style = resolvedStyle.merge(
            color = color.copy(alpha = color.alpha * alpha),
            textAlign = textAlign ?: TextAlign.Unspecified,
        ),
        maxLines = maxLines,
        overflow = overflow,
        softWrap = softWrap,
    )
}

/** Single line, cut with an ellipsis: the mockups' `white-space: nowrap; text-overflow: ellipsis`. */
@Composable
fun VibeTextLine(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = VibeTheme.colors.content,
    alpha: Float = 1f,
    textAlign: TextAlign? = null,
) = VibeText(
    text = text,
    style = style,
    modifier = modifier,
    color = color,
    alpha = alpha,
    textAlign = textAlign,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    softWrap = false,
)

/** Styled text (mixed weights or colours in one line). */
@Composable
fun VibeText(
    text: AnnotatedString,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = VibeTheme.colors.content,
    alpha: Float = 1f,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val resolvedStyle = resolveBlinkLineHeight(style, LocalDensity.current)
    BasicText(
        text = text,
        modifier = modifier,
        style = resolvedStyle.merge(
            color = color.copy(alpha = color.alpha * alpha),
            textAlign = textAlign ?: TextAlign.Unspecified,
        ),
        maxLines = maxLines,
        overflow = overflow,
    )
}

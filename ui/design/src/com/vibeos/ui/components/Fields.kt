package com.vibeos.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.resolveBlinkLineHeight

/**
 * The mockups' bare `<input>` / `<textarea>`: cream text in [style], [placeholder] at half
 * opacity while empty, a cream caret (no `caret-color` in the mockups, so the browser's
 * currentColor). Any frame around it (pill, outline, underline) belongs to the caller or to
 * [UnderlineTextField]. A single-line field centres its text vertically in whatever height the
 * modifier gives it; a multi-line one starts at the top.
 *
 * Focus, Escape and auto-focus behaviour are ordinary modifiers on [modifier]
 * (`focusRequester`, `onFocusChanged`, `onPreviewKeyEvent`).
 */
@Composable
fun VibeTextField(
    state: TextFieldState,
    placeholder: String,
    modifier: Modifier = Modifier,
    style: TextStyle = VibeTheme.type.label,
    singleLine: Boolean = true,
    placeholderAlpha: Float = VibeAlpha.Placeholder,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    interactionSource: MutableInteractionSource? = null,
    contentDescription: String = placeholder,
) {
    val colors = VibeTheme.colors
    val resolvedStyle = resolveBlinkLineHeight(style, LocalDensity.current)
    BasicTextField(
        state = state,
        modifier = modifier.semantics { this.contentDescription = contentDescription },
        textStyle = resolvedStyle.merge(color = colors.content),
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(),
        interactionSource = interactionSource,
        cursorBrush = SolidColor(colors.content),
        decorator = TextFieldDecorator { field ->
            Box(
                Modifier.fillMaxSize(),
                contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
            ) {
                if (state.text.isEmpty() && placeholder.isNotEmpty()) {
                    if (singleLine) {
                        VibeTextLine(placeholder, style, alpha = placeholderAlpha)
                    } else {
                        VibeText(placeholder, style, alpha = placeholderAlpha)
                    }
                }
                field()
            }
        },
    )
}

/**
 * Form input: [VibeTextField] [height] tall over a 1.5 underline inside the box (CSS
 * `border-bottom`, border-box), cream at rest and orange while focused — or always orange
 * when [accent].
 */
@Composable
fun UnderlineTextField(
    state: TextFieldState,
    placeholder: String,
    height: Dp,
    modifier: Modifier = Modifier,
    style: TextStyle = VibeTheme.type.body,
    accent: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    contentDescription: String = placeholder,
) {
    val colors = VibeTheme.colors
    val outline = VibeTheme.dimens.outline
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    VibeTextField(
        state = state,
        placeholder = placeholder,
        modifier = modifier
            .fillMaxWidth()
            .height(height + outline)
            .bottomDivider(color = if (accent || focused) colors.accent else colors.content, width = outline)
            .padding(bottom = outline),
        style = style,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        interactionSource = interaction,
        contentDescription = contentDescription,
    )
}

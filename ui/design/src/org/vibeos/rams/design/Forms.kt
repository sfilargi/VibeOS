/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.theme.VibePalette
import com.vibeos.ui.theme.VibeTheme

/** Legacy selection colours re-pointed to VibeOS v5 orange accent. */
@Deprecated("Replaced by com.vibeos.ui.theme.VibeTheme")
val RamsTextSelectionColors = TextSelectionColors(
    handleColor = VibePalette.Orange,
    backgroundColor = VibePalette.Orange.copy(alpha = 0.35f),
)

/**
 * Interactive single-line filled input field ([Rams.LightTone], 48 dp tall, 10 dp corners).
 * Empty example text uses [Rams.FieldExampleInk] (#5B5B5B, 4.90:1 contrast on [Rams.LightTone]).
 * When [search] is true, a leading magnifier sits in the margin column so text starts on the 85 dp text column.
 */
@Deprecated("Replaced by com.vibeos.ui.components.VibeTextField / UnderlineTextField")
@Composable
fun Field(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    search: Boolean = false,
    singleLine: Boolean = true,
    tabular: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    contentDescription: String? = null,
) {
    val fieldShape = RoundedCornerShape(Grid.Corner)
    Row(
        modifier
            .height(Grid.Band)
            .clip(fieldShape)
            .background(VibeTheme.colors.background)
            .vibeOutline(fieldShape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (search) {
            Box(Modifier.width(Grid.Text), contentAlignment = Alignment.CenterStart) {
                Magnifier(Modifier.offset(x = 12.dp))
            }
        } else {
            Spacer(Modifier.width(16.dp))
        }
        CompositionLocalProvider(LocalTextSelectionColors provides RamsTextSelectionColors) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 16.dp)
                    .then(
                        if (contentDescription != null) {
                            Modifier.semantics { this.contentDescription = contentDescription }
                        } else {
                            Modifier
                        },
                    ),
                enabled = enabled,
                readOnly = readOnly,
                singleLine = singleLine,
                textStyle = TextStyle(
                    color = Rams.Ink,
                    fontSize = 17.sp,
                    fontFeatureSettings = if (tabular) "tnum" else null,
                ),
                cursorBrush = SolidColor(Rams.Ink),
                visualTransformation = visualTransformation,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            Label(
                                text = placeholder,
                                size = 17.sp,
                                color = Rams.FieldExampleInk,
                                maxLines = 1,
                                ellipsis = true,
                            )
                        }
                        inner()
                    }
                },
            )
        }
    }
}

/**
 * Static / non-editable overload of [Field] matching the storybook mockup signature.
 */
@Deprecated("Replaced by com.vibeos.ui.components.VibeTextField / UnderlineTextField")
@Composable
fun Field(
    placeholder: String,
    modifier: Modifier = Modifier,
    search: Boolean = false,
) {
    val fieldShape = RoundedCornerShape(Grid.Corner)
    Row(
        modifier
            .height(Grid.Band)
            .clip(fieldShape)
            .background(VibeTheme.colors.background)
            .vibeOutline(fieldShape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (search) {
            Box(Modifier.width(Grid.Text), contentAlignment = Alignment.CenterStart) {
                Magnifier(Modifier.offset(x = 12.dp))
            }
        } else {
            Spacer(Modifier.width(16.dp))
        }
        Label(placeholder, size = 17.sp, color = Rams.FieldExampleInk, maxLines = 1, ellipsis = true)
    }
}

/** A form field's label: 17 sp in [Rams.Ink], always visible 8 dp above its field. */
@Deprecated("Replaced by com.vibeos.ui.components.VibeText / SectionLabel")
@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Label(text, modifier, size = 17.sp)
    Spacer(Modifier.height(Grid.LabelGap))
}

/**
 * Interactive filled text box ([Rams.LightTone], 10 dp corners, growing from [minHeight]).
 * Backed by [BasicTextField] with [Rams.Ink] cursor & selection handles and [Rams.FieldExampleInk] example text.
 */
@Deprecated("Replaced by com.vibeos.ui.components.VibeTextField / UnderlineTextField")
@Composable
fun Written(
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    example: String = "",
    minHeight: Dp = Grid.Band,
    singleLine: Boolean = false,
    tabular: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    labelForAccessibility: String? = null,
) {
    val boxShape = RoundedCornerShape(Grid.Corner)
    Box(
        modifier
            .heightIn(min = minHeight)
            .clip(boxShape)
            .background(VibeTheme.colors.background)
            .vibeOutline(boxShape)
            .padding(horizontal = 16.dp, vertical = 12.5.dp),
    ) {
        CompositionLocalProvider(LocalTextSelectionColors provides RamsTextSelectionColors) {
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (labelForAccessibility != null) {
                            Modifier.semantics { contentDescription = labelForAccessibility }
                        } else {
                            Modifier
                        },
                    ),
                enabled = enabled,
                readOnly = readOnly,
                singleLine = singleLine,
                textStyle = TextStyle(
                    color = Rams.Ink,
                    fontSize = 17.sp,
                    fontFeatureSettings = if (tabular) "tnum" else null,
                ),
                cursorBrush = SolidColor(Rams.Ink),
                visualTransformation = visualTransformation,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                decorationBox = { inner ->
                    Box {
                        if (text.isEmpty() && example.isNotEmpty()) {
                            Label(example, size = 17.sp, color = Rams.FieldExampleInk)
                        }
                        inner()
                    }
                },
            )
        }
    }
}

/**
 * Static / preview overload of [Written] matching the storybook mockup signature.
 */
@Deprecated("Replaced by com.vibeos.ui.components.VibeTextField / UnderlineTextField")
@Composable
fun Written(
    text: String?,
    modifier: Modifier = Modifier,
    example: String = "",
    minHeight: Dp = Grid.Band,
    tabular: Boolean = false,
) {
    val boxShape = RoundedCornerShape(Grid.Corner)
    Box(
        modifier
            .heightIn(min = minHeight)
            .clip(boxShape)
            .background(VibeTheme.colors.background)
            .vibeOutline(boxShape)
            .padding(horizontal = 16.dp, vertical = 12.5.dp),
    ) {
        if (text != null) {
            Label(text, size = 17.sp, tabular = tabular)
        } else {
            Label(example, size = 17.sp, color = Rams.FieldExampleInk)
        }
    }
}

/** Interactive labelled form field: [FieldLabel], full-width [Written], and 20 dp rhythm gap below. */
@Deprecated("Replaced by com.vibeos.ui.components.UnderlineTextField")
@Composable
fun FormField(
    label: String,
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    example: String = "",
    minHeight: Dp = Grid.Band,
    singleLine: Boolean = false,
    tabular: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    FieldLabel(label)
    Written(
        text = text,
        onTextChange = onTextChange,
        modifier = modifier.fillMaxWidth(),
        example = example,
        minHeight = minHeight,
        singleLine = singleLine,
        tabular = tabular,
        enabled = enabled,
        readOnly = readOnly,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        labelForAccessibility = label,
    )
    Spacer(Modifier.height(Grid.FieldGap))
}

/** Static / preview overload of [FormField] matching the storybook mockup signature. */
@Deprecated("Replaced by com.vibeos.ui.components.UnderlineTextField")
@Composable
fun FormField(
    label: String,
    text: String?,
    example: String = "",
    minHeight: Dp = Grid.Band,
    tabular: Boolean = false,
) {
    FieldLabel(label)
    Written(text, Modifier.fillMaxWidth(), example, minHeight, tabular)
    Spacer(Modifier.height(Grid.FieldGap))
}

/** Interactive value + kind field pair (e.g. phone number and "Mobile", kind fixed at 112 dp). */
@Deprecated("Replaced by com.vibeos.ui.components.UnderlineTextField")
@Composable
fun FieldPair(
    value: String,
    onValueChange: (String) -> Unit,
    kind: String,
    onKindChange: (String) -> Unit,
    example: String,
    kindExample: String,
    modifier: Modifier = Modifier,
    tabular: Boolean = false,
    valueKeyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    kindKeyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Written(
            text = value,
            onTextChange = onValueChange,
            modifier = Modifier.weight(1f),
            example = example,
            singleLine = true,
            tabular = tabular,
            keyboardOptions = valueKeyboardOptions,
        )
        Spacer(Modifier.width(8.dp))
        Written(
            text = kind,
            onTextChange = onKindChange,
            modifier = Modifier.width(Grid.Pair).fillMaxHeight(),
            example = kindExample,
            singleLine = true,
            keyboardOptions = kindKeyboardOptions,
        )
    }
}

/** Static / preview overload of [FieldPair] matching the storybook mockup signature. */
@Deprecated("Replaced by com.vibeos.ui.components.UnderlineTextField")
@Composable
fun FieldPair(
    value: String?,
    kind: String?,
    example: String,
    kindExample: String,
    tabular: Boolean = false,
) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Written(value, Modifier.weight(1f), example, tabular = tabular)
        Spacer(Modifier.width(8.dp))
        Written(kind, Modifier.width(Grid.Pair).fillMaxHeight(), kindExample)
    }
}

/**
 * A choice of one among a few (2–4 short options): optional [FieldLabel], then equal-width
 * [LightButton]s spaced 8 dp apart, only the [chosen] one lit. Uses [selectableGroup] and
 * [Role.RadioButton] semantics.
 */
@Deprecated("Replaced by com.vibeos.ui.components.Chip / SegmentedTabs")
@Composable
fun Choice(
    label: String?,
    options: List<String>,
    chosen: Int,
    onChoose: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (label != null) FieldLabel(label)
    Row(
        modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEachIndexed { index, option ->
            LightButton(
                text = option,
                on = (index == chosen),
                modifier = Modifier.weight(1f),
                onClick = onChoose?.let { cb -> { cb(index) } },
                role = Role.RadioButton,
            )
        }
    }
}

/** The one quiet line under a form that states what Back keeps. */
@Deprecated("Replaced by com.vibeos.ui.components.VibeText")
@Composable
fun BackNote(text: String, modifier: Modifier = Modifier) =
    Label(text, modifier, size = 15.sp, color = Rams.QuietInk)

@Composable
private fun Magnifier(modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp)) {
        val w = Grid.MarkStroke.toPx()
        val r = 6.5.dp.toPx()
        val c = Offset(8.5.dp.toPx(), 8.5.dp.toPx())
        drawCircle(Rams.QuietInk, r, c, style = Stroke(w))
        drawLine(
            Rams.QuietInk,
            Offset(c.x + r * 0.72f, c.y + r * 0.72f),
            Offset(18.dp.toPx(), 18.dp.toPx()),
            w,
            StrokeCap.Round,
        )
    }
}

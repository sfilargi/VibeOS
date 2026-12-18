package com.vibeos.ui.screens.keyboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.KeyboardLanguage
import com.vibeos.ui.components.KeyboardMode
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.TextWithCaret
import com.vibeos.ui.components.VibeKeyboard
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.rememberKeyboardState
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private const val Hint = "Tap the globe to switch between English and Greek. In Greek, tap ΄ then a vowel for an accent."

private val TypingAreaShape = RoundedCornerShape(24.dp)
private val AreaLabelStyle = vibeTextStyle(13.sp, FontWeight.Light, letterSpacing = 0.4.sp)
private val TypingStyle = vibeTextStyle(24.sp, FontWeight.Light, 34.sp)
private val HintStyle = vibeTextStyle(13.sp, FontWeight.Light, 18.sp)

/**
 * The keyboard demo page shared by the three keyboard mockups: header "Keyboard", a [label]
 * over the typing area (24 / 34 text with the orange caret), the hint, and the keyboard docked
 * at the bottom, starting from the mockup's [text], [language] and [mode].
 */
@Composable
internal fun KeyboardDemo(
    nav: Navigator,
    label: String,
    text: String,
    language: KeyboardLanguage = KeyboardLanguage.English,
    mode: KeyboardMode = KeyboardMode.Letters,
) {
    val d = VibeTheme.dimens
    val kb = rememberKeyboardState(text, language, mode)

    VibeScreen {
        // From 120 down to 340 above the bottom (the keyboard is 316 tall).
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = d.pageMargin, end = d.pageMargin, top = d.listTop, bottom = 340.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VibeText(label, AreaLabelStyle, alpha = VibeAlpha.Muted)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(TypingAreaShape)
                    .vibeOutline(TypingAreaShape)
                    .semantics { contentDescription = "Typing area" }
                    // border-box: the 1.5 border is inside the 20 padding's box.
                    .padding(20.dp + d.outline),
            ) {
                TextWithCaret(kb.text, TypingStyle, caretHeight = 28.dp, caretDrop = 5.dp)
            }
            VibeText(Hint, HintStyle, alpha = VibeAlpha.Muted)
        }
        ScreenHeader(
            title = "Keyboard",
            nav = HeaderNav.back({ nav.back(Route.Home) }),
            modifier = Modifier.align(Alignment.TopStart),
        )
        VibeKeyboard(kb, Modifier.align(Alignment.BottomCenter))
    }
}

package com.vibeos.ui.screens.keyboard

import androidx.compose.runtime.Composable
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.ui.components.KeyboardLanguage
import com.vibeos.ui.components.KeyboardMode
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview

/** Keyboard › English letters, typing (mockup KeyboardEnglish). */
@Composable
fun KeyboardEnglishScreen(nav: Navigator) {
    KeyboardDemo(
        nav = nav,
        label = "English",
        text = "See you Sunday! I",
        language = KeyboardLanguage.English,
        mode = KeyboardMode.Letters,
    )
}

@VibeScreenPreview
@Composable
private fun KeyboardEnglishPreview() = PreviewFrame { KeyboardEnglishScreen(PreviewNavigator) }

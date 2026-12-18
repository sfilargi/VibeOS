package com.vibeos.ui.screens.keyboard

import androidx.compose.runtime.Composable
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.ui.components.KeyboardLanguage
import com.vibeos.ui.components.KeyboardMode
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview

/** Keyboard › Greek letters, typing (mockup KeyboardGreek). */
@Composable
fun KeyboardGreekScreen(nav: Navigator) {
    KeyboardDemo(
        nav = nav,
        label = "Ελληνικά",
        text = "Τα λέμε την Κυριακή",
        language = KeyboardLanguage.Greek,
        mode = KeyboardMode.Letters,
    )
}

@VibeScreenPreview
@Composable
private fun KeyboardGreekPreview() = PreviewFrame { KeyboardGreekScreen(PreviewNavigator) }

package com.vibeos.ui.screens.keyboard

import androidx.compose.runtime.Composable
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.ui.components.KeyboardLanguage
import com.vibeos.ui.components.KeyboardMode
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview

/** Keyboard › numbers and symbols (mockup KeyboardSymbols). */
@Composable
fun KeyboardSymbolsScreen(nav: Navigator) {
    KeyboardDemo(
        nav = nav,
        label = "Numbers and symbols",
        text = "Dinner at 6:30 @ Mom’s",
        language = KeyboardLanguage.English,
        mode = KeyboardMode.Symbols,
    )
}

@VibeScreenPreview
@Composable
private fun KeyboardSymbolsPreview() = PreviewFrame { KeyboardSymbolsScreen(PreviewNavigator) }

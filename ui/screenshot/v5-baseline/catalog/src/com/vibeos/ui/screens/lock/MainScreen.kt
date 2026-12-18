package com.vibeos.ui.screens.lock

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.SwipeDirection
import com.vibeos.ui.components.SwipeTrack
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview

/** Lock screen – swipe up to unlock (mockup Main). */
@Composable
fun MainScreen(nav: Navigator) {
    VibeScreen {
        LockGlance()
        // 92 x 300 groove, top 392, centred (left 160 = (412 − 92) / 2); travel 208.
        SwipeTrack(
            direction = SwipeDirection.Up,
            length = 300.dp,
            goalIcon = VibeIcons.LockOpen,
            contentDescription = "Swipe up to unlock",
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 392.dp),
            onComplete = { nav.go(Route.Home) },
        )
        LockShortcuts()
    }
}

@VibeScreenPreview
@Composable
private fun MainPreview() = PreviewFrame { MainScreen(PreviewNavigator) }

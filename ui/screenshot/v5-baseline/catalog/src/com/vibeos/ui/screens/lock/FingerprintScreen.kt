package com.vibeos.ui.screens.lock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme

/** Lock screen – fingerprint (mockup Fingerprint). */
@Composable
fun FingerprintScreen(nav: Navigator) {
    VibeScreen {
        LockGlance()
        // 96 x 96, top 494, centred (left 158 = (412 − 96) / 2).
        FingerprintRing(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 494.dp),
        )
        LockShortcuts()
    }
}

/**
 * The sensor mark, from the SVG: a circle r 47.25 in a 96 box, 1.5 stroke, round caps,
 * dashes 4 / 6.238.
 */
@Composable
private fun FingerprintRing(modifier: Modifier = Modifier) {
    val ink = VibeTheme.colors.content
    Canvas(
        modifier
            .size(96.dp)
            .semantics {
                contentDescription = "Fingerprint sensor"
                role = Role.Image
            },
    ) {
        drawCircle(
            color = ink,
            radius = 47.25.dp.toPx(),
            style = Stroke(
                width = 1.5.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 6.238.dp.toPx())),
            ),
        )
    }
}

@VibeScreenPreview
@Composable
private fun FingerprintPreview() = PreviewFrame { FingerprintScreen(PreviewNavigator) }

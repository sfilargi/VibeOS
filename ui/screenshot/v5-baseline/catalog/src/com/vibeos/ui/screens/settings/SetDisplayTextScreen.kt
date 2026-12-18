package com.vibeos.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.LevelSlider
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** Settings › Display › Display size and text (mockup SetDisplayText). */
@Composable
fun SetDisplayTextScreen(nav: Navigator) {
    var fontSize by rememberSaveable { mutableIntStateOf(40) }
    var displaySize by rememberSaveable { mutableIntStateOf(50) }
    var bold by rememberSaveable { mutableStateOf(false) }
    var highContrast by rememberSaveable { mutableStateOf(false) }
    var outlineButtons by rememberSaveable { mutableStateOf(true) }

    ListScreen(
        header = {
            ScreenHeader(
                title = "Display size and text",
                nav = HeaderNav.back({ nav.back(Route.SetDisplay) }),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        TextPreview()
        Level(label = "Font size", value = fontSize, onValueChange = { fontSize = it })
        Level(label = "Display size", value = displaySize, onValueChange = { displaySize = it })
        SwitchRow(title = "Bold text", checked = bold, onCheckedChange = { bold = it })
        SwitchRow(
            title = "High contrast text",
            subtitle = "Outline text for more contrast",
            checked = highContrast,
            onCheckedChange = { highContrast = it },
        )
        SwitchRow(
            title = "Outline buttons",
            subtitle = "Buttons are already outlined in this OS",
            checked = outlineButtons,
            onCheckedChange = { outlineButtons = it },
        )
        ListRow(title = "Reset settings", leading = { IconBadge(VibeIcons.Refresh) }, onClick = {})
    }
}

/** Sample text in an outlined box with 20 dp padding inside the border and 8 dp below the box. */
@Composable
private fun TextPreview() {
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .padding(bottom = 8.dp)
            .fillMaxWidth()
            .vibeOutline(shape)
            .padding(20.dp + VibeTheme.dimens.outline),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VibeText(
            "Preview",
            VibeTheme.type.metaInLabelLineBox,
            alpha = VibeAlpha.Muted,
        )
        VibeText("Bring the blue dish if you can", vibeTextStyle(19.sp, lineHeight = 1.45.em))
    }
}

/** A labelled level (S59): 15 / 20 label, the slider 8 below; 16 above, 12 below. */
@Composable
private fun Level(label: String, value: Int, onValueChange: (Int) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VibeText(label, VibeTheme.type.bodySmall)
        LevelSlider(value = value, onValueChange = onValueChange, contentDescription = label)
    }
}

@VibeScreenPreview
@Composable
private fun SetDisplayTextPreview() = PreviewFrame { SetDisplayTextScreen(PreviewNavigator) }

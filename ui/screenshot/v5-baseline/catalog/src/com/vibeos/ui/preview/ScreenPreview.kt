package com.vibeos.ui.preview

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.vibeos.ui.theme.VibeTheme

/** Preview at the mockups' frame: 412 x 915 dp, black. Use on every screen's preview function. */
@Preview(name = "412 x 915", widthDp = 412, heightDp = 915, showBackground = true, backgroundColor = 0xFF000000)
annotation class VibeScreenPreview

/** Wraps preview content in the theme. */
@Composable
fun PreviewFrame(content: @Composable () -> Unit) = VibeTheme(content = content)

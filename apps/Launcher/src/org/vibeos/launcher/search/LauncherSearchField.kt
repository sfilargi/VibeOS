package org.vibeos.launcher.search

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.vibeos.ui.components.FloatingSearchField
import com.vibeos.ui.components.LocalFloatingOverlay
import androidx.compose.ui.platform.testTag

/**
 * The launcher's search box (All apps and Home search): a real text field typed with the system
 * keyboard, the way AOSP Launcher3's All apps search is an `ExtendedEditText`
 * (`AllAppsSearchBarController`: `actionGo`, `onEditorAction` launches the first result; Back
 * with the keyboard up hides it and the field gives up focus, `ExtendedEditText.onKeyPreIme`).
 *
 * Owner 2026-12-19: the launcher had drawn its own copy of the keyboard here, which did not
 * vibrate, repeat Backspace, or match the system keyboard; "Remove it".
 *
 * [query] stays the source of truth for the screen; the field mirrors it both ways. [onFocusChanged]
 * reports whether the field is focused (the keyboard is up, or a hardware keyboard types into it).
 */
@OptIn(ExperimentalLayoutApi::class)
/** Test tag on the search pill itself (the field inside it is 4 dp shorter at each edge). */
const val LAUNCHER_SEARCH_PILL_TAG = "launcher_search_pill"

@Composable
fun LauncherSearchField(
    query: String,
    onQuery: (String) -> Unit,
    placeholder: String,
    contentDescription: String,
    focusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onGo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberTextFieldState(query)
    val currentQuery by rememberUpdatedState(query)
    val currentOnQuery by rememberUpdatedState(onQuery)
    LaunchedEffect(query) {
        if (state.text.toString() != query) state.setTextAndPlaceCursorAtEnd(query)
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            if (text != currentQuery) currentOnQuery(text)
        }
    }

    var focused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    // Back with the keyboard up is taken by the keyboard, which hides itself; the field then
    // gives up focus so the next Back reaches the screen, as Launcher3's ExtendedEditText does.
    val imeVisible = WindowInsets.isImeVisible
    var imeWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        if (imeWasVisible && !imeVisible && focused) focusManager.clearFocus()
        imeWasVisible = imeVisible
    }

    FloatingSearchField(
        state = state,
        placeholder = placeholder,
        modifier = modifier
            .testTag(LAUNCHER_SEARCH_PILL_TAG)
            .focusRequester(focusRequester)
            .onFocusChanged {
                focused = it.hasFocus
                onFocusChanged(it.hasFocus)
            },
        floating = LocalFloatingOverlay.current,
        onClear = { state.clearText() },
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Go,
        ),
        onKeyboardAction = { onGo() },
        contentDescription = contentDescription,
    )
}

/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calculator

import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme

/**
 * Standalone VibeOS v5 Calculator activity (`org.vibeos.calculator/.CalculatorActivity`).
 */
class CalculatorActivity : ComponentActivity() {

    private var state by mutableStateOf(CalculatorState())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES

        if (savedInstanceState != null) {
            state = restoreState(savedInstanceState)
        }

        setContent {
            VibeTheme {
                CalculatorScreen(
                    state = state,
                    onPress = { key -> state = CalculatorEngine.press(state, key) },
                    onHome = { finish() },
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_EXPRESSION, state.expression)
        outState.putBoolean(KEY_JUST_EVALUATED, state.justEvaluated)
        outState.putString(KEY_WARNING, state.warning)
    }

    private fun restoreState(bundle: Bundle): CalculatorState = CalculatorState(
        expression = bundle.getString(KEY_EXPRESSION).orEmpty(),
        justEvaluated = bundle.getBoolean(KEY_JUST_EVALUATED, false),
        warning = bundle.getString(KEY_WARNING),
    )

    private companion object {
        const val KEY_EXPRESSION = "expression"
        const val KEY_JUST_EVALUATED = "just_evaluated"
        const val KEY_WARNING = "warning"
    }
}

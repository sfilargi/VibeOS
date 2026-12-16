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

/**
 * Standalone RamsOS Calculator activity (`org.vibeos.calculator/.CalculatorActivity`).
 */
class CalculatorActivity : ComponentActivity() {

    private var state by mutableStateOf(CalculatorState())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES

        if (savedInstanceState != null) {
            state = restoreState(savedInstanceState)
        }

        setContent {
            CalculatorScreen(
                state = state,
                onDigit = { state = CalculatorEngine.digit(state, it) },
                onDecimalPoint = { state = CalculatorEngine.decimalPoint(state) },
                onOperator = { state = CalculatorEngine.operator(state, it) },
                onErase = { state = CalculatorEngine.erase(state) },
                onClear = { state = CalculatorEngine.clear() },
                onEquals = { state = CalculatorEngine.equals(state) },
                onClose = { finish() },
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArray(KEY_TERM_FIGURES, state.terms.map { it.rawFigure }.toTypedArray())
        outState.putStringArray(KEY_TERM_OPS, state.terms.map { it.operator.name }.toTypedArray())
        outState.putString(KEY_CURRENT, state.current)
        outState.putString(KEY_RESULT_EXPR, state.resultExpression)
        outState.putString(KEY_RESULT_RAW, state.resultRaw)
        outState.putString(KEY_WARNING, state.warning)
    }

    private fun restoreState(bundle: Bundle): CalculatorState {
        val figures = bundle.getStringArray(KEY_TERM_FIGURES).orEmpty()
        val ops = bundle.getStringArray(KEY_TERM_OPS).orEmpty()
        val terms = figures.zip(ops).mapNotNull { (fig, opName) ->
            runCatching { Term(fig, Operator.valueOf(opName)) }.getOrNull()
        }
        return CalculatorState(
            terms = terms,
            current = bundle.getString(KEY_CURRENT).orEmpty(),
            resultExpression = bundle.getString(KEY_RESULT_EXPR),
            resultRaw = bundle.getString(KEY_RESULT_RAW),
            warning = bundle.getString(KEY_WARNING),
        )
    }

    private companion object {
        const val KEY_TERM_FIGURES = "term_figures"
        const val KEY_TERM_OPS = "term_ops"
        const val KEY_CURRENT = "current"
        const val KEY_RESULT_EXPR = "result_expr"
        const val KEY_RESULT_RAW = "result_raw"
        const val KEY_WARNING = "warning"
    }
}

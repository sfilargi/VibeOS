/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calculator

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Immutable state of the VibeOS v5 Calculator.
 *
 * Stores the current expression string (using display glyphs `÷`, `×`, `−`, `+`),
 * whether the expression is a committed result from `=`, and any arithmetic error
 * reported when `=` was pressed.
 */
data class CalculatorState(
    val expression: String = "",
    val justEvaluated: Boolean = false,
    val warning: String? = null,
) {
    val isEmpty: Boolean
        get() = expression.isEmpty() && warning == null

    val isError: Boolean
        get() = warning != null

    /** Primary display text: the expression being edited, or `"0"` when empty. */
    val displayExpression: String
        get() = expression.ifEmpty { "0" }

    /**
     * Live preview shown below the expression (e.g. `"= 84"` for `"12×(3+4)"`).
     * Empty when the expression has no binary operator, was just committed via `=`,
     * is incomplete/invalid syntax, or has an active warning.
     */
    val preview: String
        get() {
            if (warning != null || justEvaluated || expression.isEmpty()) return ""
            if (!expression.any { it in CalculatorEngine.OPERATOR_CHARS }) return ""
            val outcome = CalculatorEngine.evaluate(expression)
            if (outcome !is EvalOutcome.Value) return ""
            val formatted = CalculatorEngine.formatResult(outcome.value)
            if (formatted == expression) return ""
            return "= $formatted"
        }
}

/** Result of evaluating a calculator expression with exact [BigDecimal] arithmetic. */
sealed interface EvalOutcome {
    data class Value(val value: BigDecimal) : EvalOutcome
    data class Error(val message: String) : EvalOutcome
    data object Incomplete : EvalOutcome
}

/**
 * Pure, exact [BigDecimal] expression calculator engine.
 *
 * Supports `+`, `−`, `×`, `÷`, nested parentheses `(` `)`, unary `+`/`−`,
 * standard operator precedence, exact decimal arithmetic, live preview evaluation,
 * and explicit divide-by-zero / overflow / underflow reporting.
 */
object CalculatorEngine {

    const val MAX_EXPRESSION_LENGTH = 160
    const val MINUS_SIGN = "−"
    const val OPERATOR_CHARS = "÷×−+"
    const val DIVIDE_BY_ZERO_WARNING = "Cannot divide by 0."
    const val OVERFLOW_WARNING = "Result is too large."
    const val UNDERFLOW_WARNING = "Result is too small."

    private const val MAX_LARGE_FRACTION_SCALE = 12
    private val DIVIDE_CONTEXT = MathContext(15, RoundingMode.HALF_UP)
    private val DISPLAY_CONTEXT = MathContext(12, RoundingMode.HALF_UP)

    fun press(state: CalculatorState, key: String): CalculatorState = when (key) {
        "C" -> clear()
        "⌫" -> erase(state)
        "=" -> equals(state)
        "." -> decimalPoint(state)
        "(" -> openParen(state)
        ")" -> closeParen(state)
        "÷", "×", "−", "+", "-", "*", "/" -> operator(state, normalizeOperatorChar(key[0]))
        else -> if (key.length == 1 && key[0] in '0'..'9') digit(state, key[0]) else state
    }

    fun clear(): CalculatorState = CalculatorState()

    fun erase(state: CalculatorState): CalculatorState {
        if (state.expression.isEmpty()) {
            return if (state.warning != null) CalculatorState() else state
        }
        return CalculatorState(
            expression = state.expression.dropLast(1),
            justEvaluated = false,
            warning = null,
        )
    }

    fun digit(state: CalculatorState, d: Char): CalculatorState {
        require(d in '0'..'9') { "Expected ASCII digit, got '$d'" }

        if (state.justEvaluated || state.isError) {
            return CalculatorState(expression = d.toString())
        }

        val expr = state.expression
        val token = trailingNumberToken(expr)
        if (token == "0") {
            if (d == '0') return state
            return CalculatorState(expression = expr.dropLast(1) + d)
        }
        if (expr.length >= MAX_EXPRESSION_LENGTH) return state
        return CalculatorState(expression = expr + d)
    }

    fun decimalPoint(state: CalculatorState): CalculatorState {
        if (state.justEvaluated || state.isError) {
            return CalculatorState(expression = "0.")
        }

        val expr = state.expression
        val token = trailingNumberToken(expr)
        if (token.contains('.')) return state

        val addition = if (token.isEmpty()) {
            if (expr.endsWith(')')) return state
            "0."
        } else {
            "."
        }
        if (expr.length + addition.length > MAX_EXPRESSION_LENGTH) return state
        return CalculatorState(expression = expr + addition)
    }

    fun openParen(state: CalculatorState): CalculatorState {
        if (state.justEvaluated || state.isError) {
            return CalculatorState(expression = "(")
        }
        if (state.expression.length >= MAX_EXPRESSION_LENGTH) return state
        return CalculatorState(expression = state.expression + "(")
    }

    fun closeParen(state: CalculatorState): CalculatorState {
        if (state.isError) return state
        if (state.expression.length >= MAX_EXPRESSION_LENGTH) return state
        return CalculatorState(expression = state.expression + ")", justEvaluated = false)
    }

    fun operator(state: CalculatorState, opChar: Char): CalculatorState {
        val op = normalizeOperatorChar(opChar)
        if (state.isError) return state

        val expr = state.expression
        if (expr.isEmpty()) {
            return if (op == '−') {
                CalculatorState(expression = "−")
            } else {
                CalculatorState(expression = "0$op")
            }
        }

        val last = expr.last()
        if (last in OPERATOR_CHARS) {
            // Allow unary minus immediately after × or ÷ (e.g. "5×−2").
            if (op == '−' && (last == '×' || last == '÷')) {
                if (expr.length >= MAX_EXPRESSION_LENGTH) return state
                return CalculatorState(expression = expr + op, justEvaluated = false)
            }
            // Do not replace a bare leading unary minus with a binary operator.
            if (expr == "−") {
                return if (op == '−') state else state
            }
            // If the expression ends with e.g. "×−" and user presses "+", replace both with "+".
            if (expr.length >= 2 && last == '−' && expr[expr.length - 2] in "×÷") {
                return CalculatorState(expression = expr.dropLast(2) + op, justEvaluated = false)
            }
            // Do not replace unary minus right after '(' with a non-minus operator.
            if (expr.length >= 2 && last == '−' && expr[expr.length - 2] == '(') {
                return state
            }
            return CalculatorState(expression = expr.dropLast(1) + op, justEvaluated = false)
        }

        if (last == '(' && op != '−') {
            return state
        }

        if (expr.length >= MAX_EXPRESSION_LENGTH) return state
        return CalculatorState(expression = expr + op, justEvaluated = false)
    }

    fun equals(state: CalculatorState): CalculatorState {
        if (state.expression.isEmpty()) return state
        return when (val outcome = evaluate(state.expression)) {
            is EvalOutcome.Value -> CalculatorState(
                expression = formatResult(outcome.value),
                justEvaluated = true,
                warning = null,
            )
            is EvalOutcome.Error -> state.copy(
                justEvaluated = false,
                warning = outcome.message,
            )
            EvalOutcome.Incomplete -> state
        }
    }

    /**
     * Parses and evaluates [expression] with exact [BigDecimal] arithmetic.
     * Returns [EvalOutcome.Incomplete] for empty or syntactically incomplete input,
     * [EvalOutcome.Error] for divide-by-zero / overflow / underflow, and
     * [EvalOutcome.Value] for a finite exact value.
     */
    fun evaluate(expression: String): EvalOutcome {
        if (expression.isBlank()) return EvalOutcome.Incomplete
        val parser = BigDecimalParser(expression)
        return parser.parse()
    }

    /** Formats a finite [BigDecimal] result using Unicode minus (`−`) and bounded display precision. */
    fun formatResult(value: BigDecimal): String {
        if (value.compareTo(BigDecimal.ZERO) == 0) return "0"
        val stripped = value.stripTrailingZeros()
        val rounded = if (stripped.precision() > DISPLAY_CONTEXT.precision && stripped.scale() > 0) {
            val intDigits = (stripped.precision() - stripped.scale()).coerceAtLeast(0)
            if (intDigits < DISPLAY_CONTEXT.precision) {
                stripped.round(DISPLAY_CONTEXT).stripTrailingZeros()
            } else {
                val targetScale = minOf(stripped.scale(), MAX_LARGE_FRACTION_SCALE)
                stripped.setScale(targetScale, RoundingMode.HALF_UP).stripTrailingZeros()
            }
        } else {
            stripped
        }
        if (rounded.compareTo(BigDecimal.ZERO) == 0) return "0"
        val plain = rounded.toPlainString()
        return if (plain.startsWith('-')) MINUS_SIGN + plain.substring(1) else plain
    }

    private fun normalizeOperatorChar(c: Char): Char = when (c) {
        '/' -> '÷'
        '*' -> '×'
        '-' -> '−'
        else -> c
    }

    private fun trailingNumberToken(expr: String): String {
        var i = expr.length
        while (i > 0 && (expr[i - 1] in '0'..'9' || expr[i - 1] == '.')) {
            i--
        }
        return expr.substring(i)
    }

    private fun rangeError(value: BigDecimal): String? {
        if (value.compareTo(BigDecimal.ZERO) == 0) return null
        val mag = value.precision() - value.scale()
        return when {
            mag > 100 -> OVERFLOW_WARNING
            mag < -100 || value.scale() > 100 -> UNDERFLOW_WARNING
            else -> null
        }
    }

    /**
     * Recursive-descent parser for exact [BigDecimal] arithmetic:
     *   expr       := additive EOF
     *   additive   := multiplicative (('+' | '−') multiplicative)*
     *   multiplicative := unary (('×' | '÷') unary)*
     *   unary      := ('+' | '−') unary | primary
     *   primary    := '(' additive ')' | number
     */
    private class BigDecimalParser(raw: String) {
        private val src: String = raw
            .replace('÷', '/')
            .replace('×', '*')
            .replace('−', '-')
        private var pos = 0

        private class SyntaxFailure : Exception()
        private class MathFailure(val reason: String) : Exception()

        fun parse(): EvalOutcome = try {
            val result = parseAdditive()
            if (peek() != END) throw SyntaxFailure()
            rangeError(result)?.let { throw MathFailure(it) }
            EvalOutcome.Value(result)
        } catch (e: MathFailure) {
            EvalOutcome.Error(e.reason)
        } catch (_: SyntaxFailure) {
            EvalOutcome.Incomplete
        } catch (_: NumberFormatException) {
            EvalOutcome.Incomplete
        }

        private fun peek(): Char {
            while (pos < src.length && src[pos] == ' ') pos++
            return if (pos < src.length) src[pos] else END
        }

        private fun parseAdditive(): BigDecimal {
            var left = parseMultiplicative()
            while (true) {
                when (val op = peek()) {
                    '+', '-' -> {
                        pos++
                        val right = parseMultiplicative()
                        left = if (op == '+') left.add(right) else left.subtract(right)
                        rangeError(left)?.let { throw MathFailure(it) }
                    }
                    else -> return left
                }
            }
        }

        private fun parseMultiplicative(): BigDecimal {
            var left = parseUnary()
            while (true) {
                when (val op = peek()) {
                    '*' -> {
                        pos++
                        val right = parseUnary()
                        left = left.multiply(right)
                        rangeError(left)?.let { throw MathFailure(it) }
                    }
                    '/' -> {
                        pos++
                        val right = parseUnary()
                        if (right.compareTo(BigDecimal.ZERO) == 0) {
                            throw MathFailure(DIVIDE_BY_ZERO_WARNING)
                        }
                        left = left.divide(right, DIVIDE_CONTEXT)
                        rangeError(left)?.let { throw MathFailure(it) }
                    }
                    else -> return left
                }
            }
        }

        private fun parseUnary(): BigDecimal {
            return when (val c = peek()) {
                '+' -> {
                    pos++
                    parseUnary()
                }
                '-' -> {
                    pos++
                    parseUnary().negate()
                }
                else -> parsePrimary()
            }
        }

        private fun parsePrimary(): BigDecimal = when (peek()) {
            '(' -> {
                pos++
                val v = parseAdditive()
                if (peek() != ')') throw SyntaxFailure()
                pos++
                v
            }
            in '0'..'9', '.' -> parseNumber()
            else -> throw SyntaxFailure()
        }

        private fun parseNumber(): BigDecimal {
            val start = pos
            var hasDigit = false
            var hasDot = false
            while (pos < src.length) {
                val c = src[pos]
                when {
                    c in '0'..'9' -> {
                        hasDigit = true
                        pos++
                    }
                    c == '.' && !hasDot -> {
                        hasDot = true
                        pos++
                    }
                    else -> break
                }
            }
            if (!hasDigit) throw SyntaxFailure()
            // Reject a second decimal point immediately following the number (e.g. "1.2.3").
            if (pos < src.length && src[pos] == '.') throw SyntaxFailure()
            val text = src.substring(start, pos)
            return BigDecimal(text)
        }

        private companion object {
            const val END = '\u0000'
        }
    }
}

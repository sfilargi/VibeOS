/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calculator

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * The four arithmetic operators in Braun ET 66 top-to-bottom column order.
 */
enum class Operator(val symbol: String, val spokenName: String) {
    DIVIDE("÷", "Divide"),
    MULTIPLY("×", "Multiply"),
    SUBTRACT("−", "Subtract"),
    ADD("+", "Add"),
}

/**
 * A committed operand and its following operator in an expression awaiting '='.
 */
data class Term(
    val rawFigure: String,
    val operator: Operator,
)

/**
 * Immutable state of the RamsOS Calculator.
 *
 * Nothing is evaluated before '=' is pressed, and typed figures keep their exact
 * characters (including trailing zeroes such as "184.60" and "2 485.60").
 */
data class CalculatorState(
    val terms: List<Term> = emptyList(),
    val current: String = "",
    val resultExpression: String? = null,
    val resultRaw: String? = null,
    val warning: String? = null,
) {
    val isEmpty: Boolean
        get() = terms.isEmpty() && current.isEmpty() && resultRaw == null && warning == null

    val isResult: Boolean
        get() = resultRaw != null

    val isError: Boolean
        get() = warning != null

    /** True when there is something on screen to clear. */
    val canClear: Boolean
        get() = !isEmpty

    /** True when Erase has something to step back or remove. */
    val canErase: Boolean
        get() = !isEmpty

    /** True only when an operator and a right-hand operand are ready to evaluate. */
    val equalsReady: Boolean
        get() = terms.isNotEmpty() && current.isNotEmpty() && resultRaw == null && warning == null

    /** Upper expression line (28 sp QuietInk), or null when no operator has been entered. */
    val sumLine: String?
        get() = when {
            resultExpression != null -> resultExpression
            terms.isNotEmpty() -> CalculatorFormatting.formatTerms(terms)
            else -> null
        }

    /** Primary figure line (64 sp Light), or null while showing an error warning. */
    val figureLine: String?
        get() = when {
            warning != null -> null
            resultRaw != null -> CalculatorFormatting.formatFigure(resultRaw)
            current.isNotEmpty() -> CalculatorFormatting.formatFigure(current)
            else -> "0"
        }

    /** False when displaying the placeholder "0" in QuietInk before any figure is typed. */
    val isTyped: Boolean
        get() = when {
            warning != null -> false
            resultRaw != null -> true
            current.isNotEmpty() -> true
            else -> false
        }
}

/**
 * Pure, exact [BigDecimal] calculator state machine.
 */
object CalculatorEngine {

    const val MAX_DIGITS = 15
    const val DIVIDE_BY_ZERO_WARNING = "Cannot divide by 0."
    const val OVERFLOW_WARNING = "Result is too large."
    const val UNDERFLOW_WARNING = "Result is too small."

    private const val MAX_LARGE_FRACTION_SCALE = 12
    private val DIVIDE_CONTEXT = MathContext(15, RoundingMode.HALF_UP)
    private val DISPLAY_CONTEXT = MathContext(12, RoundingMode.HALF_UP)

    fun digit(state: CalculatorState, d: Char): CalculatorState {
        require(d in '0'..'9') { "Expected ASCII digit, got '$d'" }

        // Typing a digit after a result or error starts a fresh calculation.
        val base = if (state.isResult || state.isError) CalculatorState() else state
        val cur = base.current

        val next = when {
            cur.isEmpty() -> d.toString()
            cur == "0" -> if (d == '0') "0" else d.toString()
            cur == "-0" -> if (d == '0') "-0" else "-$d"
            cur == "-" -> "-$d"
            countDigits(cur) >= MAX_DIGITS -> cur
            else -> cur + d
        }
        return base.copy(current = next)
    }

    fun decimalPoint(state: CalculatorState): CalculatorState {
        val base = if (state.isResult || state.isError) CalculatorState() else state
        val cur = base.current
        if (cur.contains('.')) return base

        val next = when {
            cur.isEmpty() -> "0."
            cur == "-" -> "-0."
            else -> "$cur."
        }
        return base.copy(current = next)
    }

    fun operator(state: CalculatorState, op: Operator): CalculatorState {
        // After an error, require Clear, Erase, or a new figure.
        if (state.isError) return state

        // Continue from a previous result.
        if (state.isResult) {
            val raw = state.resultRaw ?: return state
            return CalculatorState(
                terms = listOf(Term(rawFigure = raw, operator = op)),
                current = "",
            )
        }

        // Pressing an operator from empty uses 0 as the left-hand operand (e.g. 0 − 5).
        if (state.isEmpty) {
            return CalculatorState(
                terms = listOf(Term(rawFigure = "0", operator = op)),
                current = "",
            )
        }

        // Pressing an operator immediately after another operator replaces it.
        if (state.current.isEmpty() && state.terms.isNotEmpty()) {
            val updated = state.terms.dropLast(1) + state.terms.last().copy(operator = op)
            return state.copy(terms = updated)
        }

        val committed = normalizeCommittedFigure(state.current)
        return state.copy(
            terms = state.terms + Term(rawFigure = committed, operator = op),
            current = "",
        )
    }

    fun erase(state: CalculatorState): CalculatorState {
        if (state.isEmpty) return state

        // After an error, step back to the expression before the offending operand so the user can fix it.
        if (state.isError) {
            return CalculatorState(terms = state.terms, current = "")
        }

        // After a closed result, Erase clears back to empty.
        if (state.isResult) {
            return CalculatorState()
        }

        if (state.current.isNotEmpty()) {
            val shortened = state.current.dropLast(1)
            return state.copy(current = if (shortened == "-") "" else shortened)
        }

        // Current is empty and terms is non-empty: remove the trailing operator and restore its operand.
        val last = state.terms.last()
        return state.copy(
            terms = state.terms.dropLast(1),
            current = last.rawFigure,
        )
    }

    fun clear(): CalculatorState = CalculatorState()

    fun equals(state: CalculatorState): CalculatorState {
        if (!state.equalsReady) return state

        val finalFigure = normalizeCommittedFigure(state.current)
        val expression = "${CalculatorFormatting.formatTerms(state.terms)} ${CalculatorFormatting.formatFigure(finalFigure)} ="

        val outcome = evaluate(state.terms, finalFigure)
        return when (outcome) {
            is EvalOutcome.Value -> CalculatorState(
                terms = emptyList(),
                current = "",
                resultExpression = expression,
                resultRaw = formatResultRaw(outcome.value),
                warning = null,
            )
            is EvalOutcome.Error -> CalculatorState(
                terms = state.terms,
                current = "",
                resultExpression = expression,
                resultRaw = null,
                warning = outcome.message,
            )
        }
    }

    private sealed interface EvalOutcome {
        data class Value(val value: BigDecimal) : EvalOutcome
        data class Error(val message: String) : EvalOutcome
    }

    private fun evaluate(terms: List<Term>, finalFigure: String): EvalOutcome {
        // Build parallel lists of operands and operators.
        val values = ArrayList<BigDecimal>(terms.size + 1)
        val ops = ArrayList<Operator>(terms.size)
        try {
            for (term in terms) {
                values.add(BigDecimal(term.rawFigure))
                ops.add(term.operator)
            }
            values.add(BigDecimal(finalFigure))
        } catch (_: NumberFormatException) {
            return EvalOutcome.Error(OVERFLOW_WARNING)
        }

        // Pass 1: evaluate × and ÷ left-to-right.
        val reducedValues = ArrayList<BigDecimal>(values.size)
        val reducedOps = ArrayList<Operator>(ops.size)
        reducedValues.add(values[0])

        for (i in ops.indices) {
            val op = ops[i]
            val rhs = values[i + 1]
            when (op) {
                Operator.MULTIPLY -> {
                    val lhs = reducedValues.removeAt(reducedValues.lastIndex)
                    val product = lhs.multiply(rhs)
                    rangeError(product)?.let { return EvalOutcome.Error(it) }
                    reducedValues.add(product)
                }
                Operator.DIVIDE -> {
                    if (rhs.compareTo(BigDecimal.ZERO) == 0) {
                        return EvalOutcome.Error(DIVIDE_BY_ZERO_WARNING)
                    }
                    val lhs = reducedValues.removeAt(reducedValues.lastIndex)
                    val quotient = lhs.divide(rhs, DIVIDE_CONTEXT)
                    rangeError(quotient)?.let { return EvalOutcome.Error(it) }
                    reducedValues.add(quotient)
                }
                Operator.ADD, Operator.SUBTRACT -> {
                    reducedOps.add(op)
                    reducedValues.add(rhs)
                }
            }
        }

        // Pass 2: evaluate + and − left-to-right.
        var acc = reducedValues[0]
        for (i in reducedOps.indices) {
            val rhs = reducedValues[i + 1]
            acc = when (reducedOps[i]) {
                Operator.ADD -> acc.add(rhs)
                Operator.SUBTRACT -> acc.subtract(rhs)
                Operator.MULTIPLY, Operator.DIVIDE -> acc
            }
            rangeError(acc)?.let { return EvalOutcome.Error(it) }
        }

        return EvalOutcome.Value(acc)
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

    private fun formatResultRaw(value: BigDecimal): String {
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
        return if (rounded.compareTo(BigDecimal.ZERO) == 0) "0" else rounded.toPlainString()
    }

    private fun normalizeCommittedFigure(raw: String): String {
        val trimmed = if (raw.endsWith('.')) raw.dropLast(1) else raw
        return if (trimmed.isEmpty() || trimmed == "-") "0" else trimmed
    }

    private fun countDigits(raw: String): Int = raw.count { it in '0'..'9' }
}

/**
 * Display formatting helpers: space-grouped thousands ("2 485.60") and Unicode minus ("−").
 */
object CalculatorFormatting {

    const val MINUS_SIGN = "−"

    fun formatTerms(terms: List<Term>): String =
        terms.joinToString(" ") { term ->
            "${formatFigure(term.rawFigure)} ${term.operator.symbol}"
        }

    /**
     * Groups integer digits in threes with ASCII spaces while preserving decimal points
     * and trailing zeroes verbatim as typed (e.g. "2485.60" -> "2 485.60", "184.60" -> "184.60").
     */
    fun formatFigure(raw: String): String {
        if (raw.isEmpty()) return "0"
        val negative = raw.startsWith('-') || raw.startsWith(MINUS_SIGN)
        val unsigned = when {
            raw.startsWith('-') -> raw.substring(1)
            raw.startsWith(MINUS_SIGN) -> raw.substring(MINUS_SIGN.length)
            else -> raw
        }

        val dotIndex = unsigned.indexOf('.')
        val intPart = if (dotIndex >= 0) unsigned.substring(0, dotIndex) else unsigned
        val fracPart = if (dotIndex >= 0) unsigned.substring(dotIndex) else ""

        val groupedInt = groupThousands(intPart)
        return if (negative && (groupedInt != "0" || fracPart.isNotEmpty())) {
            "$MINUS_SIGN$groupedInt$fracPart"
        } else {
            "$groupedInt$fracPart"
        }
    }

    private fun groupThousands(digits: String): String {
        if (digits.length <= 3) return digits
        val sb = StringBuilder(digits.length + digits.length / 3)
        val firstGroup = digits.length % 3
        if (firstGroup > 0) {
            sb.append(digits, 0, firstGroup)
        }
        var i = firstGroup
        while (i < digits.length) {
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(digits, i, i + 3)
            i += 3
        }
        return sb.toString()
    }
}

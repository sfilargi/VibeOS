/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorEngineTest {

    private fun enter(initial: CalculatorState = CalculatorState(), input: String): CalculatorState {
        var s = initial
        for (ch in input) {
            s = when (ch) {
                in '0'..'9' -> CalculatorEngine.digit(s, ch)
                '.' -> CalculatorEngine.decimalPoint(s)
                '+' -> CalculatorEngine.operator(s, Operator.ADD)
                '-', '−' -> CalculatorEngine.operator(s, Operator.SUBTRACT)
                '*', '×' -> CalculatorEngine.operator(s, Operator.MULTIPLY)
                '/', '÷' -> CalculatorEngine.operator(s, Operator.DIVIDE)
                '=' -> CalculatorEngine.equals(s)
                'C' -> CalculatorEngine.clear()
                'E' -> CalculatorEngine.erase(s)
                ' ' -> s
                else -> error("Unexpected token '$ch'")
            }
        }
        return s
    }

    @Test
    fun emptyStateMatchesMockup() {
        val s = CalculatorState()
        assertTrue(s.isEmpty)
        assertNull(s.sumLine)
        assertEquals("0", s.figureLine)
        assertFalse(s.isTyped)
        assertNull(s.warning)
        assertFalse(s.canClear)
        assertFalse(s.equalsReady)
    }

    @Test
    fun exactDecimalPrecisionZeroPointOnePlusZeroPointTwo() {
        val s = enter(input = "0.1 + 0.2 =")
        assertEquals("0.1 + 0.2 =", s.sumLine)
        assertEquals("0.3", s.figureLine)
        assertTrue(s.isResult)
        assertTrue(s.canClear)
        assertFalse(s.equalsReady)
    }

    @Test
    fun trailingZeroRetentionAndThousandsGrouping() {
        val fig = enter(input = "2485.60")
        assertNull(fig.sumLine)
        assertEquals("2 485.60", fig.figureLine)
        assertTrue(fig.isTyped)
        assertTrue(fig.canClear)
        assertFalse(fig.equalsReady)

        val exact = enter(input = "184.60")
        assertEquals("184.60", exact.figureLine)

        val sum = enter(fig, "÷ 4")
        assertEquals("2 485.60 ÷", sum.sumLine)
        assertEquals("4", sum.figureLine)
        assertTrue(sum.equalsReady)

        val res = CalculatorEngine.equals(sum)
        assertEquals("2 485.60 ÷ 4 =", res.sumLine)
        assertEquals("621.4", res.figureLine)
        assertFalse(res.equalsReady)
    }

    @Test
    fun nothingEvaluatedBeforeEquals() {
        val s = enter(input = "2 + 3 × 4")
        assertEquals("2 + 3 ×", s.sumLine)
        assertEquals("4", s.figureLine)
        assertTrue(s.equalsReady)
        assertFalse(s.isResult)

        // Standard precedence applied only when '=' is pressed: 2 + (3 * 4) = 14
        val res = CalculatorEngine.equals(s)
        assertEquals("2 + 3 × 4 =", res.sumLine)
        assertEquals("14", res.figureLine)
    }

    @Test
    fun divideByZeroAndRecovery() {
        val err = enter(input = "2485.60 ÷ 0 =")
        assertTrue(err.isError)
        assertEquals("2 485.60 ÷ 0 =", err.sumLine)
        assertNull(err.figureLine)
        assertEquals(CalculatorEngine.DIVIDE_BY_ZERO_WARNING, err.warning)
        assertTrue(err.canClear)
        assertFalse(err.equalsReady)

        // Recovery via Erase steps back to "2 485.60 ÷" so user can enter a valid divisor
        val afterErase = CalculatorEngine.erase(err)
        assertFalse(afterErase.isError)
        assertEquals("2 485.60 ÷", afterErase.sumLine)
        assertEquals("0", afterErase.figureLine)
        assertFalse(afterErase.isTyped)
        val recovered = enter(afterErase, "4 =")
        assertEquals("621.4", recovered.figureLine)

        // Recovery via typing a new digit starts a fresh calculation
        val fresh = enter(err, "7")
        assertFalse(fresh.isError)
        assertNull(fresh.sumLine)
        assertEquals("7", fresh.figureLine)

        // Recovery via Clear returns to empty
        val cleared = CalculatorEngine.clear()
        assertTrue(cleared.isEmpty)
        assertEquals("0", cleared.figureLine)
        assertFalse(cleared.isTyped)
    }

    @Test
    fun operatorReplacementAndChainingFromResult() {
        val replaced = enter(input = "12 + × 3 =")
        assertEquals("12 × 3 =", replaced.sumLine)
        assertEquals("36", replaced.figureLine)

        val continued = enter(replaced, "+ 4 =")
        assertEquals("36 + 4 =", continued.sumLine)
        assertEquals("40", continued.figureLine)
    }

    @Test
    fun leadingZeroAndMultipleDecimalPoints() {
        val zeros = enter(input = "000")
        assertEquals("0", zeros.figureLine)
        assertTrue(zeros.isTyped)

        val replacedZero = enter(zeros, "5")
        assertEquals("5", replacedZero.figureLine)

        val dotFirst = enter(input = ".5")
        assertEquals("0.5", dotFirst.figureLine)

        val doubleDot = enter(input = "1.2.3")
        assertEquals("1.23", doubleDot.figureLine)
    }

    @Test
    fun negativeResultsAndZeroNormalization() {
        val neg = enter(input = "5 − 12 =")
        assertEquals("−7", neg.figureLine)

        val backToPos = enter(neg, "+ 10 =")
        assertEquals("−7 + 10 =", backToPos.sumLine)
        assertEquals("3", backToPos.figureLine)

        val zero = enter(input = "0.50 − 0.5 =")
        assertEquals("0", zero.figureLine)
    }

    @Test
    fun eraseStepsBackThroughCurrentAndOperator() {
        val s1 = enter(input = "12 + 34")
        val s2 = CalculatorEngine.erase(s1)
        assertEquals("3", s2.figureLine)
        assertTrue(s2.equalsReady)

        val s3 = CalculatorEngine.erase(s2)
        assertEquals("0", s3.figureLine)
        assertFalse(s3.isTyped)
        assertFalse(s3.equalsReady)
        assertEquals("12 +", s3.sumLine)

        val s4 = CalculatorEngine.erase(s3)
        assertNull(s4.sumLine)
        assertEquals("12", s4.figureLine)

        val s5 = enter(s4, "E E")
        assertTrue(s5.isEmpty)
        assertFalse(s5.canClear)
    }

    @Test
    fun repeatingDecimalIsBoundedCleanly() {
        val s = enter(input = "1 ÷ 3 =")
        assertEquals("0.333333333333", s.figureLine)
    }

    @Test
    fun formatFigureGroupsLargeNumbers() {
        assertEquals("1 000 000", CalculatorFormatting.formatFigure("1000000"))
        assertEquals("−12 345.670", CalculatorFormatting.formatFigure("-12345.670"))
        assertEquals("0.", CalculatorFormatting.formatFigure("0."))
    }

    @Test
    fun largeIntegerPlusDecimalDoesNotCorruptIntegerDigits() {
        val s = enter(input = "123456789012345 + 0.1 =")
        assertEquals("123 456 789 012 345.1", s.figureLine)
        assertNull(s.warning)

        val s2 = enter(input = "123456789012 + 0.5 =")
        assertEquals("123 456 789 012.5", s2.figureLine)
        assertNull(s2.warning)
    }

    @Test
    fun erasingNegativeResultClearsBareMinusAndAllowsChaining() {
        val erased = enter(input = "5 − 12 = + E E")
        assertTrue(erased.isEmpty)
        assertEquals("0", erased.figureLine)

        val chained = enter(erased, "+ 3 =")
        assertNull(chained.warning)
        assertEquals("3", chained.figureLine)

        // Erasing a multi-digit negative number never leaves "-05" when replacing leading zero.
        val negZeroState = CalculatorState(current = "-0")
        val replaced = CalculatorEngine.digit(negZeroState, '5')
        assertEquals("-5", replaced.current)
    }

    @Test
    fun overflowAndUnderflowReportDistinctWarnings() {
        var big = enter(input = "100000000000000 × 100000000000000 =")
        repeat(7) {
            if (!big.isError) {
                big = enter(big, "× 100000000000000 =")
            }
        }
        assertTrue(big.isError)
        assertEquals(CalculatorEngine.OVERFLOW_WARNING, big.warning)

        var tiny = enter(input = "0.0000000000001 × 0.0000000000001 =")
        repeat(8) {
            if (!tiny.isError) {
                tiny = enter(tiny, "× 0.0000000000001 =")
            }
        }
        assertTrue(tiny.isError)
        assertEquals(CalculatorEngine.UNDERFLOW_WARNING, tiny.warning)
    }
}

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
            if (ch == ' ') continue
            s = when (ch) {
                'E' -> CalculatorEngine.erase(s)
                else -> CalculatorEngine.press(s, ch.toString())
            }
        }
        return s
    }

    @Test
    fun emptyStateDefaultsToZeroAndBlankPreview() {
        val s = CalculatorState()
        assertTrue(s.isEmpty)
        assertEquals("0", s.displayExpression)
        assertEquals("", s.preview)
        assertNull(s.warning)
    }

    @Test
    fun mockupExpressionEvaluatesLivePreviewAndEquals() {
        val s = enter(input = "12×(3+4)")
        assertEquals("12×(3+4)", s.displayExpression)
        assertEquals("= 84", s.preview)
        assertNull(s.warning)

        val evaluated = CalculatorEngine.equals(s)
        assertEquals("84", evaluated.displayExpression)
        assertEquals("", evaluated.preview)
        assertTrue(evaluated.justEvaluated)
        assertNull(evaluated.warning)
    }

    @Test
    fun exactDecimalPrecisionZeroPointOnePlusZeroPointTwo() {
        val typing = enter(input = "0.1+0.2")
        assertEquals("0.1+0.2", typing.displayExpression)
        assertEquals("= 0.3", typing.preview)

        val res = CalculatorEngine.equals(typing)
        assertEquals("0.3", res.displayExpression)
        assertEquals("", res.preview)
        assertTrue(res.justEvaluated)
    }

    @Test
    fun operatorPrecedenceAndNestedParentheses() {
        val prec = enter(input = "2+3×4")
        assertEquals("= 14", prec.preview)
        assertEquals("14", CalculatorEngine.equals(prec).displayExpression)

        val grouped = enter(input = "(2+3)×4")
        assertEquals("= 20", grouped.preview)
        assertEquals("20", CalculatorEngine.equals(grouped).displayExpression)

        val nested = enter(input = "((1+2)×(3+4))+5=")
        assertEquals("26", nested.displayExpression)
    }

    @Test
    fun divideByZeroReportsWarningOnEqualsAndRecovers() {
        // While typing "2485.60÷0" (user might continue with ".5"), preview is blank, no warning yet.
        val typingZero = enter(input = "2485.60÷0")
        assertFalse(typingZero.isError)
        assertEquals("", typingZero.preview)

        // Continuing with ".5" evaluates cleanly.
        val half = enter(typingZero, ".5")
        assertEquals("= 4971.2", half.preview)

        // Pressing '=' on "2485.60÷0" reports explicit divide-by-zero warning.
        val err = CalculatorEngine.equals(typingZero)
        assertTrue(err.isError)
        assertEquals(CalculatorEngine.DIVIDE_BY_ZERO_WARNING, err.warning)
        assertEquals("", err.preview)

        // Recovery via Erase drops '0' so the user can enter a valid divisor.
        val afterErase = CalculatorEngine.erase(err)
        assertFalse(afterErase.isError)
        assertEquals("2485.60÷", afterErase.displayExpression)
        val recovered = enter(afterErase, "4=")
        assertEquals("621.4", recovered.displayExpression)

        // Recovery via typing a new digit starts a fresh calculation.
        val fresh = enter(err, "7")
        assertFalse(fresh.isError)
        assertEquals("7", fresh.displayExpression)

        // Recovery via Clear returns to empty.
        val cleared = CalculatorEngine.clear()
        assertTrue(cleared.isEmpty)
        assertEquals("0", cleared.displayExpression)
    }

    @Test
    fun operatorReplacementAndChainingFromResult() {
        val replaced = enter(input = "12+×3=")
        assertEquals("36", replaced.displayExpression)

        // Pressing an operator after '=' chains from the result.
        val continued = enter(replaced, "+4=")
        assertEquals("40", continued.displayExpression)

        // Pressing a digit after '=' starts a fresh expression.
        val fresh = enter(continued, "9")
        assertEquals("9", fresh.displayExpression)
        assertFalse(fresh.justEvaluated)
    }

    @Test
    fun leadingZeroAndMultipleDecimalPoints() {
        val zeros = enter(input = "000")
        assertEquals("0", zeros.displayExpression)

        val replacedZero = enter(zeros, "5")
        assertEquals("5", replacedZero.displayExpression)

        val dotFirst = enter(input = ".5")
        assertEquals("0.5", dotFirst.displayExpression)

        val doubleDot = enter(input = "1.2.3")
        assertEquals("1.23", doubleDot.displayExpression)
    }

    @Test
    fun negativeNumbersUnaryMinusAndZeroNormalization() {
        val neg = enter(input = "5−12=")
        assertEquals("−7", neg.displayExpression)
        assertEquals("", neg.preview)

        val backToPos = enter(neg, "+10=")
        assertEquals("3", backToPos.displayExpression)

        val parenNeg = enter(input = "5×(−2)=")
        assertEquals("−10", parenNeg.displayExpression)

        val mulNeg = enter(input = "5×−2=")
        assertEquals("−10", mulNeg.displayExpression)

        val zero = enter(input = "0.50−0.5=")
        assertEquals("0", zero.displayExpression)
    }

    @Test
    fun eraseStepsBackCharacterByCharacter() {
        val s1 = enter(input = "12+34")
        val s2 = CalculatorEngine.erase(s1)
        assertEquals("12+3", s2.displayExpression)
        assertEquals("= 15", s2.preview)

        val s3 = CalculatorEngine.erase(s2)
        assertEquals("12+", s3.displayExpression)
        assertEquals("", s3.preview)

        val s4 = enter(s3, "EEE")
        assertTrue(s4.isEmpty)
        assertEquals("0", s4.displayExpression)
    }

    @Test
    fun repeatingDecimalIsBoundedCleanly() {
        val s = enter(input = "1÷3=")
        assertEquals("0.333333333333", s.displayExpression)
    }

    @Test
    fun largeIntegerPlusDecimalDoesNotCorruptIntegerDigits() {
        val s = enter(input = "123456789012345+0.1=")
        assertEquals("123456789012345.1", s.displayExpression)
        assertNull(s.warning)

        val s2 = enter(input = "123456789012+0.5=")
        assertEquals("123456789012.5", s2.displayExpression)
        assertNull(s2.warning)
    }

    @Test
    fun overflowAndUnderflowReportDistinctWarnings() {
        var big = enter(input = "100000000000000×100000000000000=")
        repeat(7) {
            if (!big.isError) {
                big = enter(big, "×100000000000000=")
            }
        }
        assertTrue(big.isError)
        assertEquals(CalculatorEngine.OVERFLOW_WARNING, big.warning)

        var tiny = enter(input = "0.0000000000001×0.0000000000001=")
        repeat(8) {
            if (!tiny.isError) {
                tiny = enter(tiny, "×0.0000000000001=")
            }
        }
        assertTrue(tiny.isError)
        assertEquals(CalculatorEngine.UNDERFLOW_WARNING, tiny.warning)
    }
}

package com.vibeos.ui.screens.apps

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import java.math.BigDecimal
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow

private val Keys = listOf(
    "C", "(", ")", "÷",
    "7", "8", "9", "×",
    "4", "5", "6", "−",
    "1", "2", "3", "+",
    "0", ".", "⌫", "=",
)
private val KeyLabels = mapOf(
    "⌫" to "Delete", "÷" to "Divide", "×" to "Multiply", "−" to "Minus", "+" to "Plus", "=" to "Equals", "C" to "Clear",
)
private const val Operators = "÷×−+="
private const val Functions = "C()⌫"

/** Calculator (mockup Calculator). */
@Composable
fun CalculatorScreen(nav: Navigator) {
    var expr by rememberSaveable { mutableStateOf("12×(3+4)") }

    fun press(k: String) {
        expr = when (k) {
            "C" -> ""
            "⌫" -> expr.dropLast(1)
            "=" -> calc(expr) ?: expr
            else -> (expr + k).take(32)
        }
    }

    val result = calc(expr)
    val preview = if (result != null && expr.isNotEmpty() && expr.any { it in "÷×−+" }) "= $result" else ""

    VibeScreen {
        // Display: right-aligned, sitting on the bottom of a 220 box from 140.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 140.dp, start = 24.dp, end = 24.dp)
                .height(220.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
            horizontalAlignment = Alignment.End,
        ) {
            VibeText(
                text = expr.ifEmpty { "0" },
                style = vibeTextStyle(56.sp, FontWeight.ExtraLight, 1.1.em, tabularNumbers = true),
                textAlign = TextAlign.End,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            VibeText(
                text = preview,
                style = vibeTextStyle(24.sp, tabularNumbers = true),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.heightIn(min = 30.dp),
            )
        }
        // Keys: 4 columns, 14 apart, each 76 key centred in its cell.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 400.dp, start = 24.dp, end = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Keys.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    row.forEach { k ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            CalcKey(k, onClick = { press(k) })
                        }
                    }
                }
            }
        }
        ScreenHeader(title = "Calculator", nav = HeaderNav.home { nav.back(Route.Home) })
    }
}

/** 76 round key: "=" filled cream; operators and C ( ) ⌫ outlined cream; digits outlined at 0.45. */
@Composable
private fun CalcKey(k: String, onClick: () -> Unit) {
    val colors = VibeTheme.colors
    val equals = k == "="
    val strong = k in Operators || k in Functions
    val digit = !equals && !strong
    CircleButton(
        onClick = onClick,
        contentDescription = KeyLabels[k] ?: k,
        size = 76.dp,
        filled = equals,
        outlined = strong && !equals,
        modifier = if (digit) Modifier.border(VibeTheme.dimens.outline, colors.content.copy(alpha = 0.45f), CircleShape) else Modifier,
    ) {
        VibeText(k, vibeTextStyle(28.sp), color = if (equals) colors.onContent else colors.content)
    }
}

// ---- The mockup's calc(): the keys' text evaluated as JavaScript, `(expr)` in strict mode ----

/** The result as JavaScript's String() prints it, or null when it is not a finite number. */
private fun calc(expr: String): String? {
    val js = expr.replace('÷', '/').replace('×', '*').replace('−', '-')
    if (js.isEmpty() || !Regex("[0-9+\\-*/(). ]*").matches(js)) return null
    // The mockup runs `return (` + js + `)`, so the brackets are part of the source.
    val v = JsArithmetic("($js)").evaluate() ?: return null
    if (v.isNaN() || v.isInfinite()) return null
    return jsNumberToString(jsRound(v * 1e10) / 1e10)
}

/**
 * Evaluates the subset of JavaScript the calculator keys can type: number literals (strict
 * mode: no leading zeros), unary + and -, + - * / and ** with JS precedence, brackets,
 * comments. Anything JavaScript would reject, or that would not give a number (a call such as
 * `3(4)`, a regular expression literal), evaluates to null.
 */
private class JsArithmetic(private val src: String) {
    private class Invalid : Exception()

    private var i = 0

    fun evaluate(): Double? = try {
        val v = additive()
        if (peek() != End) throw Invalid()
        v
    } catch (e: Invalid) {
        null
    }

    /** Skips spaces and comments; the next character, or [End]. */
    private fun peek(): Char {
        while (i < src.length) {
            when {
                src[i] == ' ' -> i++
                src.startsWith("//", i) -> i = src.length
                src.startsWith("/*", i) -> {
                    val close = src.indexOf("*/", i + 2)
                    if (close < 0) throw Invalid()
                    i = close + 2
                }
                else -> return src[i]
            }
        }
        return End
    }

    private fun atPower(): Boolean = peek() == '*' && src.startsWith("**", i)

    /** Takes a + or - sign; a doubled one is ++ / --, which no number accepts. */
    private fun sign(c: Char) {
        i++
        if (i < src.length && src[i] == c) throw Invalid()
    }

    private fun additive(): Double {
        var v = multiplicative()
        while (true) {
            when (val c = peek()) {
                '+', '-' -> {
                    sign(c)
                    val r = multiplicative()
                    v = if (c == '+') v + r else v - r
                }
                else -> return v
            }
        }
    }

    private fun multiplicative(): Double {
        var v = exponent()
        while (true) {
            when {
                peek() == '*' && !atPower() -> { i++; v *= exponent() }
                peek() == '/' -> { i++; v /= exponent() }
                else -> return v
            }
        }
    }

    /** `a ** b` is right-associative; a signed base (`-2 ** 2`) is a SyntaxError. */
    private fun exponent(): Double {
        val c = peek()
        val signed = c == '+' || c == '-'
        val base = if (signed) unary() else postfix()
        if (!atPower()) return base
        if (signed) throw Invalid()
        i += 2
        return jsPow(base, exponent())
    }

    private fun unary(): Double {
        val c = peek()
        if (c != '+' && c != '-') return postfix()
        sign(c)
        val v = unary()
        return if (c == '-') -v else v
    }

    /** A number followed by `(` is a call: TypeError. */
    private fun postfix(): Double {
        val v = primary()
        if (peek() == '(') throw Invalid()
        return v
    }

    private fun primary(): Double = when (peek()) {
        '(' -> {
            i++
            val v = additive()
            if (peek() != ')') throw Invalid()
            i++
            v
        }
        in '0'..'9', '.' -> number()
        // ')', an operator, the end, or `/` starting a regular expression (never a number).
        else -> throw Invalid()
    }

    private fun number(): Double {
        val start = i
        if (src[i] == '0' && i + 1 < src.length && src[i + 1] in '0'..'9') throw Invalid()
        while (i < src.length && src[i] in '0'..'9') i++
        if (i < src.length && src[i] == '.') {
            i++
            while (i < src.length && src[i] in '0'..'9') i++
        }
        val text = src.substring(start, i)
        if (text == ".") throw Invalid()
        return text.toDouble()
    }

    private companion object {
        const val End = '\u0000'
    }
}

/** JavaScript `**`: like pow, except that ±1 to an infinite power is NaN. */
private fun jsPow(base: Double, exp: Double): Double =
    if (abs(base) == 1.0 && exp.isInfinite()) Double.NaN else base.pow(exp)

/** JavaScript Math.round: the nearest integer, halves towards +∞. */
private fun jsRound(x: Double): Double {
    val f = floor(x)
    return if (x - f >= 0.5) f + 1 else f
}

/** JavaScript Number.prototype.toString(): shortest digits, plain up to 1e21, exponent below 1e-6. */
private fun jsNumberToString(d: Double): String {
    if (d.isNaN()) return "NaN"
    if (d == 0.0) return "0"
    if (d < 0) return "-" + jsNumberToString(-d)
    if (d.isInfinite()) return "Infinity"
    val bd = BigDecimal(d.toString()).stripTrailingZeros()
    val digits = bd.unscaledValue().toString()
    val k = digits.length
    val n = k - bd.scale()
    return when {
        n in k..21 -> digits + "0".repeat(n - k)
        n in 1..21 -> digits.substring(0, n) + "." + digits.substring(n)
        n in -5..0 -> "0." + "0".repeat(-n) + digits
        else -> {
            val e = n - 1
            val mantissa = if (k == 1) digits else digits.substring(0, 1) + "." + digits.substring(1)
            mantissa + "e" + (if (e < 0) "-" else "+") + abs(e)
        }
    }
}

@VibeScreenPreview
@Composable
private fun CalculatorPreview() = PreviewFrame { CalculatorScreen(PreviewNavigator) }

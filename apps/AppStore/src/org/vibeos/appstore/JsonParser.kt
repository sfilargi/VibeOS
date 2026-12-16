/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import java.io.IOException
import java.io.Reader

/**
 * Clean-room RFC 8259 JSON parser and streaming reader with zero external dependencies so
 * F-Droid Index v2 parsing runs identically on Android, Robolectric, and pure-JVM host tests
 * without holding multi-megabyte JSON DOMs in memory.
 */
object JsonParser {

    internal const val MAX_DEPTH = 64

    fun parse(input: String): Any? {
        val reader = StringJsonReader(input)
        val value = reader.parseValue(0)
        reader.skipWhitespace()
        if (!reader.eof()) {
            throw JsonParseException("Unexpected trailing character at index ${reader.pos}")
        }
        return value
    }

    @Suppress("UNCHECKED_CAST")
    fun parseObject(input: String): Map<String, Any?> {
        val v = parse(input)
        return v as? Map<String, Any?>
            ?: throw JsonParseException("Expected JSON object at root")
    }

    class JsonParseException(message: String) : IllegalArgumentException(message)

    private class StringJsonReader(private val s: String) {
        var pos: Int = 0
        private val len: Int = s.length

        fun eof(): Boolean = pos >= len

        fun skipWhitespace() {
            while (pos < len) {
                when (s[pos]) {
                    ' ', '\t', '\r', '\n' -> pos++
                    else -> return
                }
            }
        }

        fun parseValue(depth: Int): Any? {
            if (depth > MAX_DEPTH) {
                throw JsonParseException("JSON nesting exceeds maximum depth $MAX_DEPTH")
            }
            skipWhitespace()
            if (pos >= len) throw JsonParseException("Unexpected end of JSON input")
            return when (val c = s[pos]) {
                '{' -> parseObject(depth + 1)
                '[' -> parseArray(depth + 1)
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw JsonParseException("Unexpected character '$c' at index $pos")
            }
        }

        private fun parseObject(depth: Int): Map<String, Any?> {
            pos++ // '{'
            skipWhitespace()
            val map = LinkedHashMap<String, Any?>()
            if (pos < len && s[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                if (pos >= len || s[pos] != '"') {
                    throw JsonParseException("Expected object key string at index $pos")
                }
                val key = parseString()
                skipWhitespace()
                if (pos >= len || s[pos] != ':') {
                    throw JsonParseException("Expected ':' after key '$key' at index $pos")
                }
                pos++
                map[key] = parseValue(depth)
                skipWhitespace()
                if (pos >= len) throw JsonParseException("Unterminated JSON object")
                when (s[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw JsonParseException("Expected ',' or '}' at index $pos")
                }
            }
        }

        private fun parseArray(depth: Int): List<Any?> {
            pos++ // '['
            skipWhitespace()
            val list = ArrayList<Any?>()
            if (pos < len && s[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue(depth))
                skipWhitespace()
                if (pos >= len) throw JsonParseException("Unterminated JSON array")
                when (s[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw JsonParseException("Expected ',' or ']' at index $pos")
                }
            }
        }

        private fun parseString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < len) {
                val c = s[pos++]
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' -> {
                        if (pos >= len) throw JsonParseException("Unterminated escape sequence")
                        when (val esc = s[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > len) {
                                    throw JsonParseException("Truncated \\u escape at index $pos")
                                }
                                val hex = s.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16)
                                    ?: throw JsonParseException("Invalid \\u escape '\\u$hex'")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw JsonParseException("Invalid escape '\\$esc' at index $pos")
                        }
                    }
                    c.code < 0x20 -> throw JsonParseException("Unescaped control char in string at index ${pos - 1}")
                    else -> sb.append(c)
                }
            }
            throw JsonParseException("Unterminated JSON string")
        }

        private fun parseLiteral(expected: String, result: Any?): Any? {
            if (!s.startsWith(expected, pos)) {
                throw JsonParseException("Expected '$expected' at index $pos")
            }
            pos += expected.length
            return result
        }

        private fun parseNumber(): Number {
            val start = pos
            if (s[pos] == '-') pos++
            if (pos >= len || s[pos] !in '0'..'9') {
                throw JsonParseException("Invalid number at index $start")
            }
            if (s[pos] == '0') {
                pos++
            } else {
                while (pos < len && s[pos] in '0'..'9') pos++
            }
            var isFloat = false
            if (pos < len && s[pos] == '.') {
                isFloat = true
                pos++
                if (pos >= len || s[pos] !in '0'..'9') {
                    throw JsonParseException("Invalid fractional number at index $start")
                }
                while (pos < len && s[pos] in '0'..'9') pos++
            }
            if (pos < len && (s[pos] == 'e' || s[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < len && (s[pos] == '+' || s[pos] == '-')) pos++
                if (pos >= len || s[pos] !in '0'..'9') {
                    throw JsonParseException("Invalid exponent in number at index $start")
                }
                while (pos < len && s[pos] in '0'..'9') pos++
            }
            val raw = s.substring(start, pos)
            return if (isFloat) {
                raw.toDoubleOrNull() ?: throw JsonParseException("Invalid float '$raw'")
            } else {
                raw.toLongOrNull() ?: raw.toDoubleOrNull()
                    ?: throw JsonParseException("Invalid integer '$raw'")
            }
        }
    }
}

/**
 * Low-memory streaming RFC 8259 JSON reader backed by a fixed 16 KiB character buffer over
 * [Reader]. Unused subtrees can be discarded in O(1) memory via [skipValue], keeping heap usage
 * minimal when parsing 40+ MB F-Droid `index-v2.json` files.
 */
class JsonStreamReader(private val input: Reader) {

    enum class Token {
        BEGIN_OBJECT,
        END_OBJECT,
        BEGIN_ARRAY,
        END_ARRAY,
        STRING,
        NUMBER,
        BOOLEAN,
        NULL,
        EOF,
    }

    private val buf = CharArray(16 * 1024)
    private var bufPos = 0
    private var bufLimit = 0

    // State stack for nested containers.
    private val stack = IntArray(JsonParser.MAX_DEPTH + 4)
    private var stackSize = 0

    private var rootConsumed = false

    fun peek(): Token {
        skipWhitespace()
        val c = peekChar()
        if (c == -1) return Token.EOF
        if (c == ','.code && topState() == STATE_NONEMPTY_ARRAY) {
            readChar()
            stack[stackSize - 1] = STATE_ARRAY_AFTER_COMMA
            skipWhitespace()
            val next = peekChar()
            if (next == -1) return Token.EOF
            return charToToken(next.toChar())
        }
        return charToToken(c.toChar())
    }

    private fun charToToken(ch: Char): Token = when (ch) {
        '{' -> Token.BEGIN_OBJECT
        '}' -> Token.END_OBJECT
        '[' -> Token.BEGIN_ARRAY
        ']' -> Token.END_ARRAY
        '"' -> Token.STRING
        't', 'f' -> Token.BOOLEAN
        'n' -> Token.NULL
        '-', in '0'..'9' -> Token.NUMBER
        else -> throw JsonParser.JsonParseException("Unexpected character '$ch'")
    }

    fun beginObject() {
        beforeValue()
        skipWhitespace()
        val c = readChar()
        if (c != '{'.code) {
            throw JsonParser.JsonParseException("Expected '{'")
        }
        pushState(STATE_EMPTY_OBJECT)
    }

    fun endObject() {
        skipWhitespace()
        val state = topState()
        if (state != STATE_EMPTY_OBJECT && state != STATE_NONEMPTY_OBJECT) {
            throw JsonParser.JsonParseException("Not inside a JSON object")
        }
        val c = readChar()
        if (c != '}'.code) {
            throw JsonParser.JsonParseException("Expected '}'")
        }
        stackSize--
        afterValue()
    }

    fun beginArray() {
        beforeValue()
        skipWhitespace()
        val c = readChar()
        if (c != '['.code) {
            throw JsonParser.JsonParseException("Expected '['")
        }
        pushState(STATE_EMPTY_ARRAY)
    }

    fun endArray() {
        skipWhitespace()
        val state = topState()
        if (state != STATE_EMPTY_ARRAY && state != STATE_NONEMPTY_ARRAY) {
            throw JsonParser.JsonParseException("Not inside a JSON array")
        }
        val c = readChar()
        if (c != ']'.code) {
            throw JsonParser.JsonParseException("Expected ']'")
        }
        stackSize--
        afterValue()
    }

    fun hasNext(): Boolean {
        skipWhitespace()
        val c = peekChar()
        if (c == -1) return false
        return when (topState()) {
            STATE_EMPTY_OBJECT, STATE_NONEMPTY_OBJECT -> c != '}'.code
            STATE_EMPTY_ARRAY, STATE_NONEMPTY_ARRAY, STATE_ARRAY_AFTER_COMMA -> c != ']'.code
            else -> false
        }
    }

    fun nextName(): String {
        skipWhitespace()
        when (topState()) {
            STATE_EMPTY_OBJECT -> Unit
            STATE_NONEMPTY_OBJECT -> {
                if (readChar() != ','.code) {
                    throw JsonParser.JsonParseException("Expected ',' before object key")
                }
                skipWhitespace()
            }
            else -> throw JsonParser.JsonParseException("nextName() called outside object")
        }
        val key = readStringInternal(discard = false)!!
        skipWhitespace()
        if (readChar() != ':'.code) {
            throw JsonParser.JsonParseException("Expected ':' after key '$key'")
        }
        stack[stackSize - 1] = STATE_DANGLING_NAME
        return key
    }

    fun nextString(): String {
        beforeValue()
        skipWhitespace()
        val s = readStringInternal(discard = false)!!
        afterValue()
        return s
    }

    fun nextLong(): Long {
        beforeValue()
        skipWhitespace()
        val raw = readNumberRaw(discard = false)!!
        afterValue()
        return raw.toLongOrNull()
            ?: raw.toDoubleOrNull()?.toLong()
            ?: throw JsonParser.JsonParseException("Invalid integer '$raw'")
    }

    fun nextBoolean(): Boolean {
        beforeValue()
        skipWhitespace()
        val result = when (peekChar()) {
            't'.code -> {
                expectLiteral("true")
                true
            }
            'f'.code -> {
                expectLiteral("false")
                false
            }
            else -> throw JsonParser.JsonParseException("Expected boolean")
        }
        afterValue()
        return result
    }

    fun nextNull() {
        beforeValue()
        skipWhitespace()
        expectLiteral("null")
        afterValue()
    }

    /** Discards the next JSON value (including arbitrarily nested objects/arrays) in O(1) memory. */
    fun skipValue() {
        var depth = 0
        do {
            skipWhitespace()
            if (depth > 0 && (topState() == STATE_EMPTY_OBJECT || topState() == STATE_NONEMPTY_OBJECT)) {
                if (peekChar() == '}'.code) {
                    endObject()
                    depth--
                } else {
                    skipNameInternal()
                }
                continue
            }
            if (depth > 0 && topState() == STATE_NONEMPTY_ARRAY && peekChar() == ','.code) {
                readChar()
                stack[stackSize - 1] = STATE_ARRAY_AFTER_COMMA
                skipWhitespace()
            }
            when (val c = peekChar()) {
                '{'.code -> {
                    beginObject()
                    depth++
                }
                '['.code -> {
                    beginArray()
                    depth++
                }
                '}'.code -> {
                    if (depth == 0) throw JsonParser.JsonParseException("Unexpected '}'")
                    endObject()
                    depth--
                }
                ']'.code -> {
                    if (depth == 0) throw JsonParser.JsonParseException("Unexpected ']'")
                    endArray()
                    depth--
                }
                else -> skipPrimitive()
            }
        } while (depth > 0)
    }

    fun expectEof() {
        skipWhitespace()
        if (peekChar() != -1) {
            throw JsonParser.JsonParseException("Unexpected trailing JSON content")
        }
    }

    private fun skipNameInternal() {
        skipWhitespace()
        when (topState()) {
            STATE_EMPTY_OBJECT -> Unit
            STATE_NONEMPTY_OBJECT -> {
                if (readChar() != ','.code) {
                    throw JsonParser.JsonParseException("Expected ',' before object key")
                }
                skipWhitespace()
            }
            else -> throw JsonParser.JsonParseException("Expected object key")
        }
        readStringInternal(discard = true)
        skipWhitespace()
        if (readChar() != ':'.code) {
            throw JsonParser.JsonParseException("Expected ':' after object key")
        }
        stack[stackSize - 1] = STATE_DANGLING_NAME
    }

    private fun skipPrimitive() {
        beforeValue()
        skipWhitespace()
        when (val c = peekChar()) {
            '"'.code -> readStringInternal(discard = true)
            't'.code -> expectLiteral("true")
            'f'.code -> expectLiteral("false")
            'n'.code -> expectLiteral("null")
            '-'.code, in '0'.code..'9'.code -> readNumberRaw(discard = true)
            -1 -> throw JsonParser.JsonParseException("Unexpected end of JSON input")
            else -> throw JsonParser.JsonParseException("Unexpected character '${c.toChar()}'")
        }
        afterValue()
    }

    private fun pushState(state: Int) {
        if (stackSize >= JsonParser.MAX_DEPTH) {
            throw JsonParser.JsonParseException("JSON nesting exceeds maximum depth ${JsonParser.MAX_DEPTH}")
        }
        stack[stackSize++] = state
    }

    private fun topState(): Int = if (stackSize > 0) stack[stackSize - 1] else STATE_ROOT

    private fun beforeValue() {
        skipWhitespace()
        when (topState()) {
            STATE_ROOT -> {
                if (rootConsumed) throw JsonParser.JsonParseException("Multiple root JSON values")
            }
            STATE_EMPTY_ARRAY, STATE_ARRAY_AFTER_COMMA -> Unit
            STATE_NONEMPTY_ARRAY -> {
                if (readChar() != ','.code) {
                    throw JsonParser.JsonParseException("Expected ',' between array elements")
                }
            }
            STATE_DANGLING_NAME -> Unit
            else -> throw JsonParser.JsonParseException("Expected object key before value")
        }
    }

    private fun afterValue() {
        when (topState()) {
            STATE_ROOT -> rootConsumed = true
            STATE_EMPTY_ARRAY, STATE_ARRAY_AFTER_COMMA -> stack[stackSize - 1] = STATE_NONEMPTY_ARRAY
            STATE_NONEMPTY_ARRAY -> Unit
            STATE_DANGLING_NAME -> stack[stackSize - 1] = STATE_NONEMPTY_OBJECT
        }
    }

    private fun fill(): Boolean {
        bufPos = 0
        val n = try {
            input.read(buf, 0, buf.size)
        } catch (e: IOException) {
            throw JsonParser.JsonParseException("I/O error reading JSON: ${e.message}")
        }
        if (n <= 0) {
            bufLimit = 0
            return false
        }
        bufLimit = n
        return true
    }

    private fun peekChar(): Int {
        if (bufPos >= bufLimit && !fill()) return -1
        return buf[bufPos].code
    }

    private fun readChar(): Int {
        if (bufPos >= bufLimit && !fill()) return -1
        return buf[bufPos++].code
    }

    private fun skipWhitespace() {
        while (true) {
            while (bufPos < bufLimit) {
                when (buf[bufPos]) {
                    ' ', '\t', '\r', '\n' -> bufPos++
                    else -> return
                }
            }
            if (!fill()) return
        }
    }

    private fun expectLiteral(expected: String) {
        for (i in expected.indices) {
            val c = readChar()
            if (c != expected[i].code) {
                throw JsonParser.JsonParseException("Expected '$expected'")
            }
        }
    }

    private fun readStringInternal(discard: Boolean): String? {
        if (readChar() != '"'.code) {
            throw JsonParser.JsonParseException("Expected '\"'")
        }
        val sb = if (discard) null else StringBuilder()
        while (true) {
            if (bufPos >= bufLimit && !fill()) {
                throw JsonParser.JsonParseException("Unterminated JSON string")
            }
            val start = bufPos
            while (bufPos < bufLimit) {
                val c = buf[bufPos]
                if (c == '"' || c == '\\' || c.code < 0x20) break
                bufPos++
            }
            if (!discard && bufPos > start) {
                sb!!.append(buf, start, bufPos - start)
            }
            if (bufPos >= bufLimit) continue
            val c = buf[bufPos++]
            when {
                c == '"' -> return sb?.toString()
                c == '\\' -> {
                    val esc = readChar()
                    if (esc == -1) throw JsonParser.JsonParseException("Unterminated escape sequence")
                    when (esc.toChar()) {
                        '"' -> sb?.append('"')
                        '\\' -> sb?.append('\\')
                        '/' -> sb?.append('/')
                        'b' -> sb?.append('\b')
                        'f' -> sb?.append('\u000C')
                        'n' -> sb?.append('\n')
                        'r' -> sb?.append('\r')
                        't' -> sb?.append('\t')
                        'u' -> {
                            var code = 0
                            for (i in 0 until 4) {
                                val h = readChar()
                                val digit = when (h) {
                                    in '0'.code..'9'.code -> h - '0'.code
                                    in 'a'.code..'f'.code -> h - 'a'.code + 10
                                    in 'A'.code..'F'.code -> h - 'A'.code + 10
                                    else -> throw JsonParser.JsonParseException("Invalid \\u escape")
                                }
                                code = (code shl 4) or digit
                            }
                            sb?.append(code.toChar())
                        }
                        else -> throw JsonParser.JsonParseException("Invalid escape '\\${esc.toChar()}'")
                    }
                }
                else -> throw JsonParser.JsonParseException("Unescaped control char in string")
            }
        }
    }

    private fun readNumberRaw(discard: Boolean): String? {
        val sb = if (discard) null else StringBuilder(24)
        var c = peekChar()
        if (c == '-'.code) {
            readChar()
            sb?.append('-')
            c = peekChar()
        }
        if (c !in '0'.code..'9'.code) {
            throw JsonParser.JsonParseException("Invalid number")
        }
        if (c == '0'.code) {
            readChar()
            sb?.append('0')
        } else {
            while (peekChar() in '0'.code..'9'.code) {
                val ch = readChar().toChar()
                sb?.append(ch)
            }
        }
        if (peekChar() == '.'.code) {
            val dot = readChar().toChar()
            sb?.append(dot)
            if (peekChar() !in '0'.code..'9'.code) {
                throw JsonParser.JsonParseException("Invalid fractional number")
            }
            while (peekChar() in '0'.code..'9'.code) {
                val ch = readChar().toChar()
                sb?.append(ch)
            }
        }
        val exp = peekChar()
        if (exp == 'e'.code || exp == 'E'.code) {
            val eChar = readChar().toChar()
            sb?.append(eChar)
            val sign = peekChar()
            if (sign == '+'.code || sign == '-'.code) {
                val sChar = readChar().toChar()
                sb?.append(sChar)
            }
            if (peekChar() !in '0'.code..'9'.code) {
                throw JsonParser.JsonParseException("Invalid exponent in number")
            }
            while (peekChar() in '0'.code..'9'.code) {
                val ch = readChar().toChar()
                sb?.append(ch)
            }
        }
        return sb?.toString()
    }

    companion object {
        private const val STATE_ROOT = 0
        private const val STATE_EMPTY_OBJECT = 1
        private const val STATE_NONEMPTY_OBJECT = 2
        private const val STATE_DANGLING_NAME = 3
        private const val STATE_EMPTY_ARRAY = 4
        private const val STATE_NONEMPTY_ARRAY = 5
        private const val STATE_ARRAY_AFTER_COMMA = 6
    }
}

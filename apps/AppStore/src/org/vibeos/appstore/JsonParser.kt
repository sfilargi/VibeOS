/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

/**
 * Clean-room RFC 8259 JSON parser with zero external dependencies so F-Droid Index v2 parsing
 * runs identically on Android, Robolectric, and pure-JVM host unit tests.
 */
object JsonParser {

    private const val MAX_DEPTH = 64

    fun parse(input: String): Any? {
        val reader = Reader(input)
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

    private class Reader(private val s: String) {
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

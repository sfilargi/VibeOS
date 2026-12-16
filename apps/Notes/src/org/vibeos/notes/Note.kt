/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.notes

/**
 * A note is plain text and nothing else: no title, no folders, no tags, no formatting bar.
 * Every line is set the same (17 sp).
 */
data class Note(
    val id: Long,
    val text: String,
    val editedAtMillis: Long,
    val deletedAtMillis: Long? = null,
) {
    val isDeleted: Boolean get() = deletedAtMillis != null

    val isBlank: Boolean get() = text.isBlank()

    /** The text collapsed to one line with line breaks shown as middle dots, as displayed in the list. */
    val opening: String
        get() = text.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" · ")

    /** Word count across all lines, ignoring leading/trailing whitespace. */
    val words: Int
        get() {
            val trimmed = text.trim()
            return if (trimmed.isEmpty()) 0 else trimmed.split(WHITESPACE).size
        }

    companion object {
        private val WHITESPACE = Regex("\\s+")
    }
}

/**
 * Extracts plain text from an incoming `Intent.ACTION_SEND` (`text/plain`) payload.
 * Returns null if neither subject nor text contains non-whitespace characters.
 */
object SharedTextParser {
    fun combine(subject: String?, text: String?): String? {
        val cleanSubject = subject?.trim().orEmpty()
        val cleanText = text?.trim().orEmpty()
        return when {
            cleanText.isEmpty() && cleanSubject.isEmpty() -> null
            cleanSubject.isEmpty() -> cleanText
            cleanText.isEmpty() -> cleanSubject
            cleanText.startsWith(cleanSubject) -> cleanText
            else -> "$cleanSubject\n$cleanText"
        }
    }
}

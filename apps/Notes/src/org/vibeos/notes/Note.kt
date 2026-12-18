/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.notes

/**
 * A note stored as local plain text in SQLite.
 * The first line represents the note title and the remaining lines the note body.
 */
data class Note(
    val id: Long,
    val text: String,
    val editedAtMillis: Long,
    val deletedAtMillis: Long? = null,
) {
    val isDeleted: Boolean get() = deletedAtMillis != null

    val isBlank: Boolean get() = text.isBlank()

    /** First line of [text], used as the editable title in NoteEdit. */
    val title: String
        get() = splitTitleAndBody(text).first

    /** Lines after the first newline in [text], used as the editable body in NoteEdit. */
    val body: String
        get() = splitTitleAndBody(text).second

    /** Display title for grid cards and rows (falls back to first non-empty line when line 1 is blank). */
    val cardTitle: String
        get() {
            val first = title.trim()
            if (first.isNotEmpty()) return first
            return body.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
        }

    /** Preview body lines joined with spaces for NotesList cards (omitting the line already shown as [cardTitle]). */
    val cardSnippet: String
        get() = if (title.trim().isNotEmpty()) {
            body.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
        } else {
            body.lines().map { it.trim() }.filter { it.isNotEmpty() }.drop(1).joinToString(" ")
        }

    /** The text collapsed to one line with line breaks shown as middle dots. */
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
        const val UNSAVED_ID = -1L
        const val MAX_TEXT_CHARS = 500_000
        private val WHITESPACE = Regex("\\s+")

        fun clampText(text: String): String =
            if (text.length <= MAX_TEXT_CHARS) text else text.substring(0, MAX_TEXT_CHARS)

        fun splitTitleAndBody(text: String): Pair<String, String> {
            val idx = text.indexOf('\n')
            return if (idx < 0) {
                text to ""
            } else {
                text.substring(0, idx) to text.substring(idx + 1)
            }
        }

        fun combineTitleAndBody(title: String, body: String): String {
            val singleLineTitle = title.replace('\n', ' ')
            val combined = if (body.isEmpty()) singleLineTitle else "$singleLineTitle\n$body"
            return clampText(combined)
        }

        /** Inserts a plain-text checklist prefix (`☐ `) on a new line at the end of [body]. */
        fun appendChecklistItem(body: String): String {
            val updated = when {
                body.isEmpty() -> "☐ "
                body.endsWith('\n') -> "${body}☐ "
                else -> "$body\n☐ "
            }
            return clampText(updated)
        }
    }
}

/**
 * Extracts plain text from an incoming `Intent.ACTION_SEND` (`text/plain`) payload.
 * Returns null if neither subject nor text contains non-whitespace characters.
 */
object SharedTextParser {
    fun combine(subject: CharSequence?, text: CharSequence?): String? {
        val cleanSubject = subject?.toString()?.trim().orEmpty()
        val cleanText = text?.toString()?.trim().orEmpty()
        val combined = when {
            cleanText.isEmpty() && cleanSubject.isEmpty() -> return null
            cleanSubject.isEmpty() -> cleanText
            cleanText.isEmpty() -> cleanSubject
            cleanText.startsWith(cleanSubject) -> cleanText
            else -> "$cleanSubject\n$cleanText"
        }
        return Note.clampText(combined)
    }
}

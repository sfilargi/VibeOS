// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.autofill

import java.util.Locale

/** What VibePass fills into a field. */
enum class FieldKind { USERNAME, PASSWORD, NEW_PASSWORD, OTP }

/**
 * The parts of an AssistStructure.ViewNode the classifier reads, so the rules run without Android (host tests).
 * [AutofillParse] builds these from the real structure.
 */
data class FieldNode<Id>(
    val id: Id,
    val isTextField: Boolean,
    val inputType: Int = 0,
    val autofillHints: List<String> = emptyList(),
    val idEntry: String? = null,
    val hint: String? = null,
    val htmlTag: String? = null,
    val htmlAttributes: Map<String, String> = emptyMap(),
    val webDomain: String? = null,
    val focused: Boolean = false,
    val text: String? = null,
)

data class Classified<Id>(val node: FieldNode<Id>, val kind: FieldKind)

/**
 * Field classification. Rules follow Bitwarden Android (data/autofill/util/ViewNodeExtensions.kt,
 * HtmlInfoExtensions.kt, IntExtensions.kt, ViewStructureUtils.kt and parser/AutofillParserImpl.kt):
 *  1. A declared autofill hint wins (View.AUTOFILL_HINT_*, androidx HintConstants, and the HTML autocomplete
 *     tokens Chrome passes through as hints).
 *  2. Password input types are passwords, unless the field reads as a username or as search/find/recipient/edit.
 *  3. Web e-mail input types, and "email"/"phone"/"username" in the id, hint or HTML name/label/type, are usernames.
 *  4. With a password but no username on the page, the text field just before the password is the username.
 * Added for codes (not in Bitwarden, which only copies codes to the clipboard): the hints "2faAppOTPCode",
 * "smsOTPCode", "emailOTPCode" (androidx HintConstants) and autocomplete "one-time-code" (WHATWG HTML §4.10.18.7),
 * and ids/names whose words are "otp", "totp", "2fa", "mfa" or that spell "one-time code" / "verification code".
 */
object FieldParser {

    private const val TYPE_MASK_CLASS = 0x0000000f
    private const val TYPE_MASK_VARIATION = 0x00000ff0
    private const val TYPE_CLASS_TEXT = 0x00000001
    private const val TYPE_CLASS_NUMBER = 0x00000002
    private const val TYPE_TEXT_FLAG_MULTI_LINE = 0x00020000
    private const val VAR_EMAIL = 0x00000020
    private const val VAR_PASSWORD = 0x00000080
    private const val VAR_VISIBLE_PASSWORD = 0x00000090
    private const val VAR_WEB_EMAIL = 0x000000d0
    private const val VAR_WEB_PASSWORD = 0x000000e0
    private const val NUM_PASSWORD = 0x00000010

    private val PASSWORD_TERMS = listOf("password", "pswd")
    private val USERNAME_TERMS = listOf("email", "phone", "username")
    private val IGNORED_TERMS = listOf("search", "find", "recipient", "edit")
    private val OTP_WORDS = setOf("otp", "totp", "2fa", "mfa", "tfa")
    private val OTP_PHRASES = listOf("onetimecode", "onetimepassword", "onetimepasscode", "verificationcode", "authenticatorcode", "authenticationcode", "twofactorcode")
    private val HTML_HINT_ATTRIBUTES = listOf("name", "label", "type", "hint", "autofill", "id")

    private val HINT_KINDS = mapOf(
        "password" to FieldKind.PASSWORD,
        "current-password" to FieldKind.PASSWORD,
        "newPassword" to FieldKind.NEW_PASSWORD,
        "new-password" to FieldKind.NEW_PASSWORD,
        "username" to FieldKind.USERNAME,
        "newUsername" to FieldKind.USERNAME,
        "emailAddress" to FieldKind.USERNAME,
        "email" to FieldKind.USERNAME,
        "phone" to FieldKind.USERNAME,
        "2faAppOTPCode" to FieldKind.OTP,
        "smsOTPCode" to FieldKind.OTP,
        "emailOTPCode" to FieldKind.OTP,
        "one-time-code" to FieldKind.OTP,
    )

    fun <Id> classify(nodes: List<FieldNode<Id>>): List<Classified<Id>> {
        val kinds = nodes.map { kindOf(it) }.toMutableList()
        if (kinds.any { it == FieldKind.PASSWORD || it == FieldKind.NEW_PASSWORD } && kinds.none { it == FieldKind.USERNAME }) {
            for (i in 0 until nodes.size - 1) {
                val next = kinds[i + 1]
                if (kinds[i] == null && nodes[i].isTextField && (next == FieldKind.PASSWORD || next == FieldKind.NEW_PASSWORD) &&
                    !ignored(nodes[i])
                ) {
                    kinds[i] = FieldKind.USERNAME
                }
            }
        }
        return nodes.indices.mapNotNull { i -> kinds[i]?.let { Classified(nodes[i], it) } }
    }

    fun <Id> kindOf(n: FieldNode<Id>): FieldKind? {
        for (h in n.autofillHints) {
            HINT_KINDS[h]?.let { return it }
            if (h.startsWith("smsOTPCode")) return FieldKind.OTP // smsOTPCode1..8 (per-digit boxes)
        }
        val autocomplete = n.htmlAttributes["autocomplete"]?.lowercase(Locale.ROOT)?.split(' ').orEmpty()
        when {
            "one-time-code" in autocomplete -> return FieldKind.OTP
            "current-password" in autocomplete -> return FieldKind.PASSWORD
            "new-password" in autocomplete -> return FieldKind.NEW_PASSWORD
            "username" in autocomplete || "email" in autocomplete -> return FieldKind.USERNAME
        }
        if (!n.isTextField && n.htmlTag != "input") return null
        if (n.htmlTag == "input" && n.htmlAttributes["type"]?.lowercase(Locale.ROOT) in NON_TEXT_INPUTS) return null
        if (looksLikeOtp(n)) return FieldKind.OTP
        val username = isUsername(n)
        if (isPasswordType(n.inputType) && !ignored(n) && !username) return FieldKind.PASSWORD
        if (n.hint?.let { containsAny(it, PASSWORD_TERMS) } == true || htmlHints(n).any { containsAny(it, PASSWORD_TERMS) }) {
            return FieldKind.PASSWORD
        }
        if (username) return FieldKind.USERNAME
        return null
    }

    private val NON_TEXT_INPUTS = setOf("hidden", "submit", "button", "checkbox", "radio", "image", "reset", "file", "search")

    private fun isPasswordType(t: Int): Boolean {
        if (t and TYPE_TEXT_FLAG_MULTI_LINE != 0) return false
        val cls = t and TYPE_MASK_CLASS
        val v = t and TYPE_MASK_VARIATION
        return (cls == TYPE_CLASS_TEXT && (v == VAR_PASSWORD || v == VAR_VISIBLE_PASSWORD || v == VAR_WEB_PASSWORD)) ||
            (cls == TYPE_CLASS_NUMBER && v == NUM_PASSWORD)
    }

    private fun isUsername(n: FieldNode<*>): Boolean {
        val cls = n.inputType and TYPE_MASK_CLASS
        val v = n.inputType and TYPE_MASK_VARIATION
        if (cls == TYPE_CLASS_TEXT && (v == VAR_EMAIL || v == VAR_WEB_EMAIL)) return true
        if (n.idEntry?.let { containsAny(it, USERNAME_TERMS) } == true) return true
        if (n.hint?.let { containsAny(it, USERNAME_TERMS) } == true) return true
        return htmlHints(n).any { containsAny(it, USERNAME_TERMS) }
    }

    private fun ignored(n: FieldNode<*>): Boolean =
        n.idEntry?.let { containsAny(it, IGNORED_TERMS) } == true ||
            n.hint?.let { containsAny(it, IGNORED_TERMS) } == true ||
            htmlHints(n).any { containsAny(it, IGNORED_TERMS) }

    private fun looksLikeOtp(n: FieldNode<*>): Boolean {
        val texts = listOfNotNull(n.idEntry, n.hint) + htmlHints(n)
        return texts.any { t ->
            words(t).any { it in OTP_WORDS } || OTP_PHRASES.any { p -> t.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }.contains(p) }
        }
    }

    /** Values of the HTML attributes Bitwarden reads, minus those naming search/find/recipient/edit. */
    private fun htmlHints(n: FieldNode<*>): List<String> =
        if (n.htmlTag != "input") {
            emptyList()
        } else {
            n.htmlAttributes.filter { (k, v) -> HTML_HINT_ATTRIBUTES.any { k.equals(it, true) } && !containsAny(v, IGNORED_TERMS) }.values.toList()
        }

    private fun containsAny(s: String, terms: List<String>): Boolean = terms.any { s.contains(it, ignoreCase = true) }

    /** Words of an id like "otpCode", "mfa_token", "two-fa": split on non-alphanumerics and lower→upper case changes. */
    fun words(s: String): List<String> =
        s.split(Regex("[^A-Za-z0-9]+|(?<=[a-z])(?=[A-Z])")).filter { it.isNotEmpty() }.map { it.lowercase(Locale.ROOT) }
}

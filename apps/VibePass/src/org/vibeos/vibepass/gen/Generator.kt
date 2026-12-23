// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.gen

import java.security.SecureRandom

/**
 * Password and passphrase generator with Bitwarden's rules (sdk crates/bitwarden-generators/src/password.rs and
 * passphrase.rs): character sets and minimums, ambiguous characters ("IOl01"), the special set "!@#$%^&*",
 * one character from each enabled set before the rest, a shuffle; passphrases from the EFF large word list
 * (res/raw/eff_large_wordlist.txt, words with a hyphen left out), optional capitals and one digit.
 */
object Generator {

    data class PasswordOptions(
        val length: Int = 16,
        val upper: Boolean = true,
        val lower: Boolean = true,
        val numbers: Boolean = true,
        val special: Boolean = false,
        val avoidAmbiguous: Boolean = false,
        val minNumbers: Int = 1,
        val minSpecial: Int = 1,
    )

    data class PassphraseOptions(
        val words: Int = 3,
        val separator: String = "-",
        val capitalize: Boolean = false,
        val includeNumber: Boolean = false,
    )

    const val MIN_LENGTH = 5
    const val MAX_LENGTH = 128
    const val MIN_WORDS = 3
    const val MAX_WORDS = 20
    private const val SPECIAL = "!@#$%^&*"

    fun password(o: PasswordOptions, random: SecureRandom = SecureRandom()): String {
        require(o.upper || o.lower || o.numbers || o.special) { "no character set" }
        require(o.length in MIN_LENGTH..MAX_LENGTH) { "length" }
        val upper = ('A'..'Z').filter { !o.avoidAmbiguous || it !in "IO" }
        val lower = ('a'..'z').filter { !o.avoidAmbiguous || it != 'l' }
        val digits = ('0'..'9').filter { !o.avoidAmbiguous || it !in "01" }
        val special = SPECIAL.toList()
        val minUpper = if (o.upper) 1 else 0
        val minLower = if (o.lower) 1 else 0
        val minNumber = if (o.numbers) o.minNumbers.coerceIn(1, 9) else 0
        val minSpecial = if (o.special) o.minSpecial.coerceIn(1, 9) else 0
        val required = minUpper + minLower + minNumber + minSpecial
        require(required <= o.length) { "minimums longer than length" }
        val all = buildList {
            if (o.upper) addAll(upper)
            if (o.lower) addAll(lower)
            if (o.numbers) addAll(digits)
            if (o.special) addAll(special)
        }
        val buf = ArrayList<Char>(o.length)
        repeat(o.length - required) { buf += all[random.nextInt(all.size)] }
        repeat(minUpper) { buf += upper[random.nextInt(upper.size)] }
        repeat(minLower) { buf += lower[random.nextInt(lower.size)] }
        repeat(minNumber) { buf += digits[random.nextInt(digits.size)] }
        repeat(minSpecial) { buf += special[random.nextInt(special.size)] }
        buf.shuffle(random)
        return buf.joinToString("")
    }

    fun passphrase(o: PassphraseOptions, wordList: List<String>, random: SecureRandom = SecureRandom()): String {
        require(o.words in MIN_WORDS..MAX_WORDS) { "words" }
        val pool = wordList.filter { it.isNotEmpty() && '-' !in it }
        require(pool.isNotEmpty())
        val words = MutableList(o.words) { pool[random.nextInt(pool.size)] }
        if (o.includeNumber) {
            val i = random.nextInt(words.size)
            words[i] = words[i] + random.nextInt(10)
        }
        if (o.capitalize) words.replaceAll { w -> w.replaceFirstChar { it.uppercaseChar() } }
        return words.joinToString(o.separator)
    }
}

/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ln

/**
 * What the keyboard offers for the word being written. It never changes the word by itself.
 *
 * [known] is whether the typed word is a word as it stands. [suggestions] are the likeliest
 * words, most likely first, never including the typed word itself.
 */
class Proposal(val typed: String, val known: Boolean, val suggestions: List<String>)

/**
 * One language's words and how common each is, read from `assets/dict/<code>.txt`
 * (`word\tcount`, 40,000 entries per language).
 *
 * Words are compared without case, accents, or apostrophes first (`"ευχαριστω"` finds
 * `"ευχαριστώ"`, `"dont"` finds `"don't"`), then by slips of the finger: a missing, extra,
 * swapped, or wrong letter. A wrong letter that is a neighbour on the keys costs less than
 * any other (`0.6` vs `1.0`), and transposed letters cost `0.8`. Longer words that begin
 * with what has been typed are offered too, a little below a likely spelling.
 *
 * Internally indexed as a compact flat-array prefix trie with per-node `subtreeMaxWeight`
 * bounds so branch-and-bound DFS avoids generating tens of thousands of intermediate edit
 * strings and keeps P95 lookup latency well under 1 ms on 5-10 letter words.
 *
 * Immutable after construction: [propose] is completely thread-safe with zero locking.
 */
class Dictionary private constructor(
    private val language: KeyboardLanguage,
    entries: List<Entry>,
) {
    class Entry(val word: String, count: Long) {
        val weight: Double = ln(count.toDouble())
    }

    private val exact = HashMap<String, Entry>(entries.size * 2)

    /** Distinct comparison forms in lexicographical order, with their matching entries. */
    private val norms: Array<String>
    private val normEntries: Array<Array<Entry>>
    private val bestOfNorm: Array<Entry>

    // Compact flat-array Trie over [norms]:
    // Children of node u sit in [childStart[u], childStart[u + 1]) sorted strictly by edgeChar.
    private val childStart: IntArray
    private val edgeChar: CharArray
    private val edgeTarget: IntArray
    private val nodeNormIndex: IntArray
    private val subtreeMaxWeight: DoubleArray

    init {
        val byNorm = HashMap<String, MutableList<Entry>>(entries.size * 2)
        for (e in entries) {
            exact[e.word] = e
            byNorm.getOrPut(norm(e.word)) { mutableListOf() }.add(e)
        }
        val sorted = byNorm.entries.sortedBy { it.key }
        norms = Array(sorted.size) { sorted[it].key }
        normEntries = Array(sorted.size) { sorted[it].value.toTypedArray() }
        bestOfNorm = Array(sorted.size) { sorted[it].value.maxBy { e -> e.weight } }

        val estNodes = norms.size * 3 + 16
        val bChars = ArrayList<ArrayList<Char>>(estNodes)
        val bTargets = ArrayList<ArrayList<Int>>(estNodes)
        val bNorm = ArrayList<Int>(estNodes)
        val bMaxW = ArrayList<Double>(estNodes)

        fun newNode(): Int {
            val id = bNorm.size
            bChars.add(ArrayList(2))
            bTargets.add(ArrayList(2))
            bNorm.add(-1)
            bMaxW.add(Double.NEGATIVE_INFINITY)
            return id
        }

        newNode() // root = 0
        for (idx in norms.indices) {
            val s = norms[idx]
            val w = bestOfNorm[idx].weight
            var u = 0
            if (w > bMaxW[u]) bMaxW[u] = w
            for (c in s) {
                val cs = bChars[u]
                val ts = bTargets[u]
                // Because `norms` is strictly sorted, `c` is either equal to the last edge
                // or strictly greater, so child edge lists stay sorted without extra sorting.
                val next = if (cs.isNotEmpty() && cs[cs.size - 1] == c) {
                    ts[ts.size - 1]
                } else {
                    val nid = newNode()
                    cs.add(c)
                    ts.add(nid)
                    nid
                }
                u = next
                if (w > bMaxW[u]) bMaxW[u] = w
            }
            bNorm[u] = idx
        }

        val nodeCount = bNorm.size
        childStart = IntArray(nodeCount + 1)
        var totalEdges = 0
        for (u in 0 until nodeCount) {
            childStart[u] = totalEdges
            totalEdges += bChars[u].size
        }
        childStart[nodeCount] = totalEdges

        edgeChar = CharArray(totalEdges)
        edgeTarget = IntArray(totalEdges)
        nodeNormIndex = IntArray(nodeCount)
        subtreeMaxWeight = DoubleArray(nodeCount)

        for (u in 0 until nodeCount) {
            nodeNormIndex[u] = bNorm[u]
            subtreeMaxWeight[u] = bMaxW[u]
            var p = childStart[u]
            val cs = bChars[u]
            val ts = bTargets[u]
            for (k in cs.indices) {
                edgeChar[p] = cs[k]
                edgeTarget[p] = ts[k]
                p++
            }
        }
    }

    /** Whether [typed] is a word as it stands. A capital from the sentence or Caps does not make it unknown. */
    private fun isKnown(typed: String): Boolean {
        if (typed in exact) return true
        val lower = typed.lowercase()
        return lower != typed && exact[lower]?.word == lower
    }

    private fun findChild(u: Int, c: Char): Int {
        var lo = childStart[u]
        var hi = childStart[u + 1] - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val mc = edgeChar[mid]
            if (mc < c) lo = mid + 1
            else if (mc > c) hi = mid - 1
            else return edgeTarget[mid]
        }
        return -1
    }

    private fun matchExact(startNode: Int, t: String, startPos: Int): Int {
        var u = startNode
        var p = startPos
        val n = t.length
        while (p < n) {
            u = findChild(u, t[p])
            if (u < 0) return -1
            p++
        }
        return u
    }

    fun propose(typed: String): Proposal {
        val t = norm(typed)
        if (t.isEmpty()) return Proposal(typed, true, emptyList())
        val n = t.length
        val maxEdits = if (n >= 5) 2 else 1

        val found = HashMap<String, Double>(32)
        var best = Double.NEGATIVE_INFINITY

        fun considerNorm(normIdx: Int, slip: Double) {
            val key = norms[normIdx]
            // A shorter word that the typed letters already run past ("he" for "hel") is seldom meant.
            val cost = if (key.length < n && t.startsWith(key)) slip + PASSED else slip
            val penalty = COST * cost
            for (e in normEntries[normIdx]) {
                val score = e.weight - penalty
                val prev = found[e.word]
                if (prev == null || score > prev) {
                    found[e.word] = score
                    if (score > best) best = score
                }
            }
        }

        // 1. Exact normalized match (slip = 0.0) first so `best` immediately seeds branch-and-bound pruning.
        val exactNode = matchExact(0, t, 0)
        if (exactNode >= 0) {
            val ni = nodeNormIndex[exactNode]
            if (ni >= 0) considerNorm(ni, 0.0)
        }

        // 2. Completions: longer words that begin with what is typed.
        var ci = lowerBound(t)
        var scanned = 0
        while (ci < norms.size && norms[ci].startsWith(t) && scanned < MAX_COMPLETION_SCAN) {
            if (norms[ci] != t) {
                val e = bestOfNorm[ci]
                val score = e.weight - COMPLETION_COST - 0.15 * (norms[ci].length - n)
                val prev = found[e.word]
                if (prev == null || score > prev) {
                    found[e.word] = score
                    if (score > best) best = score
                }
            }
            ci++
            scanned++
        }

        // 3. Branch-and-bound Trie DFS for 1-edit (and 2-edit on 5+ letter words) spellings.
        fun dfs(u: Int, pos: Int, slip: Double, edits: Int, nonCheapUsed: Boolean) {
            if (subtreeMaxWeight[u] - COST * slip < best - PLAUSIBLE) return

            if (pos == n) {
                val ni = nodeNormIndex[u]
                if (ni >= 0 && edits > 0) considerNorm(ni, slip)
                // Trailing insertion (non-cheap).
                if (edits < maxEdits && !nonCheapUsed) {
                    val nextSlip = slip + 1.0
                    val start = childStart[u]
                    val end = childStart[u + 1]
                    for (k in start until end) {
                        val cni = nodeNormIndex[edgeTarget[k]]
                        if (cni >= 0) considerNorm(cni, nextSlip)
                    }
                }
                return
            }

            if (edits == maxEdits) {
                val endNode = matchExact(u, t, pos)
                if (endNode >= 0) {
                    val ni = nodeNormIndex[endNode]
                    if (ni >= 0) considerNorm(ni, slip)
                }
                return
            }

            val ch = t[pos]

            // Exact character match (0 cost).
            val exactChild = findChild(u, ch)
            if (exactChild >= 0) {
                dfs(exactChild, pos + 1, slip, edits, nonCheapUsed)
            }

            // Extra typed letter / deletion from input (cheap, +1.0).
            dfs(u, pos + 1, slip + 1.0, edits + 1, nonCheapUsed)

            // Transposition of two adjacent letters (cheap, +0.8).
            if (pos + 1 < n && ch != t[pos + 1]) {
                val nextCh = t[pos + 1]
                val c1 = findChild(u, nextCh)
                if (c1 >= 0) {
                    val c2 = findChild(c1, ch)
                    if (c2 >= 0) {
                        dfs(c2, pos + 2, slip + 0.8, edits + 1, nonCheapUsed)
                    }
                    // Combined transpose + adjacent substitution on second char (+1.4).
                    if (edits + 2 <= maxEdits) {
                        val s1 = childStart[c1]
                        val e1 = childStart[c1 + 1]
                        for (k in s1 until e1) {
                            val ec = edgeChar[k]
                            if (ec != ch && language.adjacent(ch, ec)) {
                                dfs(edgeTarget[k], pos + 2, slip + 1.4, edits + 2, nonCheapUsed)
                            }
                        }
                    }
                }
                // Combined transpose + adjacent substitution on first char (+1.4).
                if (edits + 2 <= maxEdits) {
                    val s0 = childStart[u]
                    val e0 = childStart[u + 1]
                    for (k in s0 until e0) {
                        val ec = edgeChar[k]
                        if (ec != nextCh && language.adjacent(nextCh, ec)) {
                            val c2 = findChild(edgeTarget[k], ch)
                            if (c2 >= 0) {
                                dfs(c2, pos + 2, slip + 1.4, edits + 2, nonCheapUsed)
                            }
                        }
                    }
                }
            }

            // Wrong letter (substitution) and missing letter (insertion) along existing Trie edges.
            val start = childStart[u]
            val end = childStart[u + 1]
            for (k in start until end) {
                val ec = edgeChar[k]
                val child = edgeTarget[k]
                if (ec != ch) {
                    if (language.adjacent(ch, ec)) {
                        dfs(child, pos + 1, slip + 0.6, edits + 1, nonCheapUsed)
                    } else if (!nonCheapUsed) {
                        dfs(child, pos + 1, slip + 1.0, edits + 1, true)
                    }
                }
                if (!nonCheapUsed) {
                    dfs(child, pos, slip + 1.0, edits + 1, true)
                }
            }
        }

        dfs(0, 0, 0.0, 0, false)

        // Only words nearly as likely as the best are offered: an empty place is better than a wild guess.
        val cutoff = if (best == Double.NEGATIVE_INFINITY) 0.0 else best - PLAUSIBLE
        val ranked = found.entries
            .filter { it.value >= cutoff }
            .sortedByDescending { it.value }
            .map { shape(it.key, typed) }
            .distinct()
            .filter { it != typed }
            .take(3)
        return Proposal(typed, isKnown(typed), ranked)
    }

    private fun lowerBound(key: String): Int {
        var lo = 0
        var hi = norms.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (norms[mid] < key) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /** A word in the case it was typed in: capitalised, all capitals (Greek capitals lose their accents), or as it is. */
    private fun shape(word: String, typed: String): String {
        val letters = typed.filter { it.isLetter() }
        return when {
            letters.length > 1 && letters.all { it.isUpperCase() } ->
                if (language == KeyboardLanguage.Greek) stripTonos(word).uppercase() else word.uppercase()
            typed.first().isUpperCase() -> word.replaceFirstChar { it.uppercaseChar() }
            else -> word
        }
    }

    companion object {
        private const val COST = 6.0
        /** A word still being typed is most often on its way to a longer one: completions rank close to spellings. */
        private const val COMPLETION_COST = 2.5
        private const val PASSED = 1.0
        private const val PLAUSIBLE = 6.0
        private const val MAX_COMPLETION_SCAN = 4000

        /** The comparison form: lower case, no accents, no apostrophes, one sigma. */
        fun norm(word: String): String {
            // Fast path for pure lowercase ASCII words (covers the vast majority of en.txt).
            var asciiLower = true
            for (i in word.indices) {
                val c = word[i]
                if (c < 'a' || c > 'z') {
                    asciiLower = false
                    break
                }
            }
            if (asciiLower) return word

            val s = Normalizer.normalize(
                word.lowercase().replace('ς', 'σ').replace("'", "").replace("’", ""),
                Normalizer.Form.NFD,
            )
            return s.filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
        }

        private fun stripTonos(word: String): String =
            Normalizer.normalize(
                Normalizer.normalize(word, Normalizer.Form.NFD).replace("\u0301", ""),
                Normalizer.Form.NFC,
            )

        fun fromLines(language: KeyboardLanguage, lines: Sequence<String>): Dictionary {
            val entries = lines.mapNotNull { line ->
                val tab = line.indexOf('\t')
                if (tab <= 0) null
                else {
                    val count = line.substring(tab + 1).trim().toLongOrNull() ?: return@mapNotNull null
                    Entry(line.substring(0, tab), count)
                }
            }.toList()
            return Dictionary(language, entries)
        }

        fun fromReader(language: KeyboardLanguage, reader: BufferedReader): Dictionary =
            reader.useLines { lines -> fromLines(language, lines) }

        private val loaded = ConcurrentHashMap<KeyboardLanguage, Dictionary>()

        fun cached(language: KeyboardLanguage): Dictionary? = loaded[language]

        suspend fun load(context: Context, language: KeyboardLanguage): Dictionary =
            loaded[language] ?: withContext(Dispatchers.IO) {
                context.assets.open("dict/${language.code}.txt").bufferedReader().use { reader ->
                    fromReader(language, reader)
                }
            }.also { loaded[language] = it }
    }
}

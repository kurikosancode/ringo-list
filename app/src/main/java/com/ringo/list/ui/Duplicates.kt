package com.ringo.list.ui

import com.ringo.list.data.EntryItem

private fun looseKey(title: String): String = title.lowercase().filter { it.isLetterOrDigit() }

private fun tokens(title: String): Set<String> =
    title.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length > 2 }.toSet()

private fun levenshtein(a: String, b: String): Int {
    if (a == b) return 0
    var prev = IntArray(b.length + 1) { it }
    var curr = IntArray(b.length + 1)
    for (i in 1..a.length) {
        curr[0] = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
        }
        val swap = prev; prev = curr; curr = swap
    }
    return prev[b.length]
}

/**
 * Same-type pairs that are probably the same title entered twice:
 * equal loose keys, one containing the other, very small edit distance,
 * or high word overlap. Different types (anime vs manga) are never paired.
 */
fun findPossibleDuplicates(entries: List<EntryItem>): List<Pair<EntryItem, EntryItem>> {
    val result = mutableListOf<Pair<EntryItem, EntryItem>>()
    // Precompute keys/tokens once per entry (not per pair).
    val prepared = entries.map { Triple(it, looseKey(it.title), tokens(it.title)) }
    for (i in prepared.indices) {
        for (j in i + 1 until prepared.size) {
            val (a, ka, ta) = prepared[i]
            val (b, kb, tb) = prepared[j]
            if (a.type != b.type || ka.isEmpty() || kb.isEmpty()) continue
            val minLen = minOf(ka.length, kb.length)
            // Containment only counts when the shorter title is substantial
            // (multi-word or long) — otherwise "Beelzebub" matches
            // "As Miss Beelzebub Likes", "Horizon" matches "Log Horizon", etc.
            val shorterTokens = if (ka.length <= kb.length) ta.size else tb.size
            val contains = minLen >= 10 &&
                (shorterTokens >= 2 || minLen >= 14) &&
                (ka.contains(kb) || kb.contains(ka))
            val similar = ka == kb ||
                contains ||
                (minLen >= 14 && kotlin.math.abs(ka.length - kb.length) <= 2 && levenshtein(ka, kb) <= 2) ||
                run {
                    val union = ta union tb
                    union.isNotEmpty() && (ta intersect tb).size.toFloat() / union.size >= 0.75f
                }
            if (similar) result.add(a to b)
        }
    }
    return result
}

package org.stypox.dicio.skills.notes

import java.text.Normalizer

/**
 * Fork: matches a spoken list or item name against the existing ones. Pure Kotlin, so it is
 * unit-testable. "Einkaufsliste", "einkaufs liste" and "Einkauf" all get the same key.
 */
object NameMatcher {
    sealed interface Match {
        /** close enough: act on it */
        data class Close(val name: String) : Match
        /** maybe meant: ask first */
        data class Maybe(val name: String) : Match
        data object None : Match
    }

    fun resolve(spoken: String, names: List<String>): Match {
        val said = key(spoken)
        if (said.isEmpty()) return Match.None
        val best = names.maxByOrNull { similarity(said, key(it)) } ?: return Match.None
        val sim = similarity(said, key(best))
        return when {
            sim >= CLOSE -> Match.Close(best)
            sim >= MAYBE -> Match.Maybe(best)
            else -> Match.None
        }
    }

    /** lowercase, no accents or punctuation, no spaces, no "liste"/"list" at the end */
    fun key(name: String): String {
        var k = Normalizer.normalize(name.replace("ß", "ss"), Normalizer.Form.NFD)
            .replace(DIACRITICS, "")
            .lowercase()
            .replace(NOT_LETTER, "")
        for (suffix in LIST_SUFFIXES) {
            if (k.length > suffix.length && k.endsWith(suffix)) {
                k = k.removeSuffix(suffix)
                break
            }
        }
        // German linking s: "einkaufs(liste)" = "einkauf"
        return k.removeSuffix("s").ifEmpty { k }
    }

    fun similarity(a: String, b: String): Float {
        if (a == b) return 1f
        if (a.isEmpty() || b.isEmpty()) return 0f
        if (a.length >= 3 && b.length >= 3 && (a.contains(b) || b.contains(a))) return 0.85f
        return 1f - levenshtein(a, b).toFloat() / maxOf(a.length, b.length)
    }

    private fun levenshtein(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(current[j - 1] + 1, previous[j] + 1, previous[j - 1] + cost)
            }
            previous = current
        }
        return previous[b.length]
    }

    private const val CLOSE = 0.75f
    private const val MAYBE = 0.5f
    private val LIST_SUFFIXES = listOf("liste", "list")
    private val DIACRITICS = Regex("\\p{Mn}+")
    private val NOT_LETTER = Regex("[^\\p{L}\\p{N}]")
}

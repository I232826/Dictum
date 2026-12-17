package org.stypox.dicio.io.wake.sherpa

import java.io.InputStream
import java.text.Normalizer

/**
 * Fork: splits English wake phrases into the SentencePiece pieces that the sherpa-onnx keyword
 * spotter expects (it does not tokenize keywords itself). The model's `bpe.model` is a
 * SentencePiece *unigram* model, so each word is segmented with Viterbi over piece
 * log-probabilities, which reproduces the model's reference `keywords.txt` exactly.
 */
class UnigramTokenizer(vocab: InputStream) {
    private val scores: Map<String, Float> = vocab.bufferedReader().useLines { lines ->
        lines.filter { it.isNotBlank() }
            .associate { line ->
                val (piece, score) = line.split('\t')
                piece to score.toFloat()
            }
    }
    private val maxPieceLength = scores.keys.maxOf { it.length }

    /** Uppercase A-Z and apostrophes only, accents removed ("Café" -> "CAFE"). */
    fun normalize(phrase: String): String =
        Normalizer.normalize(phrase, Normalizer.Form.NFD)
            .replace(DIACRITICS, "")
            .uppercase()
            .replace(NOT_ALLOWED, " ")
            .trim()
            .replace(SPACES, " ")

    /** @return the pieces, or null if some word can't be built from the vocabulary */
    fun tokenize(phrase: String): List<String>? {
        val words = normalize(phrase).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) {
            return null
        }
        return words.flatMap { segment(WORD_START + it) ?: return null }
    }

    private fun segment(word: String): List<String>? {
        val n = word.length
        val best = FloatArray(n + 1) { Float.NEGATIVE_INFINITY }
        val from = IntArray(n + 1) { -1 }
        best[0] = 0f
        for (end in 1..n) {
            for (start in maxOf(0, end - maxPieceLength)..<end) {
                if (best[start] == Float.NEGATIVE_INFINITY) continue
                val score = scores[word.substring(start, end)] ?: continue
                if (best[start] + score > best[end]) {
                    best[end] = best[start] + score
                    from[end] = start
                }
            }
        }
        if (from[n] < 0) {
            return null
        }
        val pieces = ArrayList<String>()
        var end = n
        while (end > 0) {
            val start = from[end]
            pieces.add(word.substring(start, end))
            end = start
        }
        return pieces.asReversed()
    }

    companion object {
        private const val WORD_START = "▁" // SentencePiece's "▁"
        private val DIACRITICS = Regex("\\p{Mn}+")
        private val NOT_ALLOWED = Regex("[^A-Z' ]")
        private val SPACES = Regex(" +")
    }
}

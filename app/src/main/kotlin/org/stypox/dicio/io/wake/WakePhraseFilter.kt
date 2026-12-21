package org.stypox.dicio.io.wake

/**
 * Fork: when the speech model is already loaded, listening starts the moment the wake word is
 * detected and often still hears its end ("Hey Computer.", "Excuse me. Hey Computer, stell einen
 * Timer"). This removes the wake phrase (and anything before it) from the start of what was heard.
 */
object WakePhraseFilter {
    /** The phrase is only removed if it ends within this many words from the start. */
    private const val MAX_WORDS_BEFORE = 3

    private val WORD = Regex("""[\p{L}\p{N}']+""")

    /**
     * @return [text] without a leading wake phrase, trimmed of punctuation and spaces at its start;
     * [text] itself if no wake phrase is found near its start
     */
    fun strip(text: String, wakePhrases: List<String>): String {
        val words = WORD.findAll(text).toList()
        val lowerWords = words.map { it.value.lowercase() }
        var cutAfter = -1 // index of the last word to remove
        for (phrase in wakePhrases) {
            val phraseWords = WORD.findAll(phrase).map { it.value.lowercase() }.toList()
            if (phraseWords.isEmpty()) {
                continue
            }
            for (start in 0..MAX_WORDS_BEFORE) {
                val end = start + phraseWords.size
                if (end > lowerWords.size) {
                    break
                }
                if (lowerWords.subList(start, end) == phraseWords) {
                    cutAfter = maxOf(cutAfter, end - 1)
                    break
                }
            }
            // also the last word alone at the very start ("Computer, stell einen Timer"), which is
            // what remains when only the end of the wake phrase was heard
            if (phraseWords.size > 1 && lowerWords.firstOrNull() == phraseWords.last()) {
                cutAfter = maxOf(cutAfter, 0)
            }
        }
        if (cutAfter < 0) {
            return text
        }
        return text.substring(words[cutAfter].range.last + 1)
            .trimStart { !it.isLetterOrDigit() }
    }

    /**
     * Applies [strip] to every alternative and drops the ones that become empty.
     */
    fun strip(
        utterances: List<Pair<String, Float>>,
        wakePhrases: List<String>,
    ): List<Pair<String, Float>> =
        utterances
            .map { (text, confidence) -> Pair(strip(text, wakePhrases), confidence) }
            .filter { (text, _) -> text.isNotBlank() }
}

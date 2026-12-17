package org.stypox.dicio.skills.search

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import org.dicio.numbers.unit.Number
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.AlwaysWorstScore
import org.dicio.skill.skill.FloatScore
import org.dicio.skill.skill.Score
import org.dicio.skill.skill.Skill
import org.dicio.skill.skill.SkillInfo
import org.dicio.skill.skill.SkillOutput
import org.dicio.skill.skill.Specificity
import org.stypox.dicio.R
import org.stypox.dicio.util.getString
import kotlinx.coroutines.delay
import java.text.Normalizer

object BrowserClickInfo : SkillInfo("browser_click") {
    override fun name(context: Context) =
        context.getString(R.string.skill_name_browser_click)

    override fun sentenceExample(context: Context) =
        context.getString(R.string.skill_sentence_example_browser_click)

    @Composable
    override fun icon() = rememberVectorPainter(Icons.Default.TouchApp)

    // works in every language: it matches against the text on the page
    override fun build(ctx: SkillContext): Skill<*> = BrowserClickSkill()
}

/**
 * Fork: presses a button or link in the search browser by saying its text. "5" presses the
 * button labelled 5 (also when speech recognition writes "fünf"), "Ablehnen" or "klick auf
 * Alle ablehnen" press those. With a command word ("klick", "drück", "tap", ...) the text may be
 * approximate; without one it has to match exactly, so normal sentences are not taken over.
 * Only active while the panel is open.
 */
class BrowserClickSkill : Skill<String>(BrowserClickInfo, Specificity.HIGH) {

    override fun score(ctx: SkillContext, input: String): Pair<Score, String> {
        if (!SearchBrowser.isOpen) {
            return Pair(AlwaysWorstScore, input)
        }
        val match = ClickMatcher.match(ctx, input, SearchBrowser.visibleClickables)
        return Pair(if (match.score > 0f) FloatScore(match.score) else AlwaysWorstScore, input)
    }

    override suspend fun generateOutput(ctx: SkillContext, inputData: String): SkillOutput {
        // read the page again: the cached list can be a second old
        var clickables = SearchBrowser.readClickables()
        var target = ClickMatcher.match(ctx, inputData, clickables).target
        if (target == null) {
            delay(RETRY_MILLIS) // the page may be shifted for a moment (keyboard, new bubble)
            clickables = SearchBrowser.readClickables()
            target = ClickMatcher.match(ctx, inputData, clickables).target
        }
        if (target != null && SearchBrowser.tap(target)) {
            return BrowserCommandOutput(
                message = ctx.getString(R.string.skill_browser_pressed, target.text),
                speak = false,
                bubbleId = SearchBrowser.claim(),
            )
        }

        // say what can be pressed, so that the user knows what to say
        val names = clickables.map { it.text.take(MAX_LISTED_LENGTH) }.distinct().take(MAX_LISTED)
        return BrowserCommandOutput(
            message = if (names.isEmpty()) {
                ctx.getString(R.string.skill_browser_nothing_to_press)
            } else {
                ctx.getString(R.string.skill_browser_can_press, names.joinToString(", "))
            },
            speak = true,
            bubbleId = SearchBrowser.claim(),
        )
    }

    companion object {
        private const val MAX_LISTED = 8
        private const val MAX_LISTED_LENGTH = 40
        private const val RETRY_MILLIS = 500L
    }
}

internal object ClickMatcher {
    class Match(val score: Float, val target: Clickable?)

    private const val SCORE_COMMANDED_EXACT = 1.0f
    private const val SCORE_BARE_EXACT = 0.9f // a bit below the browser commands' own sentences
    private const val SCORE_COMMANDED_NO_MATCH = 0.86f // still ours: answers what can be pressed
    private const val MIN_SIMILARITY = 0.75f

    // normalized (no accents, lowercase): "drück" -> "druck", "wähle" -> "wahle"
    private val PREFIXES = listOf(
        "klicke auf", "klick auf", "klicke", "klick", "drucke auf", "druck auf", "drucke", "druck",
        "druecke auf", "drueck auf", "druecke", "drueck",
        "tippe auf", "tipp auf", "tippe", "tipp", "wahle", "wahl",
        "click on", "click", "press", "tap on", "tap", "push", "hit", "choose", "select",
    )
    private val SUFFIXES = listOf("drucken", "druecken", "klicken", "anklicken", "antippen", "tippen", "auswahlen")
    private val FILLERS = setOf(
        "den", "die", "das", "dem", "auf", "the", "on", "button", "knopf", "taste",
        "schaltflache", "link", "feld",
    )
    private val DIACRITICS = Regex("\\p{Mn}+")
    private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val DIGITS = Regex("\\d+")

    fun normalize(text: String): String =
        Normalizer.normalize(text.replace("ß", "ss"), Normalizer.Form.NFD)
            .replace(DIACRITICS, "")
            .lowercase()
            .replace(NOT_WORD, " ")
            .trim()

    /** whether [input] names something on the page well enough to press it */
    fun hasVisibleMatch(ctx: SkillContext, input: String, clickables: List<Clickable>): Boolean =
        match(ctx, input, clickables).target != null

    fun match(ctx: SkillContext, input: String, clickables: List<Clickable>): Match {
        var text = normalize(input)
        var commanded = false
        PREFIXES.firstOrNull { text == it || text.startsWith("$it ") }?.let {
            text = text.removePrefix(it).trim()
            commanded = true
        }
        SUFFIXES.firstOrNull { text == it || text.endsWith(" $it") }?.let {
            text = text.removeSuffix(it).trim()
            commanded = true
        }
        val said = text // the label itself may contain filler words, e.g. "Hidden link"
        val words = text.split(' ').filter { it.isNotEmpty() }.toMutableList()
        while (words.isNotEmpty() && words.first() in FILLERS) words.removeAt(0)
        while (words.isNotEmpty() && words.last() in FILLERS) words.removeAt(words.size - 1)
        text = words.joinToString(" ")

        val noMatch = Match(if (commanded) SCORE_COMMANDED_NO_MATCH else 0f, null)
        if (text.isEmpty()) {
            return noMatch
        }
        // "fünf" should press the button labelled "5"
        val candidates = listOfNotNull(said, text, numberIn(ctx, text)).distinct()

        var best: Clickable? = null
        var bestSimilarity = 0f
        for (clickable in clickables) {
            val label = normalize(clickable.text)
            if (label.isEmpty()) continue
            val similarity = candidates.maxOf { similarity(it, label) }
            if (similarity > bestSimilarity) {
                bestSimilarity = similarity
                best = clickable
            }
        }

        return when {
            bestSimilarity >= 1f ->
                Match(if (commanded) SCORE_COMMANDED_EXACT else SCORE_BARE_EXACT, best)
            // with a command word and something matching on the page, this is surely meant
            // (the translation skill would otherwise take any "... auf ...")
            commanded && bestSimilarity >= MIN_SIMILARITY -> Match(SCORE_COMMANDED_EXACT, best)
            else -> noMatch
        }
    }

    /** @return the digits if [text] is just one integer ("fünf", "5", "die fünf"), else null */
    private fun numberIn(ctx: SkillContext, text: String): String? {
        if (DIGITS.matches(text)) return null // already digits
        val parts = ctx.parserFormatter?.extractNumber(text)?.integerOnly(true)
            ?.parseMixedWithText() ?: return null
        val numbers = parts.filterIsInstance<Number>()
        val rest = parts.filterIsInstance<String>().joinToString("").trim()
        if (numbers.size != 1 || !numbers[0].isInteger || rest.isNotEmpty()) return null
        return numbers[0].integerValue().toString()
    }

    /** 1 for the same text; words said that are all in a longer label count as close, too */
    private fun similarity(said: String, label: String): Float {
        if (said == label) return 1f
        val saidWords = said.split(' ')
        val labelWords = label.split(' ')
        val contained = if (labelWords.containsAll(saidWords)) {
            0.75f + 0.2f * saidWords.size / labelWords.size
        } else 0f
        val maxLength = maxOf(said.length, label.length)
        val edit = 1f - levenshtein(said, label).toFloat() / maxLength
        return maxOf(contained, edit).coerceAtMost(0.99f)
    }

    private fun levenshtein(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                current[j] = minOf(
                    previous[j] + 1,
                    current[j - 1] + 1,
                    previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1,
                )
            }
            previous = current
        }
        return previous[b.length]
    }
}

package org.stypox.dicio.skills.search

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.AlwaysWorstScore
import org.dicio.skill.skill.InteractionPlan
import org.dicio.skill.skill.Score
import org.dicio.skill.skill.Skill
import org.dicio.skill.skill.SkillInfo
import org.dicio.skill.skill.SkillOutput
import org.dicio.skill.standard.StandardRecognizerData
import org.dicio.skill.standard.StandardRecognizerSkill
import org.stypox.dicio.R
import org.stypox.dicio.sentences.Sentences
import org.stypox.dicio.sentences.Sentences.BrowserControl
import org.stypox.dicio.util.ShareUtils
import org.stypox.dicio.util.getString

object BrowserControlInfo : SkillInfo("browser_control") {
    override fun name(context: Context) =
        context.getString(R.string.skill_name_browser_control)

    override fun sentenceExample(context: Context) =
        context.getString(R.string.skill_sentence_example_browser_control)

    @Composable
    override fun icon() = rememberVectorPainter(Icons.Default.Public)

    override fun build(ctx: SkillContext): Skill<*>? {
        val data = Sentences.BrowserControl[ctx.sentencesLanguage] ?: return null
        return BrowserControlSkill(BrowserControlInfo, data)
    }
}

/**
 * Fork: drives the embedded search browser ([SearchBrowser]) by voice: scrolling, next page,
 * opening a result, back/forward, zoom, continuing in the real browser and closing. Only matches
 * while the panel is open, so that e.g. "go back" or "open the second" mean nothing otherwise.
 */
class BrowserControlSkill(
    correspondingSkillInfo: SkillInfo,
    data: StandardRecognizerData<BrowserControl>,
) : StandardRecognizerSkill<BrowserControl>(correspondingSkillInfo, data) {

    override fun score(ctx: SkillContext, input: String): Pair<Score, BrowserControl> {
        val result = super.score(ctx, input)
        val usable = when (val command = result.second) {
            // "open in browser" also works after the panel was closed, with the last search
            is BrowserControl.OpenInBrowser -> SearchBrowser.isOpen || SearchBrowser.lastQuery != null
            // avoid taking "open YouTube" from the open-app skill: only numbers are results
            // "open the second" is about search results: on other pages a button "2" wins
            is BrowserControl.OpenResult ->
                (SearchBrowser.isOnResultsPage || SearchBrowser.hasResults) &&
                    parseIndex(ctx, command.index) != null &&
                    !(SearchBrowser.isOpen &&
                        ClickMatcher.hasVisibleMatch(ctx, input, SearchBrowser.visibleClickables))
            else -> SearchBrowser.isOpen
        }
        return if (usable) result else Pair(AlwaysWorstScore, result.second)
    }

    override suspend fun generateOutput(ctx: SkillContext, inputData: BrowserControl): SkillOutput {
        val ok: Boolean
        @StringRes val done: Int
        @StringRes val failed: Int
        var formatArg: Int? = null

        when (inputData) {
            is BrowserControl.Down -> {
                ok = SearchBrowser.scroll(down = true)
                done = R.string.skill_browser_scrolled_down
                failed = R.string.skill_browser_failed
            }
            is BrowserControl.Up -> {
                ok = SearchBrowser.scroll(down = false)
                done = R.string.skill_browser_scrolled_up
                failed = R.string.skill_browser_failed
            }
            is BrowserControl.Top -> {
                ok = SearchBrowser.scroll(down = false, all = true)
                done = R.string.skill_browser_top
                failed = R.string.skill_browser_failed
            }
            is BrowserControl.Bottom -> {
                ok = SearchBrowser.scroll(down = true, all = true)
                done = R.string.skill_browser_bottom
                failed = R.string.skill_browser_failed
            }
            is BrowserControl.NextPage -> {
                ok = SearchBrowser.nextPage()
                done = R.string.skill_browser_next_page
                failed = R.string.skill_browser_no_next_page
            }
            is BrowserControl.OpenResult -> {
                val index = parseIndex(ctx, inputData.index) ?: 0
                formatArg = index
                ok = SearchBrowser.openResult(index)
                done = R.string.skill_browser_opening_result
                failed = R.string.skill_browser_no_result
            }
            is BrowserControl.Back -> {
                ok = SearchBrowser.back()
                done = R.string.skill_browser_back
                failed = R.string.skill_browser_no_back
            }
            is BrowserControl.Forward -> {
                ok = SearchBrowser.forward()
                done = R.string.skill_browser_forward
                failed = R.string.skill_browser_no_forward
            }
            is BrowserControl.ZoomIn -> {
                ok = SearchBrowser.zoom(zoomIn = true)
                done = R.string.skill_browser_zoom_in
                failed = R.string.skill_browser_no_zoom
            }
            is BrowserControl.ZoomOut -> {
                ok = SearchBrowser.zoom(zoomIn = false)
                done = R.string.skill_browser_zoom_out
                failed = R.string.skill_browser_no_zoom
            }
            is BrowserControl.OpenInBrowser -> {
                val url = SearchBrowser.urlForExternalBrowser()
                    ?: return BrowserMessageOutput(R.string.skill_browser_failed)
                ShareUtils.openUrlInBrowser(ctx.android, url)
                return BrowserMessageOutput(R.string.skill_browser_opened_in_browser)
            }
            is BrowserControl.Close -> {
                SearchBrowser.close()
                return BrowserMessageOutput(R.string.skill_browser_closed)
            }
        }

        val message = if (formatArg == null) {
            ctx.getString(if (ok) done else failed)
        } else {
            ctx.getString(if (ok) done else failed, formatArg)
        }
        return BrowserCommandOutput(
            message = message,
            // stay quiet while things work, so that commands can follow each other quickly
            speak = !ok,
            bubbleId = SearchBrowser.claim(),
        )
    }

    private fun parseIndex(ctx: SkillContext, text: String?): Int? {
        if (text.isNullOrBlank()) return null
        val number = ctx.parserFormatter
            ?.extractNumber(text)
            ?.preferOrdinal(true)
            ?.integerOnly(true)
            ?.parseFirstIfInteger()
            ?: DIGITS.find(text)?.value?.toLongOrNull()
            ?: ordinalWord(text)
        return number?.takeIf { it in 1..MAX_RESULT }?.toInt()
    }

    /** "erster", "zweiten", "third", ...: in case the number parser doesn't take them */
    private fun ordinalWord(text: String): Long? {
        val word = ClickMatcher.normalize(text).split(' ').lastOrNull() ?: return null
        return ORDINAL_STEMS.entries.firstOrNull { (stem, _) -> word.startsWith(stem) }?.value
    }

    companion object {
        private val DIGITS = Regex("\\d+")
        private const val MAX_RESULT = 100L
        // normalized (no umlauts): "fünfte" -> "funfte"
        private val ORDINAL_STEMS = linkedMapOf(
            "erst" to 1L, "zweit" to 2L, "dritt" to 3L, "viert" to 4L, "funft" to 5L,
            "fuenft" to 5L, "sechst" to 6L, "siebt" to 7L, "acht" to 8L, "neunt" to 9L,
            "zehnt" to 10L, "first" to 1L, "second" to 2L, "third" to 3L, "fourth" to 4L,
            "fifth" to 5L, "sixth" to 6L, "seventh" to 7L, "eighth" to 8L, "ninth" to 9L,
            "tenth" to 10L,
        )
    }
}

/** A command was run on the panel: show what happened, then the panel itself. */
data class BrowserCommandOutput(
    private val message: String,
    private val speak: Boolean,
    private val bubbleId: Long,
) : SkillOutput {
    override fun getSpeechOutput(ctx: SkillContext): String = if (speak) message else ""

    // hands-free: keep listening for the next command
    override fun getInteractionPlan(ctx: SkillContext): InteractionPlan =
        InteractionPlan.Continue(reopenMicrophone = true)

    @Composable
    override fun GraphicalOutput(ctx: SkillContext) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SearchBrowserPanel(bubbleId)
        }
    }
}

/** The panel was closed or handed over to the real browser. */
data class BrowserMessageOutput(@param:StringRes private val message: Int) : SkillOutput {
    override fun getSpeechOutput(ctx: SkillContext): String = ctx.getString(message)

    @Composable
    override fun GraphicalOutput(ctx: SkillContext) {
        Text(
            text = getSpeechOutput(ctx),
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

package org.stypox.dicio.skills.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.core.net.toUri
import org.stypox.dicio.util.ConnectionUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.InteractionPlan
import org.dicio.skill.skill.SkillOutput
import org.dicio.skill.skill.Specificity
import org.stypox.dicio.R
import org.stypox.dicio.io.graphical.HeadlineSpeechSkillOutput
import org.stypox.dicio.sentences.Sentences
import org.stypox.dicio.skills.search.SearchOutput.Data
import org.stypox.dicio.util.RecognizeEverythingSkill
import org.stypox.dicio.util.ShareUtils
import org.stypox.dicio.util.getString

sealed interface SearchOutput : SkillOutput {

    // fork: redesigned results (domain, 2-line title, snippet, "show more", "search in browser")
    data class Results(private val query: String, private val results: List<Data>) : SearchOutput {
        override fun getSpeechOutput(ctx: SkillContext): String =
            ctx.getString(R.string.skill_search_here_is_what_i_found)

        // keep listening, so that e.g. "open the second result" can follow hands-free
        override fun getInteractionPlan(ctx: SkillContext): InteractionPlan =
            // fork: the search is done, so end a retry ("what should I search?") follow-up,
            // whose catch-all skill would otherwise search every later sentence word for word;
            // keep listening for browser commands
            InteractionPlan.FinishSubInteraction(reopenMicrophone = true)

        @Composable
        override fun GraphicalOutput(ctx: SkillContext) {
            var expanded by rememberSaveable { mutableStateOf(false) }
            val shown = if (expanded) results else results.take(COLLAPSED_COUNT)

            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = ctx.getString(R.string.skill_search_results_for, query),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                shown.forEachIndexed { i, result ->
                    if (i > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    SearchResult(result)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!expanded && results.size > COLLAPSED_COUNT) {
                        TextButton(onClick = { expanded = true }) {
                            Text(ctx.getString(
                                R.string.skill_search_show_more, results.size - COLLAPSED_COUNT
                            ))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    SearchInBrowserButton(ctx, query)
                }
            }
        }
    }

    object NoSearchTerm : SearchOutput, HeadlineSpeechSkillOutput {
        override fun getSpeechOutput(ctx: SkillContext): String =
            ctx.getString(R.string.skill_search_what_question)

        override fun getInteractionPlan(ctx: SkillContext): InteractionPlan =
            getRetryInteractionPlan(ctx)
    }

    data class NoResultAskAgain(private val query: String) : SearchOutput {
        override fun getSpeechOutput(ctx: SkillContext): String =
            ctx.getString(R.string.skill_search_no_results)

        override fun getInteractionPlan(ctx: SkillContext): InteractionPlan =
            getRetryInteractionPlan(ctx)

        @Composable
        override fun GraphicalOutput(ctx: SkillContext) =
            MessageWithBrowserButton(ctx, getSpeechOutput(ctx), query)
    }

    data class NoResultStop(private val query: String) : SearchOutput {
        override fun getSpeechOutput(ctx: SkillContext): String =
            ctx.getString(R.string.skill_search_no_results_stop)

        @Composable
        override fun GraphicalOutput(ctx: SkillContext) =
            MessageWithBrowserButton(ctx, getSpeechOutput(ctx), query)
    }

    /**
     * DuckDuckGo refused the app's request: show its real page in the embedded browser instead,
     * and listen right away so that it can be driven by voice ("scroll down", "open the second").
     */
    data class RecaptchaRequested(
        private val query: String,
        private val bubbleId: Long,
    ) : SearchOutput {
        override fun getSpeechOutput(ctx: SkillContext): String =
            ctx.getString(R.string.skill_search_here_is_what_i_found)

        override fun getInteractionPlan(ctx: SkillContext): InteractionPlan =
            // fork: the search is done, so end a retry ("what should I search?") follow-up,
            // whose catch-all skill would otherwise search every later sentence word for word;
            // keep listening for browser commands
            InteractionPlan.FinishSubInteraction(reopenMicrophone = true)

        @Composable
        override fun GraphicalOutput(ctx: SkillContext) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = ctx.getString(R.string.skill_search_results_for, query),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                SearchBrowserPanel(bubbleId)
                if (SearchBrowser.ownerId == bubbleId) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Spacer(Modifier.weight(1f))
                        SearchInBrowserButton(ctx, query)
                    }
                }
            }
        }
    }


    class Data (
        val title: String,
        val thumbnailUrl: String,
        val url: String,
        val description: String,
    )

    companion object {
        private fun getRetryInteractionPlan(ctx: SkillContext): InteractionPlan {
            val searchAnythingSkill = object : RecognizeEverythingSkill(SearchInfo) {
                override suspend fun generateOutput(
                    ctx: SkillContext,
                    inputData: String
                ): SkillOutput {
                    // if the search fails again, do not ask the user to retry, to avoid going
                    // on indefinitely
                    return searchOnDuckDuckGo(ctx, inputData, askAgainIfNoResult = false)
                }
            }

            return InteractionPlan.StartSubInteraction(
                reopenMicrophone = true,
                nextSkills = listOf(
                    SearchSkill(
                        correspondingSkillInfo = SearchInfo,
                        data = Sentences.Search[ctx.sentencesLanguage]!!,
                        // increase the specificity from LOW to MEDIUM on purpose, so that this has
                        // priority over searchAnythingSkill
                        specificity = Specificity.MEDIUM,
                        // if the search fails again, do not ask the user to retry, to avoid going
                        // on indefinitely
                        askAgainIfNoResult = false,
                    ),
                    searchAnythingSkill,
                ),
            )
        }
    }
}

private const val COLLAPSED_COUNT = 3
private const val BROWSER_SEARCH_URL = "https://duckduckgo.com/?q="

@Composable
private fun SearchResult(data: Data) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable { ShareUtils.openUrlInBrowser(context, data.url) }
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                AsyncImage(
                    model = data.thumbnailUrl,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = domainOf(data.url),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = data.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        if (data.description.isNotBlank()) {
            Text(
                text = data.description,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun SearchInBrowserButton(ctx: SkillContext, query: String) {
    val context = LocalContext.current
    FilledTonalButton(
        onClick = {
            ShareUtils.openUrlInBrowser(
                context, BROWSER_SEARCH_URL + ConnectionUtils.urlEncode(query)
            )
        },
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
    ) {
        Icon(
            imageVector = Icons.Default.Search,
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(ctx.getString(R.string.skill_search_open_browser))
    }
}

@Composable
private fun MessageWithBrowserButton(ctx: SkillContext, message: String, query: String) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        SearchInBrowserButton(ctx, query)
    }
}

private fun domainOf(url: String): String =
    (url.toUri().host ?: url).removePrefix("www.")

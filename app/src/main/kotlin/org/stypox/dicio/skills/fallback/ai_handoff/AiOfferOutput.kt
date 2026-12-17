package org.stypox.dicio.skills.fallback.ai_handoff

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.InteractionPlan
import org.dicio.skill.skill.Skill
import org.dicio.skill.skill.SkillOutput
import org.dicio.skill.standard.StandardRecognizerData
import org.dicio.skill.standard.StandardRecognizerSkill
import org.stypox.dicio.R
import org.stypox.dicio.io.graphical.Headline
import org.stypox.dicio.io.graphical.HeadlineSpeechSkillOutput
import org.stypox.dicio.sentences.Sentences.UtilAiOrBrowser
import org.stypox.dicio.sentences.Sentences.UtilYesNo
import org.stypox.dicio.skills.search.SearchBrowser
import org.stypox.dicio.skills.search.SearchBrowserPanel
import org.stypox.dicio.skills.search.duckDuckGoLocale
import org.stypox.dicio.skills.search.searchOnDuckDuckGo
import org.stypox.dicio.util.RecognizeYesNoSkill
import org.stypox.dicio.util.getString

/**
 * Fork: "I can't do that. Ask Claude or search in the browser?", answered by voice ("Claude",
 * "Browser", "no") or with the buttons. With no AI app installed, or in a language without
 * sentences for the choice, only one thing is offered and the answer is yes/no.
 *
 * Nothing the user said is given to the AI app. Searching sends [query] to DuckDuckGo, like the
 * search skill does, and only when the user picks it.
 */
class AiOfferOutput(
    private val target: AiTarget?,
    private val query: String,
    private val yesNoData: StandardRecognizerData<UtilYesNo>,
    private val choiceData: StandardRecognizerData<UtilAiOrBrowser>?,
) : SkillOutput {
    private val offersBoth = target != null && choiceData != null
    private val offersBrowser = target == null || choiceData != null

    override fun getSpeechOutput(ctx: SkillContext): String = when {
        offersBoth -> ctx.getString(R.string.skill_ai_handoff_offer_choice, target!!.label)
        target != null -> ctx.getString(R.string.skill_ai_handoff_offer, target.label)
        else -> ctx.getString(R.string.skill_ai_handoff_offer_browser)
    }

    override fun getInteractionPlan(ctx: SkillContext): InteractionPlan {
        val answer: Skill<*> = if (offersBoth) {
            object : StandardRecognizerSkill<UtilAiOrBrowser>(AiHandoffInfo, choiceData!!) {
                override suspend fun generateOutput(
                    ctx: SkillContext,
                    inputData: UtilAiOrBrowser,
                ): SkillOutput = when (inputData) {
                    is UtilAiOrBrowser.Ai -> openAi(ctx)
                    is UtilAiOrBrowser.Browser -> searchOnDuckDuckGo(ctx, query, false)
                    is UtilAiOrBrowser.No -> AiDeclinedOutput
                }
            }
        } else {
            object : RecognizeYesNoSkill(AiHandoffInfo, yesNoData) {
                override suspend fun generateOutput(ctx: SkillContext, inputData: Boolean) = when {
                    !inputData -> AiDeclinedOutput
                    target != null -> openAi(ctx)
                    else -> searchOnDuckDuckGo(ctx, query, false)
                }
            }
        }
        return InteractionPlan.ReplaceSubInteraction(
            reopenMicrophone = true,
            nextSkills = listOf(answer),
        )
    }

    private fun openAi(ctx: SkillContext): SkillOutput =
        AiOpenedOutput(target!!, AiLauncher.launch(ctx.android, target))

    @Composable
    override fun GraphicalOutput(ctx: SkillContext) {
        val scope = rememberCoroutineScope()
        var panelId by remember { mutableLongStateOf(0L) }
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Headline(text = getSpeechOutput(ctx))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (target != null) {
                    FilledTonalButton(onClick = { AiLauncher.launch(ctx.android, target) }) {
                        Text(ctx.getString(R.string.skill_ai_handoff_open_button, target.label))
                    }
                }
                if (offersBrowser && query.isNotBlank()) {
                    FilledTonalButton(onClick = {
                        scope.launch {
                            panelId = SearchBrowser.startSearch(query, duckDuckGoLocale(ctx))
                        }
                    }) {
                        Text(ctx.getString(R.string.skill_ai_handoff_browser_button))
                    }
                }
            }
            if (panelId != 0L) {
                SearchBrowserPanel(panelId)
            }
        }
    }
}

/** The AI app was opened, or opening it failed. */
class AiOpenedOutput(
    private val target: AiTarget,
    private val route: AiLauncher.Route,
) : HeadlineSpeechSkillOutput {
    override fun getSpeechOutput(ctx: SkillContext): String = when (route) {
        AiLauncher.Route.FAILED -> ctx.getString(R.string.skill_ai_handoff_failed, target.label)
        else -> ctx.getString(R.string.skill_ai_handoff_opening, target.label)
    }
}

/** The user wanted neither. */
object AiDeclinedOutput : HeadlineSpeechSkillOutput {
    override fun getSpeechOutput(ctx: SkillContext): String =
        ctx.getString(R.string.skill_ai_handoff_declined)
}

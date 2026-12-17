package org.stypox.dicio.skills.fallback.ai_handoff

import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.InteractionPlan
import org.dicio.skill.skill.SkillOutput
import org.dicio.skill.standard.StandardRecognizerData
import org.stypox.dicio.R
import org.stypox.dicio.io.graphical.HeadlineSpeechSkillOutput
import org.stypox.dicio.sentences.Sentences.UtilYesNo
import org.stypox.dicio.util.RecognizeYesNoSkill
import org.stypox.dicio.util.getString

/** "I can't do that. Open Claude?" followed by a yes/no sub-interaction. */
class AiOfferOutput(
    private val target: AiTarget,
    private val yesNoData: StandardRecognizerData<UtilYesNo>,
) : HeadlineSpeechSkillOutput {
    override fun getSpeechOutput(ctx: SkillContext): String =
        ctx.getString(R.string.skill_ai_handoff_offer, target.label)

    override fun getInteractionPlan(ctx: SkillContext): InteractionPlan {
        val confirm = object : RecognizeYesNoSkill(AiHandoffInfo, yesNoData) {
            override suspend fun generateOutput(ctx: SkillContext, inputData: Boolean): SkillOutput =
                if (inputData) {
                    AiOpenedOutput(target, AiLauncher.launch(ctx.android, target))
                } else {
                    AiOpenedOutput(target, null)
                }
        }
        return InteractionPlan.ReplaceSubInteraction(
            reopenMicrophone = true,
            nextSkills = listOf(confirm),
        )
    }
}

/** [route] is null when the user declined. */
class AiOpenedOutput(
    private val target: AiTarget,
    private val route: AiLauncher.Route?,
) : HeadlineSpeechSkillOutput {
    override fun getSpeechOutput(ctx: SkillContext): String = when (route) {
        null -> ctx.getString(R.string.skill_ai_handoff_declined)
        AiLauncher.Route.FAILED -> ctx.getString(R.string.skill_ai_handoff_failed, target.label)
        else -> ctx.getString(R.string.skill_ai_handoff_opening, target.label)
    }
}

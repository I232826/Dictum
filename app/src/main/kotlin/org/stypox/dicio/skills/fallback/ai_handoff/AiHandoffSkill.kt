package org.stypox.dicio.skills.fallback.ai_handoff

import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.SkillInfo
import org.dicio.skill.skill.SkillOutput
import org.dicio.skill.standard.StandardRecognizerData
import org.stypox.dicio.sentences.Sentences.UtilAiOrBrowser
import org.stypox.dicio.sentences.Sentences.UtilYesNo
import org.stypox.dicio.skills.fallback.text.TextFallbackOutput
import org.stypox.dicio.util.RecognizeEverythingSkill

/**
 * Runs when no other skill matched. Offers to ask the user's AI app or to search the request in
 * the browser; if the user was already asked in the previous turn (and declined or was not
 * understood), falls back to the normal "I did not understand" behaviour so the assistant never
 * nags in a loop.
 */
class AiHandoffSkill(
    correspondingSkillInfo: SkillInfo,
    private val yesNoData: StandardRecognizerData<UtilYesNo>,
    /** null for languages without sentences for the choice: then only one thing is offered */
    private val choiceData: StandardRecognizerData<UtilAiOrBrowser>?,
) : RecognizeEverythingSkill(correspondingSkillInfo) {
    override suspend fun generateOutput(ctx: SkillContext, inputData: String): SkillOutput {
        if (ctx.previousOutput is AiOfferOutput) {
            return TextFallbackOutput(askToRepeat = true)
        }
        return AiOfferOutput(
            target = AiLauncher.installedTarget(ctx.android),
            query = inputData.trim(),
            yesNoData = yesNoData,
            choiceData = choiceData,
        )
    }
}

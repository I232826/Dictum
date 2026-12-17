package org.stypox.dicio.skills.fallback.ai_handoff

import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.SkillInfo
import org.dicio.skill.skill.SkillOutput
import org.dicio.skill.standard.StandardRecognizerData
import org.stypox.dicio.sentences.Sentences.UtilYesNo
import org.stypox.dicio.skills.fallback.text.TextFallbackOutput
import org.stypox.dicio.util.RecognizeEverythingSkill

/**
 * Runs when no other skill matched. Offers to open the user's AI app; if the user was already
 * asked in the previous turn (and declined or was not understood), falls back to the normal
 * "I did not understand" behaviour so the assistant never nags in a loop.
 */
class AiHandoffSkill(
    correspondingSkillInfo: SkillInfo,
    private val yesNoData: StandardRecognizerData<UtilYesNo>,
) : RecognizeEverythingSkill(correspondingSkillInfo) {
    override suspend fun generateOutput(ctx: SkillContext, inputData: String): SkillOutput {
        val target = AiLauncher.installedTarget(ctx.android)
        if (target == null || ctx.previousOutput is AiOfferOutput) {
            return TextFallbackOutput(askToRepeat = true)
        }
        return AiOfferOutput(target, yesNoData)
    }
}

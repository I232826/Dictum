package org.stypox.dicio.eval

import androidx.compose.runtime.Composable
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.InteractionPlan
import org.dicio.skill.skill.Score
import org.dicio.skill.skill.Skill
import org.dicio.skill.skill.SkillOutput
import org.stypox.dicio.di.LanguageSkillContext

/**
 * Fork: runs [inner] (built for an additional language) with its own [LanguageSkillContext],
 * whatever context the evaluator passes in, so that scoring, output and follow-up skills all
 * stay in that language.
 */
class LocalizedSkill<InputData>(
    private val inner: Skill<InputData>,
    val languageContext: LanguageSkillContext,
) : Skill<InputData>(inner.correspondingSkillInfo, inner.specificity) {

    override fun score(ctx: SkillContext, input: String): Pair<Score, InputData> =
        inner.score(languageContext, input)

    override suspend fun generateOutput(ctx: SkillContext, inputData: InputData): SkillOutput =
        LocalizedOutput(inner.generateOutput(languageContext, inputData), languageContext)
}

class LocalizedOutput(
    val inner: SkillOutput,
    val languageContext: LanguageSkillContext,
) : SkillOutput {

    override fun getSpeechOutput(ctx: SkillContext): String =
        inner.getSpeechOutput(languageContext)

    override fun getInteractionPlan(ctx: SkillContext): InteractionPlan =
        when (val plan = inner.getInteractionPlan(languageContext)) {
            is InteractionPlan.StartSubInteraction -> plan.copy(nextSkills = wrap(plan.nextSkills))
            is InteractionPlan.ReplaceSubInteraction -> plan.copy(nextSkills = wrap(plan.nextSkills))
            else -> plan
        }

    @Composable
    override fun GraphicalOutput(ctx: SkillContext) {
        inner.GraphicalOutput(languageContext)
    }

    private fun wrap(skills: List<Skill<*>>): List<Skill<*>> =
        skills.map { if (it is LocalizedSkill<*>) it else LocalizedSkill(it, languageContext) }

    companion object {
        /** Skills check `previousOutput` by type, so they must see the unwrapped output. */
        fun unwrap(output: SkillOutput?): SkillOutput? =
            (output as? LocalizedOutput)?.inner ?: output
    }
}

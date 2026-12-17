package org.stypox.dicio.skills.calculator

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.SkillOutput
import org.stypox.dicio.R
import org.stypox.dicio.io.graphical.Headline
import org.stypox.dicio.io.graphical.Subtitle
import org.stypox.dicio.util.getString

class CalculatorOutput(
    private val result: String?,
    private val spokenResult: String,
    private val inputInterpretation: String,
    /** fork: what to say when there is no result */
    @param:StringRes private val error: Int = R.string.skill_calculator_could_not_calculate,
) : SkillOutput {
    override fun getSpeechOutput(ctx: SkillContext) = if (result == null) {
        ctx.getString(error)
    } else {
        spokenResult
    }

    @Composable
    override fun GraphicalOutput(ctx: SkillContext) {
        if (result == null) {
            Column {
                if (inputInterpretation.isNotEmpty()) {
                    Subtitle(text = inputInterpretation)
                }
                Headline(text = getSpeechOutput(ctx))
            }
        } else {
            Column {
                Subtitle(text = inputInterpretation)
                Headline(text = result)
            }
        }
    }
}

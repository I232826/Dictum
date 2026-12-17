package org.stypox.dicio.skills.fallback.ai_handoff

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.Skill
import org.dicio.skill.skill.SkillInfo
import org.stypox.dicio.R
import org.stypox.dicio.sentences.Sentences
import org.stypox.dicio.skills.fallback.text.TextFallbackInfo

object AiHandoffInfo : SkillInfo("ai_handoff") {
    override fun name(context: Context) =
        context.getString(R.string.skill_fallback_name_ai_handoff)

    override fun sentenceExample(context: Context) = ""

    @Composable
    override fun icon() = rememberVectorPainter(Icons.Default.Mic)

    // Fallback skills must always build (SkillHandler uses `!!`), so degrade to the plain text
    // fallback when there is no yes/no grammar for this language or no AI app installed.
    override fun build(ctx: SkillContext): Skill<*> {
        val yesNoData = Sentences.UtilYesNo[ctx.sentencesLanguage]
            ?: return TextFallbackInfo.build(ctx)
        if (AiLauncher.installedTarget(ctx.android) == null) return TextFallbackInfo.build(ctx)
        return AiHandoffSkill(AiHandoffInfo, yesNoData)
    }
}

package org.stypox.dicio.skills.home_assistant

import org.dicio.skill.context.SkillContext
import org.stypox.dicio.R
import org.stypox.dicio.io.graphical.HeadlineSpeechSkillOutput
import org.stypox.dicio.util.getString

/** Fork: what the Home Assistant skill says (and shows as a headline). */
sealed interface HomeAssistantOutput : HeadlineSpeechSkillOutput {
    data object NotConfigured : HomeAssistantOutput {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_home_assistant_not_configured)
    }

    data object Unreachable : HomeAssistantOutput {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_home_assistant_unreachable)
    }

    data object BadToken : HomeAssistantOutput {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_home_assistant_bad_token)
    }

    data object Failed : HomeAssistantOutput {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_home_assistant_failed)
    }

    /** Home Assistant's own answer, already in the right language */
    data class Reply(val speech: String) : HomeAssistantOutput {
        override fun getSpeechOutput(ctx: SkillContext) =
            speech.ifBlank { ctx.getString(R.string.skill_home_assistant_done) }
    }
}

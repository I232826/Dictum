package org.stypox.dicio.skills.home_assistant

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.dicio.skill.context.SkillContext
import org.stypox.dicio.io.graphical.Headline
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

    /** "welche Geräte kennt Home Assistant": a few names by area spoken, all of them shown */
    data class Devices(val overview: HomeAssistantRegistry.Overview) : HomeAssistantOutput {
        override fun getSpeechOutput(ctx: SkillContext): String {
            val devices = overview.devices
            if (devices.isEmpty()) {
                return ctx.getString(R.string.skill_home_assistant_devices_none)
            }
            val spoken = devices.take(MAX_SPOKEN)
            val byArea = spoken.groupBy { it.area }.entries.joinToString("; ") { (area, list) ->
                val names = list.joinToString(", ") { it.name }
                if (area == null) names else "$area: $names"
            }
            val more = devices.size - spoken.size
            val list = if (more > 0) {
                byArea + "; " + ctx.getString(R.string.skill_home_assistant_devices_more, more)
            } else {
                byArea
            }
            return ctx.getString(R.string.skill_home_assistant_devices, devices.size, list)
        }

        @Composable
        override fun GraphicalOutput(ctx: SkillContext) {
            Column {
                Headline(text = ctx.getString(R.string.skill_home_assistant_devices_title, overview.devices.size))
                Spacer(modifier = Modifier.height(8.dp))
                HomeAssistantDeviceList(overview, HomeAssistantFilter.language(ctx.locale))
            }
        }
    }

    companion object {
        const val MAX_SPOKEN = 10
    }
}

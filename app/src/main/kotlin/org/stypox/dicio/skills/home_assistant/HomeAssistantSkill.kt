package org.stypox.dicio.skills.home_assistant

import kotlinx.coroutines.flow.first
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.AlwaysWorstScore
import org.dicio.skill.skill.Score
import org.dicio.skill.skill.SkillInfo
import org.dicio.skill.skill.SkillOutput
import org.dicio.skill.standard.StandardRecognizerData
import org.dicio.skill.standard.StandardRecognizerSkill
import org.stypox.dicio.sentences.Sentences.HomeAssistant
import org.stypox.dicio.skills.home_assistant.HomeAssistantInfo.homeAssistantDataStore

/**
 * Fork: smart home control through Home Assistant. The skill only recognizes that a sentence is a
 * smart home command (switch, open/close, lock, dim/set, status, or "Home Assistant, ...") and
 * hands the whole sentence to Home Assistant's Assist, which finds the devices, areas and aliases
 * itself and answers in the same language. It only competes once an address and token are set.
 */
class HomeAssistantSkill(
    correspondingSkillInfo: SkillInfo,
    data: StandardRecognizerData<HomeAssistant>,
) : StandardRecognizerSkill<HomeAssistant>(correspondingSkillInfo, data) {

    /** the sentence as said, for Home Assistant (scoring happens right before the output) */
    @Volatile
    private var lastInput = ""

    override fun score(ctx: SkillContext, input: String): Pair<Score, HomeAssistant> {
        val result = super.score(ctx, input)
        if (!HomeAssistantInfo.isConfigured(ctx.android) || !accepts(result.second, input)) {
            return Pair(AlwaysWorstScore, result.second)
        }
        lastInput = input
        return result
    }

    private fun accepts(sentence: HomeAssistant, input: String): Boolean = when (sentence) {
        is HomeAssistant.Command -> !sentence.command.isNullOrBlank()
        is HomeAssistant.OnOff -> sentence.target.orEmpty().let {
            HomeAssistantFilter.isHomeTarget(it) && !HomeAssistantFilter.isBareLight(it)
        }
        // something that opens: a door/blind/window word, or a cover Home Assistant knows
        is HomeAssistant.OpenClose -> sentence.target.orEmpty().let {
            HomeAssistantFilter.isHomeTarget(it) && (HomeAssistantFilter.isCover(it) ||
                HomeAssistantFilter.matchesKnown(it, HomeAssistantInfo.knownNames("cover", "valve", "lock")))
        }
        is HomeAssistant.Lock -> HomeAssistantFilter.isHomeTarget(sentence.target.orEmpty())
        is HomeAssistant.Set -> HomeAssistantFilter.isHomeTarget(sentence.target.orEmpty())
        is HomeAssistant.Query -> HomeAssistantFilter.isHomeTarget(sentence.target.orEmpty())
        // "aktiviere die Szene Kino", or a scene / script Home Assistant knows ("aktiviere Kino")
        is HomeAssistant.Scene -> sentence.target.orEmpty().let {
            HomeAssistantFilter.isHomeTarget(it) && (HomeAssistantFilter.mentionsScene(input) ||
                HomeAssistantFilter.matchesKnown(it, HomeAssistantInfo.knownNames("scene", "script")))
        }
        is HomeAssistant.Devices -> true
    }

    override suspend fun generateOutput(ctx: SkillContext, inputData: HomeAssistant): SkillOutput {
        val prefs = ctx.android.homeAssistantDataStore.data.first()
        val url = HomeAssistantApi.parseUrl(prefs.url)
        if (url == null || prefs.token.isBlank()) {
            return HomeAssistantOutput.NotConfigured
        }
        if (inputData is HomeAssistant.Devices) {
            return when (val result = HomeAssistantInfo.loadOverview(ctx.android)) {
                is HomeAssistantWebSocket.Result.Ok -> HomeAssistantOutput.Devices(result.overview)
                HomeAssistantWebSocket.Result.Unreachable -> HomeAssistantOutput.Unreachable
                HomeAssistantWebSocket.Result.Unauthorized -> HomeAssistantOutput.BadToken
                is HomeAssistantWebSocket.Result.Error -> HomeAssistantOutput.Failed
            }
        }
        val text = when (inputData) {
            // "Home Assistant, mach das Licht im Flur an": only the command itself
            is HomeAssistant.Command -> inputData.command?.trim().orEmpty()
            else -> lastInput.trim()
        }
        val api = HomeAssistantApi(url, prefs.token.trim())
        return when (val result = api.process(text, HomeAssistantFilter.language(ctx.locale))) {
            is HomeAssistantApi.Result.Reply -> HomeAssistantOutput.Reply(result.speech)
            HomeAssistantApi.Result.Unreachable -> HomeAssistantOutput.Unreachable
            HomeAssistantApi.Result.Unauthorized -> HomeAssistantOutput.BadToken
            is HomeAssistantApi.Result.Error -> HomeAssistantOutput.Failed
        }
    }
}

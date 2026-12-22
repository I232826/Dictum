package org.stypox.dicio.skills.home_assistant

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import org.stypox.dicio.settings.ui.SettingsItem
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.Skill
import org.dicio.skill.skill.SkillInfo
import org.stypox.dicio.R
import org.stypox.dicio.sentences.Sentences
import org.stypox.dicio.settings.ui.StringSetting

object HomeAssistantInfo : SkillInfo("home_assistant") {
    override fun name(context: Context) =
        context.getString(R.string.skill_name_home_assistant)

    override fun sentenceExample(context: Context) =
        context.getString(R.string.skill_sentence_example_home_assistant)

    @Composable
    override fun icon() = rememberVectorPainter(Icons.Default.Home)

    override fun build(ctx: SkillContext): Skill<*>? {
        val data = Sentences.HomeAssistant[ctx.sentencesLanguage] ?: return null
        return HomeAssistantSkill(HomeAssistantInfo, data)
    }

    // no need to use Hilt injection here, let DataStore take care of handling the singleton itself
    internal val Context.homeAssistantDataStore by dataStore(
        fileName = "skill_settings_home_assistant.pb",
        serializer = SkillSettingsHomeAssistantSerializer,
        corruptionHandler = ReplaceFileCorruptionHandler {
            SkillSettingsHomeAssistantSerializer.defaultValue
        },
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var configured: StateFlow<Boolean>? = null

    /**
     * Whether an address and a token are set, kept up to date in the background, since scoring
     * can't wait for the settings file. Without them the skill never takes a sentence away from
     * other skills (e.g. "mach das Licht im Flur an" stays unmatched instead of failing).
     */
    fun isConfigured(context: Context): Boolean {
        val flow = configured ?: synchronized(this) {
            configured ?: run {
                val data = context.applicationContext.homeAssistantDataStore.data
                    .map { HomeAssistantApi.parseUrl(it.url) != null && it.token.isNotBlank() }
                // the first read waits for the file (scoring runs off the main thread), so the
                // very first command after starting the app already reaches Home Assistant
                val initial = runBlocking { data.first() }
                data.stateIn(scope, SharingStarted.Eagerly, initial).also { state ->
                    configured = state
                    // learn the device names once configured, so that "öffne die Markise" or
                    // "aktiviere Kino" are recognized without a door or scene word
                    val app = context.applicationContext
                    scope.launch { state.collect { if (it) loadOverview(app) } }
                }
            }
        }
        return flow.value
    }

    /** the devices Assist may control, from the last successful [loadOverview] */
    val knownDevices = MutableStateFlow<HomeAssistantRegistry.Overview?>(null)

    /** Asks Home Assistant what Assist may control; remembers it in [knownDevices]. */
    suspend fun loadOverview(context: Context): HomeAssistantWebSocket.Result {
        val prefs = context.applicationContext.homeAssistantDataStore.data.first()
        val url = HomeAssistantApi.parseUrl(prefs.url)
        if (url == null || prefs.token.isBlank()) {
            return HomeAssistantWebSocket.Result.Error("not configured")
        }
        val result = HomeAssistantWebSocket(url, prefs.token.trim()).loadOverview()
        if (result is HomeAssistantWebSocket.Result.Ok) {
            knownDevices.value = result.overview
        }
        return result
    }

    /** names and aliases of the known devices of these domains */
    fun knownNames(vararg domains: String): List<String> =
        knownDevices.value?.devices.orEmpty()
            .filter { it.domain in domains }
            .flatMap { listOf(it.name) + it.aliases }

    override val renderSettings: @Composable () -> Unit get() = @Composable {
        val dataStore = LocalContext.current.homeAssistantDataStore
        val data by dataStore.data.collectAsState(SkillSettingsHomeAssistantSerializer.defaultValue)
        val scope = rememberCoroutineScope()

        Column {
            StringSetting(
                title = stringResource(R.string.pref_home_assistant_url),
                descriptionWhenEmpty = stringResource(R.string.pref_home_assistant_url_empty),
            ).Render(
                value = data.url,
                onValueChange = { url ->
                    scope.launch {
                        dataStore.updateData { it.toBuilder().setUrl(url.trim()).build() }
                    }
                },
            )
            StringSetting(
                title = stringResource(R.string.pref_home_assistant_token),
                descriptionWhenEmpty = stringResource(R.string.pref_home_assistant_token_empty),
                // the token is a secret: don't show it in the list
                displayValue = { stringResource(R.string.pref_home_assistant_token_set) },
            ).Render(
                value = data.token,
                onValueChange = { token ->
                    scope.launch {
                        dataStore.updateData { it.toBuilder().setToken(token.trim()).build() }
                    }
                },
            )
            var showOverview by remember { mutableStateOf(false) }
            SettingsItem(
                title = stringResource(R.string.pref_home_assistant_overview),
                icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                description = stringResource(R.string.pref_home_assistant_overview_summary),
                modifier = Modifier.clickable { showOverview = true },
            )
            if (showOverview) {
                HomeAssistantOverviewDialog(onDismiss = { showOverview = false })
            }
        }
    }
}

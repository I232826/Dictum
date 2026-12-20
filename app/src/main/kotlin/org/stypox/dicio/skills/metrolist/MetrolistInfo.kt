package org.stypox.dicio.skills.metrolist

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStore
import kotlinx.coroutines.launch
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.Skill
import org.dicio.skill.skill.SkillInfo
import org.stypox.dicio.R
import org.stypox.dicio.sentences.Sentences
import org.stypox.dicio.settings.ui.StringSetting

object MetrolistInfo : SkillInfo("metrolist") {
    override fun name(context: Context) =
        context.getString(R.string.skill_name_metrolist)

    override fun sentenceExample(context: Context) =
        context.getString(R.string.skill_sentence_example_metrolist)

    @Composable
    override fun icon() = rememberVectorPainter(Icons.Default.LibraryMusic)

    /** only with sentences for the language and Metrolist installed */
    private fun isAvailable(ctx: SkillContext): Boolean =
        Sentences.Metrolist[ctx.sentencesLanguage] != null &&
            runCatching {
                ctx.android.packageManager.getApplicationInfo(MetrolistSkill.METROLIST_PACKAGE, 0)
            }.isSuccess

    override fun build(ctx: SkillContext): Skill<*>? {
        if (!isAvailable(ctx)) return null
        val data = Sentences.Metrolist[ctx.sentencesLanguage] ?: return null
        return MetrolistSkill(MetrolistInfo, data)
    }

    // no need to use Hilt injection here, let DataStore take care of handling the singleton itself
    internal val Context.metrolistDataStore by dataStore(
        fileName = "skill_settings_metrolist.pb",
        serializer = SkillSettingsMetrolistSerializer,
        corruptionHandler = ReplaceFileCorruptionHandler {
            SkillSettingsMetrolistSerializer.defaultValue
        },
    )

    override val renderSettings: @Composable () -> Unit get() = @Composable {
        val dataStore = LocalContext.current.metrolistDataStore
        val data by dataStore.data.collectAsState(SkillSettingsMetrolistSerializer.defaultValue)
        val scope = rememberCoroutineScope()

        Column {
            StringSetting(
                title = stringResource(R.string.pref_metrolist_token),
                descriptionWhenEmpty = stringResource(R.string.pref_metrolist_token_empty),
                // the token is a secret: don't show it in the list
                displayValue = { stringResource(R.string.pref_metrolist_token_set) },
            ).Render(
                value = data.token,
                onValueChange = { token ->
                    scope.launch {
                        dataStore.updateData { it.toBuilder().setToken(token.trim()).build() }
                    }
                },
            )
            StringSetting(
                title = stringResource(R.string.pref_metrolist_port),
                descriptionWhenEmpty = stringResource(
                    R.string.pref_metrolist_port_default, MetrolistApi.DEFAULT_PORT
                ),
            ).Render(
                value = if (data.port == 0) "" else data.port.toString(),
                onValueChange = { port ->
                    scope.launch {
                        dataStore.updateData {
                            it.toBuilder()
                                .setPort(port.trim().toIntOrNull()?.takeIf { p -> p in 1..65535 } ?: 0)
                                .build()
                        }
                    }
                },
            )
        }
    }
}

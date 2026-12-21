package org.stypox.dicio.io.speech

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.stypox.dicio.R
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Fork: guided setup of the phone's text to speech voices. Shows which of the answer languages
 * have a voice in some installed engine, and walks through installing SherpaTTS (offline Piper
 * voices, F-Droid), downloading a voice in it, and optionally making it the system default.
 * Dictum itself doesn't need the last step: it uses whichever engine has the voice.
 */
object TtsVoiceSetup {
    const val SHERPA_TTS_PACKAGE = "org.woheller69.ttsengine"
    private const val INIT_TIMEOUT_MILLIS = 8000L

    data class Engine(val packageName: String, val label: String)

    data class Report(
        /** for each language, the first engine (default first) that has a voice for it */
        val voices: List<Pair<Locale, Engine?>>,
        val engines: List<Engine>,
        val defaultEngine: String,
    ) {
        val allHaveVoices get() = voices.all { it.second != null }
        val hasSherpa get() = engines.any { it.packageName == SHERPA_TTS_PACKAGE }
    }

    private suspend fun bind(context: Context, packageName: String?): TextToSpeech? {
        var tts: TextToSpeech? = null
        val ok = withTimeoutOrNull(INIT_TIMEOUT_MILLIS) {
            suspendCancellableCoroutine { cont ->
                val listener = TextToSpeech.OnInitListener { status ->
                    if (cont.isActive) cont.resume(status == TextToSpeech.SUCCESS)
                }
                tts = if (packageName == null) {
                    TextToSpeech(context, listener)
                } else {
                    TextToSpeech(context, listener, packageName)
                }
            }
        } ?: false
        if (!ok) {
            tts?.shutdown()
            return null
        }
        return tts
    }

    suspend fun check(context: Context, locales: List<Locale>): Report {
        val first = bind(context, null) ?: return Report(locales.map { it to null }, listOf(), "")
        val defaultEngine = first.defaultEngine.orEmpty()
        val engines = first.engines
            .map { Engine(it.name, it.label) }
            .sortedBy { if (it.packageName == defaultEngine) 0 else 1 }
        first.shutdown()

        val found = mutableMapOf<Locale, Engine>()
        for (engine in engines) {
            val missing = locales.filter { it !in found }
            if (missing.isEmpty()) break
            val tts = bind(context, engine.packageName) ?: continue
            for (locale in missing) {
                if (tts.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) {
                    found[locale] = engine
                }
            }
            tts.shutdown()
        }
        return Report(locales.map { it to found[it] }, engines, defaultEngine)
    }

    private fun tryStart(context: Context, vararg intents: Intent): Boolean {
        for (intent in intents) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (e: ActivityNotFoundException) {
                // try the next one
            } catch (e: SecurityException) {
                // try the next one
            }
        }
        return false
    }

    /** Opens SherpaTTS in the app store (F-Droid, ...), or its F-Droid page in the browser. */
    fun openInstall(context: Context) = tryStart(
        context,
        Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$SHERPA_TTS_PACKAGE")),
        Intent(Intent.ACTION_VIEW,
            Uri.parse("https://f-droid.org/packages/$SHERPA_TTS_PACKAGE/")),
    )

    /**
     * Opens the engine [packageName] to download voices: its main screen first, since SherpaTTS'
     * INSTALL_TTS_DATA activity is an empty stub (white screen) and its voices are managed in the
     * main screen; the engine settings and INSTALL_TTS_DATA only as fallbacks for other engines.
     */
    fun openVoiceDownload(context: Context, packageName: String): Boolean {
        val intents = listOfNotNull(
            context.packageManager.getLaunchIntentForPackage(packageName),
            Intent("android.speech.tts.engine.CONFIGURE_ENGINE").setPackage(packageName),
            Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).setPackage(packageName),
        )
        return tryStart(context, *intents.toTypedArray())
    }

    /** Opens the Android text to speech settings, to choose the default engine. */
    fun openSystemSettings(context: Context) = tryStart(
        context,
        Intent("com.android.settings.TTS_SETTINGS"),
        Intent(android.provider.Settings.ACTION_SETTINGS),
    )
}

@Composable
fun TtsVoiceSetupDialog(
    locales: List<Locale>,
    onVoicesChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var report by remember { mutableStateOf<TtsVoiceSetup.Report?>(null) }
    var checks by remember { mutableIntStateOf(0) }

    // check again whenever the user comes back from the store, the engine or the settings
    LifecycleResumeEffect(Unit) {
        checks += 1
        onPauseOrDispose { }
    }
    LaunchedEffect(checks) {
        if (checks == 0) return@LaunchedEffect
        val previous = report
        val new = TtsVoiceSetup.check(context, locales)
        report = new
        if (previous != null && previous != new) {
            onVoicesChanged()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.tts_setup_close)) }
        },
        title = { Text(stringResource(R.string.tts_setup_title)) },
        text = {
            val r = report
            if (r == null) {
                CircularProgressIndicator()
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = androidx.compose.ui.Modifier.verticalScroll(rememberScrollState()),
                ) {
                    VoiceSetupContent(r, context)
                }
            }
        },
    )
}

@Composable
private fun VoiceSetupContent(r: TtsVoiceSetup.Report, context: Context) {
    for ((locale, engine) in r.voices) {
        val language = locale.getDisplayLanguage(Locale.getDefault())
            .replaceFirstChar { it.titlecase(Locale.getDefault()) }
        Text(
            if (engine != null) {
                stringResource(R.string.tts_setup_voice_ok, language, engine.label)
            } else {
                stringResource(R.string.tts_setup_voice_missing, language)
            },
            style = MaterialTheme.typography.bodyLarge,
        )
    }

    if (r.allHaveVoices) {
        Text(stringResource(R.string.tts_setup_all_ok))
    } else {
        Text(stringResource(R.string.tts_setup_intro))
        // 1. install the engine
        Text(stringResource(R.string.tts_setup_step_install))
        if (r.hasSherpa) {
            Text(stringResource(R.string.tts_setup_installed),
                color = MaterialTheme.colorScheme.primary)
        } else {
            FilledTonalButton(onClick = { TtsVoiceSetup.openInstall(context) }) {
                Text(stringResource(R.string.tts_setup_install))
            }
        }
        // 2. download the voice inside the engine
        Text(stringResource(R.string.tts_setup_step_voice))
        FilledTonalButton(
            enabled = r.hasSherpa,
            onClick = { TtsVoiceSetup.openVoiceDownload(context, TtsVoiceSetup.SHERPA_TTS_PACKAGE) },
        ) {
            Text(stringResource(R.string.tts_setup_voice))
        }
    }

    // 3. optional: the same voices for the whole phone
    if (r.engines.size > 1 || !r.allHaveVoices) {
        Text(stringResource(R.string.tts_setup_step_default))
        FilledTonalButton(onClick = { TtsVoiceSetup.openSystemSettings(context) }) {
            Text(stringResource(R.string.tts_setup_system_settings))
        }
    }
}

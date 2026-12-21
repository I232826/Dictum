package org.stypox.dicio.io.speech

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import android.widget.Toast
import org.dicio.skill.context.SpeechOutputDevice
import org.stypox.dicio.R
import java.util.Locale

/**
 * Speaks through the Android text to speech engines. Fork: not only through the default engine.
 * Every installed engine is bound, and each answer is spoken by the first one that has a voice
 * for its language (the default engine first). So e.g. GrapheneOS Speech Services (English only)
 * speaks English and SherpaTTS speaks German, without having to switch the system default.
 * If no engine has a voice for a language, the answer is shown as a toast and a hint points to
 * the voice setup in the settings, once per app start.
 */
class AndroidTtsSpeechDevice(
    private var context: Context,
    private val defaultLocale: Locale,
) : SpeechOutputDevice {

    private class Engine(val packageName: String) {
        var tts: TextToSpeech? = null
        var ready = false
        var failed = false
        var locale: Locale? = null
    }

    /** the default engine first, then the others in the order Android lists them */
    private val engines = mutableListOf<Engine>()
    private var defaultEngineFailed = false
    private var warnedUnsupported = false
    private val runnablesWhenFinished: MutableList<Runnable> = ArrayList()
    private var lastUtteranceId = 0

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String) {}
        override fun onDone(utteranceId: String) {
            if ("dicio_$lastUtteranceId" == utteranceId) {
                // run only when the last enqueued utterance is finished
                ContextCompatMain.post {
                    for (runnable in runnablesWhenFinished) {
                        runnable.run()
                    }
                    runnablesWhenFinished.clear()
                }
            }
        }

        @Suppress("OVERRIDE_DEPRECATION")
        @Deprecated("")
        override fun onError(utteranceId: String) {
            onDone(utteranceId)
        }
    }

    init {
        // the default engine (empty package name = system default)
        bind(Engine("")) { defaultTts ->
            if (defaultTts == null) {
                defaultEngineFailed = true
                Log.e(TAG, "TTS error: default engine failed to initialize")
            }
            // then all other installed engines, so that languages missing in the default
            // engine can be spoken by another one
            bindMissingEngines()
            if (defaultTts != null && !hasVoice(defaultLocale)) {
                Log.w(TAG, "No voice for the default language $defaultLocale yet")
            }
        }
    }

    private fun bind(engine: Engine, onInit: ((TextToSpeech?) -> Unit)? = null) {
        engines.add(engine)
        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine.tts?.setOnUtteranceProgressListener(progressListener)
                engine.ready = true
                onInit?.invoke(engine.tts)
            } else {
                Log.e(TAG, "TTS engine ${engine.packageName} error: $status")
                engine.failed = true
                engine.tts?.shutdown()
                engine.tts = null
                onInit?.invoke(null)
            }
        }
        engine.tts = if (engine.packageName.isEmpty()) {
            TextToSpeech(context, listener)
        } else {
            TextToSpeech(context, listener, engine.packageName)
        }
    }

    /** Binds engines installed since the last check (e.g. after the voice setup). */
    private fun bindMissingEngines() {
        val any = engines.firstOrNull { it.ready }?.tts ?: return
        val defaultPackage = any.defaultEngine
        for (info in any.engines) {
            if (info.name == defaultPackage || engines.any { it.packageName == info.name }) {
                continue
            }
            bind(Engine(info.name))
        }
    }

    private fun supports(engine: Engine, locale: Locale): Boolean {
        val tts = engine.tts ?: return false
        return engine.ready &&
            tts.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE
    }

    private fun hasVoice(locale: Locale) = engines.any { supports(it, locale) }

    /** The engine to speak [locale] with, already switched to it; null if none has a voice. */
    private fun engineFor(locale: Locale): Engine? {
        val engine = engines.firstOrNull { supports(it, locale) } ?: return null
        if (engine.locale != locale) {
            if (engine.tts?.setLanguage(locale)?.let { it >= TextToSpeech.LANG_AVAILABLE } != true) {
                return null
            }
            engine.locale = locale
        }
        return engine
    }

    override fun speak(speechOutput: String) {
        speak(speechOutput, null)
    }

    /** Fork: speaks in [locale] (the default one if null); shows the text if there is no voice. */
    fun speak(speechOutput: String, locale: Locale?) {
        val target = locale ?: defaultLocale
        val engine = engineFor(target)
        if (engine != null) {
            // don't let two engines talk over each other
            engines.filter { it !== engine }.forEach { it.tts?.stop() }
            lastUtteranceId += 1
            // read times and units naturally ("19 Uhr 48"), the screen keeps "19:48 Uhr"
            val spoken = SpokenText.forTts(speechOutput, target)
            engine.tts?.speak(spoken, TextToSpeech.QUEUE_ADD, null, "dicio_$lastUtteranceId")
            return
        }

        val anyReady = engines.any { it.ready }
        if (anyReady) {
            // an engine with this language may have been installed in the meantime
            bindMissingEngines()
            warnUnsupportedLanguage()
        } else if (defaultEngineFailed && engines.all { it.failed }) {
            Toast.makeText(context, R.string.android_tts_error, Toast.LENGTH_SHORT).show()
        }
        Toast.makeText(context, speechOutput, Toast.LENGTH_LONG).show()
    }

    private fun warnUnsupportedLanguage() {
        if (!warnedUnsupported) {
            warnedUnsupported = true
            Toast.makeText(context, R.string.android_tts_unsupported_language, Toast.LENGTH_LONG)
                .show()
        }
    }

    override fun stopSpeaking() {
        engines.forEach { it.tts?.stop() }
    }

    override val isSpeaking: Boolean
        get() = engines.any { it.tts?.isSpeaking == true }

    override fun runWhenFinishedSpeaking(runnable: Runnable) {
        if (isSpeaking) {
            runnablesWhenFinished.add(runnable)
        } else {
            runnable.run()
        }
    }

    override fun cleanup() {
        engines.forEach {
            it.tts?.shutdown()
            it.tts = null
        }
        engines.clear()
    }

    companion object {
        val TAG: String = AndroidTtsSpeechDevice::class.simpleName!!
    }
}

/** Runs callbacks of the TTS engines (binder threads) on the main thread. */
private object ContextCompatMain {
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    fun post(block: () -> Unit) {
        handler.post(block)
    }
}

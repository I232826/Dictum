package org.stypox.dicio.io.input.parakeet

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.AssetManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.stypox.dicio.io.input.InputEvent
import org.stypox.dicio.io.input.SttInputDevice
import org.stypox.dicio.io.input.SttState
import org.stypox.dicio.util.FileToDownload
import org.stypox.dicio.util.downloadBinaryFilesWithPartial
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Offline speech-to-text with Moondream's Parakeet Ultra (a post-trained NVIDIA
 * parakeet-tdt-0.6b-v3, 25 European languages, language detected automatically) running through
 * sherpa-onnx. Silero VAD decides when the user stopped talking, then the whole utterance is
 * decoded at once (Parakeet is an offline model, so there are no partial results).
 *
 * The ~670 MB int8 model is downloaded once from sherpa-onnx's Hugging Face mirror, pinned to a
 * revision and checked against SHA-256. Silero VAD (MIT) is bundled in the assets.
 *
 * Fork addition, not part of upstream Dicio.
 */
class ParakeetInputDevice(
    appContext: Context,
    private val okHttpClient: OkHttpClient,
    private val silencesBeforeStop: StateFlow<Int>,
) : SttInputDevice {

    private sealed interface State {
        data object NotDownloaded : State
        data class Downloading(val progress: org.stypox.dicio.ui.util.Progress) : State
        data class ErrorDownloading(val throwable: Throwable) : State
        data object NotLoaded : State
        data class Loading(val thenStartListening: ((InputEvent) -> Unit)?) : State
        data class ErrorLoading(val throwable: Throwable) : State
        data class Loaded(val engine: Engine) : State
        data class Listening(val engine: Engine, val eventListener: (InputEvent) -> Unit) : State
        data class Decoding(val engine: Engine) : State
    }

    private class Engine(val recognizer: OfflineRecognizer, val vad: Vad) {
        fun release() {
            recognizer.release()
            vad.release()
        }
    }

    private val assets: AssetManager = appContext.assets
    private val cacheDir: File = appContext.cacheDir
    private val modelDir = File(appContext.filesDir, "parakeet-ultra-int8")
    private val files = MODEL_FILES.map { (name, sha) ->
        Triple(FileToDownload("$MODEL_BASE_URL/$name", File(modelDir, name)), name, sha)
    }

    private val lock = Any()
    private val scope = CoroutineScope(Dispatchers.Default)
    private var operationsJob: Job? = null
    private var listeningJob: Job? = null

    private val _state = MutableStateFlow<State>(
        if (files.any { it.first.needsToBeDownloaded() || !it.first.file.exists() }) {
            State.NotDownloaded
        } else {
            State.NotLoaded
        }
    )
    private val _uiState = MutableStateFlow(_state.value.toUi())
    override val uiState: StateFlow<SttState> = _uiState

    init {
        scope.launch { _state.collect { _uiState.value = it.toUi() } }
    }

    override fun tryLoad(thenStartListeningEventListener: ((InputEvent) -> Unit)?): Boolean =
        synchronized(lock) {
            when (val s = _state.value) {
                State.NotLoaded, is State.ErrorLoading -> {
                    load(thenStartListeningEventListener); true
                }
                is State.Loaded -> {
                    if (thenStartListeningEventListener != null) {
                        startListening(s.engine, thenStartListeningEventListener)
                    }
                    true
                }
                else -> false
            }
        }

    override fun onClick(eventListener: (InputEvent) -> Unit): Unit = synchronized(lock) {
        when (val s = _state.value) {
            State.NotDownloaded, is State.ErrorDownloading -> download()
            is State.Downloading -> {}
            State.NotLoaded, is State.ErrorLoading -> load(eventListener)
            // toggle whether to start listening once loading finishes
            is State.Loading -> _state.value =
                State.Loading(if (s.thenStartListening == null) eventListener else null)
            is State.Loaded -> startListening(s.engine, eventListener)
            is State.Listening -> stopListeningLocked(s, sendNone = true)
            is State.Decoding -> {}
        }
    }

    override fun stopListening(): Unit = synchronized(lock) {
        (_state.value as? State.Listening)?.let { stopListeningLocked(it, sendNone = true) }
    }

    private fun download() {
        _state.value = State.Downloading(org.stypox.dicio.ui.util.Progress.UNKNOWN)
        operationsJob = scope.launch(Dispatchers.IO) {
            try {
                modelDir.mkdirs()
                downloadBinaryFilesWithPartial(
                    urlsFiles = files.map { it.first },
                    httpClient = okHttpClient,
                    cacheDir = cacheDir,
                ) { progress -> _state.value = State.Downloading(progress) }

                for ((f, name, sha) in files) {
                    val actual = sha256(f.file)
                    if (actual != sha) {
                        f.file.delete()
                        f.lastDownloadedUrlFile.delete()
                        throw IOException("SHA-256 mismatch for $name: expected $sha, got $actual")
                    }
                }
                _state.value = State.NotLoaded
            } catch (e: Throwable) {
                Log.e(TAG, "Can't download Parakeet model", e)
                _state.value = State.ErrorDownloading(e)
            }
        }
    }

    private fun load(thenStartListening: ((InputEvent) -> Unit)?) {
        _state.value = State.Loading(thenStartListening)
        operationsJob = scope.launch(Dispatchers.IO) {
            val engine = try {
                Engine(OfflineRecognizer(null, recognizerConfig()), Vad(assets, vadConfig()))
            } catch (e: Throwable) {
                Log.e(TAG, "Can't load Parakeet model", e)
                _state.value = State.ErrorLoading(e)
                return@launch
            }
            synchronized(lock) {
                val s = _state.value
                if (s !is State.Loading) {
                    engine.release() // destroyed in the meantime
                } else if (s.thenStartListening != null) {
                    startListening(engine, s.thenStartListening)
                } else {
                    _state.value = State.Loaded(engine)
                }
            }
        }
    }

    // must be called while holding lock
    @SuppressLint("MissingPermission") // the UI asks for the permission before starting STT
    private fun startListening(engine: Engine, eventListener: (InputEvent) -> Unit) {
        val listening = State.Listening(engine, eventListener)
        _state.value = listening
        val noSpeechTimeoutMs = 3000L * silencesBeforeStop.value.coerceAtLeast(1)

        listeningJob = scope.launch(Dispatchers.IO) {
            val bufferSize = maxOf(
                AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT),
                VAD_WINDOW * 2 * 4,
            )
            val record = try {
                AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferSize)
            } catch (e: Throwable) {
                finishWith(listening, InputEvent.Error(e)); return@launch
            }
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                finishWith(listening, InputEvent.Error(IOException("Microphone not available")))
                return@launch
            }

            engine.vad.reset()
            val pcm = ShortArray(VAD_WINDOW)
            val samples = FloatArray(VAD_WINDOW)
            val startedAt = System.currentTimeMillis()
            var heardSpeech = false
            var segment: FloatArray? = null
            try {
                record.startRecording()
                while (isActive) {
                    val read = record.read(pcm, 0, VAD_WINDOW)
                    if (read <= 0) continue
                    for (i in 0 until read) samples[i] = pcm[i] / 32768f
                    engine.vad.acceptWaveform(if (read == VAD_WINDOW) samples else samples.copyOf(read))
                    if (engine.vad.isSpeechDetected()) heardSpeech = true
                    if (!engine.vad.empty()) {
                        segment = engine.vad.front().samples
                        engine.vad.pop()
                        break
                    }
                    if (!heardSpeech && System.currentTimeMillis() - startedAt > noSpeechTimeoutMs) {
                        break
                    }
                }
            } finally {
                record.stop()
                record.release()
            }
            if (!isActive) return@launch // stopped by the user

            if (segment == null) {
                finishWith(listening, InputEvent.None)
                return@launch
            }

            synchronized(lock) {
                if (_state.value != listening) return@launch
                _state.value = State.Decoding(engine)
            }
            val text = try {
                val stream = engine.recognizer.createStream()
                stream.acceptWaveform(segment, SAMPLE_RATE)
                engine.recognizer.decode(stream)
                engine.recognizer.getResult(stream).text.trim().also { stream.release() }
            } catch (e: Throwable) {
                Log.e(TAG, "Parakeet decoding failed", e)
                synchronized(lock) { _state.value = State.Loaded(engine) }
                eventListener(InputEvent.Error(e))
                return@launch
            }
            Log.d(TAG, "Recognized: $text")
            synchronized(lock) { _state.value = State.Loaded(engine) }
            eventListener(
                if (text.isBlank()) InputEvent.None
                else InputEvent.Final(listOf(Pair(text, 1.0f)))
            )
        }
    }

    private fun finishWith(listening: State.Listening, event: InputEvent) {
        synchronized(lock) {
            if (_state.value != listening) return
            _state.value = State.Loaded(listening.engine)
        }
        listening.eventListener(event)
    }

    // must be called while holding lock
    private fun stopListeningLocked(s: State.Listening, sendNone: Boolean) {
        listeningJob?.cancel()
        _state.value = State.Loaded(s.engine)
        if (sendNone) s.eventListener(InputEvent.None)
    }

    override suspend fun destroy() {
        listeningJob?.cancelAndJoin()
        operationsJob?.cancelAndJoin()
        val prev = synchronized(lock) {
            _state.value.also { _state.value = State.NotLoaded }
        }
        when (prev) {
            is State.Loaded -> prev.engine.release()
            is State.Listening -> prev.engine.release()
            is State.Decoding -> prev.engine.release()
            else -> {}
        }
        scope.cancel()
    }

    private fun recognizerConfig() = OfflineRecognizerConfig(
        featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 128),
        modelConfig = OfflineModelConfig(
            transducer = OfflineTransducerModelConfig(
                encoder = File(modelDir, "encoder.int8.onnx").absolutePath,
                decoder = File(modelDir, "decoder.int8.onnx").absolutePath,
                joiner = File(modelDir, "joiner.int8.onnx").absolutePath,
            ),
            tokens = File(modelDir, "tokens.txt").absolutePath,
            modelType = "nemo_transducer",
            numThreads = 4,
        ),
        decodingMethod = "greedy_search",
    )

    private fun vadConfig() = VadModelConfig(
        sileroVadModelConfig = SileroVadModelConfig(
            model = VAD_ASSET,
            threshold = 0.5f,
            minSilenceDuration = 0.6f, // end of utterance after 0.6 s of silence
            minSpeechDuration = 0.25f,
            windowSize = VAD_WINDOW,
            maxSpeechDuration = 14f, // Parakeet v3-family works on ~15 s windows
        ),
        sampleRate = SAMPLE_RATE,
        numThreads = 1,
    )

    private fun State.toUi(): SttState = when (this) {
        State.NotDownloaded -> SttState.NotDownloaded
        is State.Downloading -> SttState.Downloading(progress)
        is State.ErrorDownloading -> SttState.ErrorDownloading(throwable)
        State.NotLoaded -> SttState.NotLoaded
        is State.Loading -> SttState.Loading(thenStartListening != null)
        is State.ErrorLoading -> SttState.ErrorLoading(throwable)
        is State.Loaded -> SttState.Loaded
        is State.Listening -> SttState.Listening
        is State.Decoding -> SttState.WaitingForResult
    }

    companion object {
        private val TAG = ParakeetInputDevice::class.simpleName
        private const val SAMPLE_RATE = 16000
        private const val VAD_WINDOW = 512
        private const val VAD_ASSET = "sherpa/silero_vad.onnx"

        // sherpa-onnx's export of moondream/parakeet-ultra (CC-BY-4.0), pinned revision
        private const val MODEL_BASE_URL = "https://huggingface.co/csukuangfj/" +
            "sherpa-onnx-nemo-parakeet-tdt-0.6b-ultra-int8/resolve/" +
            "402e1190ce85b9793118ee223db21fb0d12f52db"
        private val MODEL_FILES = listOf(
            "tokens.txt" to "d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d",
            "decoder.int8.onnx" to "1fab98fe6c12aded87d2da66272cc9e148d0a0044ce3850a12fe56302ec4a922",
            "joiner.int8.onnx" to "8a71aaccfdba3d451775507a889afd2257d2e754463fd81095a8c8f290f924c2",
            "encoder.int8.onnx" to "b43072e1b721f18a3df03fcfeb763ff7c4debdf29843598a3aba2f703e2780a3",
        )

        private fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(1 shl 20)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

package org.stypox.dicio.io.wake.sherpa

import android.content.Context
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.stypox.dicio.io.wake.WakeDevice
import org.stypox.dicio.io.wake.WakeState
import java.io.File
import java.io.IOException

/**
 * Fork: wake word via sherpa-onnx keyword spotting (a tiny streaming Zipformer trained on
 * GigaSpeech, Apache-2.0, bundled in `assets/sherpa/kws`). Unlike openWakeWord it needs no
 * per-phrase training: any English phrase typed in the settings works. Several phrases can be
 * given separated by commas. Nothing has to be downloaded.
 */
class SherpaKwsDevice(
    private val appContext: Context,
    wakePhrases: String,
    /** 1..10, higher reacts more easily; anything else means [DEFAULT_SENSITIVITY] */
    sensitivity: Int,
) : WakeDevice {
    private val sensitivity = sensitivity.takeIf { it in MIN_SENSITIVITY..MAX_SENSITIVITY }
        ?: DEFAULT_SENSITIVITY

    private val phrases: List<String> = wakePhrases.split(',', ';', '\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .ifEmpty { listOf(DEFAULT_PHRASE) }

    private val _state = MutableStateFlow<WakeState>(WakeState.NotLoaded)
    override val state: StateFlow<WakeState> = _state

    private var spotter: KeywordSpotter? = null
    private var stream: OnlineStream? = null
    private val samples = FloatArray(FRAME_SIZE)

    override fun download() {
        // the model is bundled in the APK
    }

    override fun processFrame(audio16bitPcm: ShortArray): Boolean {
        val spotter = spotter ?: load()
        val stream = stream!!

        for (i in audio16bitPcm.indices) {
            samples[i] = audio16bitPcm[i] / 32768.0f
        }
        stream.acceptWaveform(samples, SAMPLE_RATE)

        var detected = false
        while (spotter.isReady(stream)) {
            spotter.decode(stream)
            val keyword = spotter.getResult(stream).keyword
            if (keyword.isNotEmpty()) {
                Log.d(TAG, "Wake phrase detected: $keyword")
                // required by sherpa-onnx after each detection, otherwise it keeps firing
                spotter.reset(stream)
                detected = true
            }
        }
        return detected
    }

    private fun load(): KeywordSpotter {
        if (_state.value.let { it != WakeState.NotLoaded && it !is WakeState.ErrorLoading }) {
            throw IllegalStateException("Unexpected state ${_state.value}")
        }
        _state.value = WakeState.Loading
        try {
            // sherpa-onnx reads the keywords file from the same place as the model, so the
            // model is copied out of the APK once and everything is loaded from files
            val dir = copyModelOutOfAssets()
            val keywordsFile = File(dir, "keywords.txt")
            keywordsFile.writeText(buildKeywords())

            val newSpotter = KeywordSpotter(
                assetManager = null,
                config = KeywordSpotterConfig(
                    featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                    modelConfig = OnlineModelConfig(
                        transducer = OnlineTransducerModelConfig(
                            encoder = File(dir, "encoder.int8.onnx").path,
                            decoder = File(dir, "decoder.onnx").path,
                            joiner = File(dir, "joiner.int8.onnx").path,
                        ),
                        tokens = File(dir, "tokens.txt").path,
                        numThreads = 1,
                        provider = "cpu",
                        modelType = "zipformer2",
                    ),
                    keywordsFile = keywordsFile.path,
                    keywordsScore = keywordsScore(sensitivity),
                    keywordsThreshold = keywordsThreshold(sensitivity),
                    numTrailingBlanks = 1,
                ),
            )
            spotter = newSpotter
            stream = newSpotter.createStream()
            _state.value = WakeState.Loaded
            return newSpotter
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load keyword spotter", t)
            _state.value = WakeState.ErrorLoading(t)
            throw t
        }
    }

    /** One line per phrase, e.g. `▁HE Y ▁DI CI O @HEY_DICIO`. */
    private fun buildKeywords(): String {
        val tokenizer = appContext.assets.open("$ASSET_DIR/unigram.vocab").use(::UnigramTokenizer)
        val lines = phrases.mapNotNull { phrase ->
            val pieces = tokenizer.tokenize(phrase)
            if (pieces == null) {
                Log.w(TAG, "Ignoring wake phrase that can't be tokenized: $phrase")
                null
            } else {
                pieces.joinToString(" ") + " @" + tokenizer.normalize(phrase).replace(' ', '_')
            }
        }
        if (lines.isEmpty()) {
            throw IllegalArgumentException(
                "No usable wake phrase in \"${phrases.joinToString()}\": use English words"
            )
        }
        return lines.joinToString("\n", postfix = "\n")
    }

    private fun copyModelOutOfAssets(): File {
        val dir = File(appContext.filesDir, "sherpa-kws")
        val versionFile = File(dir, "model-version")
        if (versionFile.exists() && versionFile.readText() == MODEL_VERSION) {
            return dir
        }
        dir.mkdirs()
        for (name in MODEL_FILES) {
            val part = File(dir, "$name.part")
            appContext.assets.open("$ASSET_DIR/$name").use { input ->
                part.outputStream().use { input.copyTo(it) }
            }
            if (!part.renameTo(File(dir, name))) {
                throw IOException("Can't rename $part")
            }
        }
        versionFile.writeText(MODEL_VERSION) // written last, so a partial copy is redone
        return dir
    }

    override fun frameSize(): Int = FRAME_SIZE

    override fun isOccupyingResources(): Boolean = spotter != null

    override fun destroy() {
        stream?.release()
        stream = null
        spotter?.release()
        spotter = null
    }

    /** true only for "Hey Dicio", so the notification can name it */
    override fun isHeyDicio(): Boolean =
        phrases.map { it.trim().lowercase() } == listOf("hey dicio")

    override fun wakePhrases(): List<String> = phrases

    companion object {
        private val TAG = SherpaKwsDevice::class.simpleName
        // "Dicio" is no English word, so the English-only model hears it poorly (more so when
        // said the German way); "computer" is one of the most frequent words it was trained on
        const val DEFAULT_PHRASE = "Hey Computer"
        private const val SAMPLE_RATE = 16000
        private const val FRAME_SIZE = 1600 // 100 ms
        const val MIN_SENSITIVITY = 1
        const val MAX_SENSITIVITY = 10
        // 5 is the sherpa-onnx default (score 1.5, threshold 0.25); 7 reacts more easily
        const val DEFAULT_SENSITIVITY = 7

        /** boost given to the keyword's tokens while decoding: higher finds it more easily */
        private fun keywordsScore(sensitivity: Int) = 1.0f + 0.1f * sensitivity

        /** probability the keyword needs to be reported: lower reacts more easily */
        private fun keywordsThreshold(sensitivity: Int) = 0.40f - 0.03f * sensitivity
        private const val ASSET_DIR = "sherpa/kws"
        // change when the bundled model changes, so that the copy in filesDir is refreshed
        private const val MODEL_VERSION = "gigaspeech-3.3M-2024-01-01"
        private val MODEL_FILES =
            listOf("encoder.int8.onnx", "decoder.onnx", "joiner.int8.onnx", "tokens.txt")
    }
}

package org.stypox.dicio.io.input.stt_popup

import android.app.PendingIntent
import android.app.PendingIntent.CanceledException
import android.app.SearchManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.util.Log
import dagger.hilt.android.AndroidEntryPoint
import org.stypox.dicio.MainActivity
import org.stypox.dicio.di.SttInputDeviceWrapper
import org.stypox.dicio.io.input.SttState
import org.stypox.dicio.io.wake.WakeService
import javax.inject.Inject
import android.os.Handler
import android.os.Looper
import org.stypox.dicio.util.BaseActivity

@AndroidEntryPoint
class SttPopupActivity : BaseActivity() {

    @Inject
    lateinit var sttInputDevice: SttInputDeviceWrapper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // fork: opened by the wake word, the "wake word heard" notification isn't needed anymore,
        // and the screen is turned on like MainActivity does
        WakeService.cancelTriggeredNotification(this)
        val fromWakeWord = intent?.action == MainActivity.ACTION_WAKE_WORD
        if (fromWakeWord && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }

        var customHint: String? = null
        var startedForSpeechResult = false
        var speechExtras: Bundle? = null

        if (intent != null && RecognizerIntent.ACTION_RECOGNIZE_SPEECH == intent.action) {
            startedForSpeechResult = true
            speechExtras = intent.extras
            speechExtras?.also { bundle ->
                customHint = bundle.getString(RecognizerIntent.EXTRA_PROMPT, null)
            }
        }

        composeSetContent {
            SttPopupBottomSheet(
                customHint = customHint,
                onDoneClicked = if (startedForSpeechResult) { utterancesWithConfidence ->
                    // we are going to send the result, make sure not to do it again
                    startedForSpeechResult = false
                    sendSpeechResult(
                        utterances = utterancesWithConfidence,
                        maybeSpeechExtras = speechExtras,
                    )
                } else {
                    null
                },
                // Fork: when not asked for speech by another app (menu, shortcut, assist button,
                // wake word), the popup works as an assistant: what is said is run as a command,
                // short answers show here, and the app opens for answers that need it
                onOpenApp = if (startedForSpeechResult) {
                    null
                } else { ->
                    startActivity(
                        Intent(this, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                },
                startListening = !fromWakeWord,
                onDismissRequest = {
                    if (startedForSpeechResult) {
                        // we are going to send the result, make sure not to do it again
                        startedForSpeechResult = false
                        sendResult(RESULT_CANCELED, Intent(), speechExtras)
                    }
                    finish()
                }
            )
        }
    }

    private fun sendSpeechResult(
        utterances: List<Pair<String, Float>>,
        maybeSpeechExtras: Bundle?,
    ) {
        // calculate how many items to return
        val maxResults = maybeSpeechExtras?.getInt(RecognizerIntent.EXTRA_MAX_RESULTS, 0) ?: 0
        val filteredUtterances = if (maxResults <= 0 || maxResults > utterances.size) {
            utterances // keep all utterances provided by the STT device
        } else {
            utterances.take(maxResults) // only keep the best maxResults
        }

        // get results from recognizer and prepare for reporting
        val foundTexts = ArrayList(filteredUtterances.map { it.first })
        val confidenceScore = filteredUtterances.map { it.second }.toFloatArray()

        // Prepare Result Intent with Extras
        val intent = Intent()
        intent.putExtra(RecognizerIntent.EXTRA_RESULTS, foundTexts)
        intent.putExtra(RecognizerIntent.EXTRA_CONFIDENCE_SCORES, confidenceScore)

        // This is for some apps, who use the Android SearchManager (e.g. ebay)
        // (in my eyes probably wrong implemented by them, however without it's not working...)
        intent.putExtra(SearchManager.QUERY, utterances[0].first)

        // complete
        sendResult(RESULT_OK, intent, maybeSpeechExtras)
    }

    private fun sendResult(
        resultCode: Int,
        intent: Intent,
        maybeSpeechExtras: Bundle?,
    ) {
        setResult(resultCode, intent)

        // send pending intent result, if needed
        val speechExtras = maybeSpeechExtras ?: return
        if (speechExtras.containsKey(RecognizerIntent.EXTRA_RESULTS_PENDINGINTENT)) {
            if (speechExtras.containsKey(RecognizerIntent.EXTRA_RESULTS_PENDINGINTENT_BUNDLE)) {
                speechExtras.getBundle(RecognizerIntent.EXTRA_RESULTS_PENDINGINTENT_BUNDLE)
                    ?.let { intent.putExtras(it) }
            }
            @Suppress("DEPRECATION") // improved API requires Android T
            val resultIntent = speechExtras.getParcelable<PendingIntent>(
                RecognizerIntent.EXTRA_RESULTS_PENDINGINTENT
            )
            try {
                resultIntent?.send(this, resultCode, intent)
            } catch (e: CanceledException) {
                Log.w(TAG, "Speech result pending intent canceled", e)
            }
        }
    }

    companion object {
        private val TAG = SttPopupActivity::class.java.simpleName
        private const val RELEASE_STT_MILLIS = 60_000L
    }

    override fun onDestroy() {
        super.onDestroy()
        // fork: like MainActivity, don't keep the speech model in RAM once the popup is gone;
        // released a minute later if neither the app nor another popup is using it
        val stt = sttInputDevice
        Handler(Looper.getMainLooper()).postDelayed({
            if (MainActivity.isInForeground == 0 && stt.uiState.value == SttState.Loaded) {
                stt.reinitializeToReleaseResources()
            }
        }, RELEASE_STT_MILLIS)
    }
}

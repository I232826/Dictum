package org.stypox.dicio.io.input.stt_popup

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.dicio.skill.skill.SkillOutput
import org.stypox.dicio.di.SkillContextInternal
import org.stypox.dicio.di.SttInputDeviceWrapper
import org.stypox.dicio.eval.SkillEvaluator
import org.stypox.dicio.io.input.InputEvent
import org.stypox.dicio.io.input.SttState
import javax.inject.Inject

@HiltViewModel
class SttPopupViewModel @Inject constructor(
    application: Application,
    val sttInputDevice: SttInputDeviceWrapper,
    // Fork: the popup can also run what was said as a command (assistant mode)
    private val skillEvaluator: SkillEvaluator,
    val skillContext: SkillContextInternal,
) : AndroidViewModel(application) {

    private val _textFieldValue = MutableStateFlow("")
    val textFieldValue: StateFlow<String> = _textFieldValue

    private var lastFinalUtterances: List<Pair<String, Float>> = listOf()
    private var lastTextFieldInput = ""

    /** Fork: what the assistant popup should do next. */
    enum class AssistantEvent { OPEN_APP, CLOSE }

    /** Fork: true when spoken input is run as a command right away (not for other apps). */
    var assistantMode = false
        set(value) {
            if (value && !field) {
                watchAnswers()
            }
            field = value
        }

    private val _answer = MutableStateFlow<SkillOutput?>(null)
    /** Fork: the latest answer to the commands run from this popup, shown inside the popup. */
    val answer: StateFlow<SkillOutput?> = _answer

    private val _assistantEvents = MutableSharedFlow<AssistantEvent>(extraBufferCapacity = 4)
    val assistantEvents: SharedFlow<AssistantEvent> = _assistantEvents

    private var closeJob: Job? = null


    private var started = false

    /**
     * Start listening right away when the SttPopupActivity is started. Fork: after the wake word
     * the WakeService is already listening for the skill evaluator, so the popup joins that
     * session ([listen] = false) and shows what the evaluator hears.
     */
    fun start(listen: Boolean) {
        if (started) {
            return
        }
        started = true
        if (listen) {
            sttInputDevice.tryLoad(this::onReceiveInputEvent)
        } else {
            listenAgainIfNothingHeard()
        }
    }

    /**
     * Fork: after the wake word, listening starts right away and stops after a few seconds of
     * silence, often before the popup is even visible or the user has started speaking. If that
     * session (or the model loading) ends without anything being said, start listening again
     * from the popup, once, so that the popup is ready for speech (hands-free).
     */
    private fun listenAgainIfNothingHeard() {
        viewModelScope.launch {
            val answersAtStart = answerCount()
            sttInputDevice.uiState.first { state ->
                if (state != SttState.Loaded && state != SttState.NotLoaded) {
                    return@first false
                }
                // the evaluator gets the result of the session just after the STT stops
                delay(LISTEN_AGAIN_CHECK_MILLIS)
                val idle = sttInputDevice.uiState.value.let {
                    it == SttState.Loaded || it == SttState.NotLoaded
                }
                val nothingHeard = answerCount() == answersAtStart &&
                    skillEvaluator.state.value.pendingQuestion == null &&
                    _textFieldValue.value.isBlank()
                if (idle && nothingHeard) {
                    sttInputDevice.tryLoad(this@SttPopupViewModel::onReceiveInputEvent)
                }
                true
            }
        }
    }


    fun setTextFieldValue(value: String) {
        lastTextFieldInput = value
        _textFieldValue.value = value
        if (lastFinalUtterances.isNotEmpty() &&
            lastFinalUtterances[0].first.trim() != value.trim()) {
            // the user manually set the text field value to something else,
            // so ditch all utterance alternatives and keep only what the user said
            lastFinalUtterances = listOf()
        }
    }

    fun getUtterancesWithConfidence(): List<Pair<String, Float>> {
        return lastFinalUtterances.ifEmpty {
            // the user inserted this value manually, so confidence = 1.0
            listOf(Pair(lastTextFieldInput, 1.0f))
        }
    }

    fun onSttClick() {
        sttInputDevice.onClick(this::onReceiveInputEvent)
    }

    fun onSttLoadAfterPermissionRequest() {
        sttInputDevice.tryLoad(null)
    }

    /** Fork: run the given input as a command; the answer arrives through [answer]. */
    fun runCommand(utterances: List<Pair<String, Float>>) {
        if (utterances.isEmpty() || utterances[0].first.isBlank()) {
            return
        }
        closeJob?.cancel()
        skillEvaluator.processInputEvent(InputEvent.Final(utterances))
    }

    /**
     * Fork: follow the evaluator's answers given while this popup is open. Answers that need the
     * app open it; the others are shown here, and the popup closes a few seconds after they have
     * been spoken, unless the skill asked a follow-up question (then the evaluator listens again).
     */
    private fun watchAnswers() {
        viewModelScope.launch {
            var seen = answerCount()
            skillEvaluator.state.collect { log ->
                if (log.pendingQuestion != null) {
                    // a (follow-up) input is being evaluated, don't close in the meantime
                    closeJob?.cancel()
                    _textFieldValue.value = log.pendingQuestion.userInput
                }
                val count = answerCount()
                if (count <= seen) {
                    return@collect
                }
                seen = count
                val output = log.interactions.lastOrNull()?.questionsAnswers?.lastOrNull()?.answer
                    ?: return@collect
                if (PopupAnswerPolicy.needsApp(output)) {
                    _assistantEvents.tryEmit(AssistantEvent.OPEN_APP)
                    return@collect
                }
                _answer.value = output
                if (output.getInteractionPlan(skillContext).reopenMicrophone) {
                    // the skill asked back ("Für wann?"): empty the field for the reply
                    lastFinalUtterances = listOf()
                    lastTextFieldInput = ""
                    _textFieldValue.value = ""
                } else {
                    skillContext.speechOutputDevice.runWhenFinishedSpeaking {
                        closeJob?.cancel()
                        closeJob = viewModelScope.launch {
                            delay(CLOSE_AFTER_ANSWER_MILLIS)
                            _assistantEvents.tryEmit(AssistantEvent.CLOSE)
                        }
                    }
                }
            }
        }
    }

    private fun answerCount() =
        skillEvaluator.state.value.interactions.sumOf { it.questionsAnswers.size }

    private fun onReceiveInputEvent(inputEvent: InputEvent) {
        when (inputEvent) {
            is InputEvent.Partial -> {
                // the text field will show the partial value, but the previous value will be kept
                _textFieldValue.value = inputEvent.utterance
            }
            is InputEvent.Error,
            InputEvent.None -> {
                // in case of error or in case the user said nothing, restore the previous value
                _textFieldValue.value = lastTextFieldInput
            }
            is InputEvent.Final -> {
                // receiving a final event from the STT behaves almost identically as receiving a
                // new value in setTextFieldValue when the user types manually
                lastTextFieldInput = inputEvent.utterances[0].first
                _textFieldValue.value = inputEvent.utterances[0].first
                lastFinalUtterances = inputEvent.utterances
                if (assistantMode) {
                    runCommand(inputEvent.utterances)
                }
            }
        }
    }

    companion object {
        private const val CLOSE_AFTER_ANSWER_MILLIS = 1500L
        private const val LISTEN_AGAIN_CHECK_MILLIS = 600L
    }
}

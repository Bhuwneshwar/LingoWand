package com.lingowand.app.features.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

data class SpeechRecognitionState(
    val isListening: Boolean = false,
    val onDeviceSupported: Boolean = false,
    val recognitionAvailable: Boolean = false,
    val partialText: String = "",
    val errorMessage: String? = null,
)

/**
 * Offline-first speech recognition wrapper preferring Android's on-device SpeechRecognizer
 * (API 31+) or `EXTRA_PREFER_OFFLINE` without making cloud APIs mandatory.
 */
class OfflineSpeechRecognizer(
    private val context: Context,
    private val onFinalTranscript: (String) -> Unit,
) {
    private val onDeviceSupported: Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        } else {
            false
        }

    private val anyRecognitionAvailable: Boolean =
        onDeviceSupported || SpeechRecognizer.isRecognitionAvailable(context)

    private val _state = MutableStateFlow(
        SpeechRecognitionState(
            onDeviceSupported = onDeviceSupported,
            recognitionAvailable = anyRecognitionAvailable,
        ),
    )
    val state: StateFlow<SpeechRecognitionState> = _state.asStateFlow()

    private var recognizer: SpeechRecognizer? = null

    fun startListening(languageCode: String) {
        if (!anyRecognitionAvailable) {
            _state.update {
                it.copy(
                    errorMessage = "No speech recognition service is available on this device. You can type or paste text below.",
                )
            }
            return
        }

        stopListening()
        val instance = createRecognizer() ?: run {
            _state.update { it.copy(errorMessage = "Could not initialize speech recognizer.") }
            return
        }
        recognizer = instance

        instance.setRecognitionListener(
            object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _state.update { it.copy(isListening = true, errorMessage = null, partialText = "") }
                }

                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _state.update { it.copy(isListening = false) }
                }

                override fun onError(error: Int) {
                    val message = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized. Try speaking clearly."
                        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Offline speech pack missing for this language on your device."
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "Offline speech language pack not installed on device."
                        else -> "Speech recognition stopped (code $error)."
                    }
                    _state.update { it.copy(isListening = false, errorMessage = message) }
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val transcript = matches?.firstOrNull().orEmpty().trim()
                    _state.update { it.copy(isListening = false, partialText = "") }
                    if (transcript.isNotEmpty()) {
                        onFinalTranscript(transcript)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (partial.isNotEmpty()) {
                        _state.update { it.copy(partialText = partial) }
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            },
        )

        val localeTag = Locale.forLanguageTag(languageCode).toLanguageTag()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        instance.startListening(intent)
    }

    fun stopListening() {
        runCatching { recognizer?.stopListening() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        _state.update { it.copy(isListening = false) }
    }

    fun release() {
        stopListening()
    }

    private fun createRecognizer(): SpeechRecognizer? =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && onDeviceSupported) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context.applicationContext)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
            }
        }.getOrNull()
}

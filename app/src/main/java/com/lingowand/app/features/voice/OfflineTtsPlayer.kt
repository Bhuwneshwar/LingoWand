package com.lingowand.app.features.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

enum class TtsPlaybackStatus {
    IDLE,
    PLAYING,
    PAUSED,
}

data class TtsPlayerState(
    val initialized: Boolean = false,
    val status: TtsPlaybackStatus = TtsPlaybackStatus.IDLE,
    val currentSentenceIndex: Int = 0,
    val totalSentences: Int = 0,
    val statusMessage: String? = null,
)

/**
 * Offline-first Android TextToSpeech player supporting Play, Pause, Resume, and Stop
 * via sentence-level utterance sequencing.
 */
class OfflineTtsPlayer(context: Context) {

    private val _state = MutableStateFlow(TtsPlayerState())
    val state: StateFlow<TtsPlayerState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var sentences: List<String> = emptyList()
    private var activeLanguageCode: String = "en"

    init {
        tts = TextToSpeech(context.applicationContext) { initStatus ->
            val ok = (initStatus == TextToSpeech.SUCCESS)
            if (ok) {
                tts?.setOnUtteranceProgressListener(
                    object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit

                        override fun onDone(utteranceId: String?) {
                            val idx = utteranceId?.removePrefix("utt_")?.toIntOrNull() ?: return
                            val nextIdx = idx + 1
                            if (nextIdx < sentences.size && _state.value.status == TtsPlaybackStatus.PLAYING) {
                                _state.update { it.copy(currentSentenceIndex = nextIdx) }
                                speakSentence(nextIdx)
                            } else if (nextIdx >= sentences.size) {
                                _state.update {
                                    it.copy(
                                        status = TtsPlaybackStatus.IDLE,
                                        currentSentenceIndex = 0,
                                    )
                                }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _state.update {
                                it.copy(
                                    status = TtsPlaybackStatus.IDLE,
                                    statusMessage = "Offline TTS playback error.",
                                )
                            }
                        }
                    },
                )
            }
            _state.update {
                it.copy(
                    initialized = ok,
                    statusMessage = if (ok) null else "Text-to-Speech engine unavailable on this device.",
                )
            }
        }
    }

    fun speakOrResume(text: String, languageCode: String) {
        val engine = tts ?: return
        if (!_state.value.initialized) {
            _state.update { it.copy(statusMessage = "TTS engine is still initializing.") }
            return
        }

        val newSentences = TtsSentenceSplitter.splitSentences(text)
        if (newSentences.isEmpty()) return

        val resumeSame = (_state.value.status == TtsPlaybackStatus.PAUSED &&
            sentences == newSentences &&
            activeLanguageCode == languageCode &&
            _state.value.currentSentenceIndex < newSentences.size)

        if (!configureOfflineVoice(engine, languageCode)) {
            return
        }

        activeLanguageCode = languageCode
        sentences = newSentences
        val startIndex = if (resumeSame) _state.value.currentSentenceIndex else 0

        _state.update {
            it.copy(
                status = TtsPlaybackStatus.PLAYING,
                currentSentenceIndex = startIndex,
                totalSentences = newSentences.size,
                statusMessage = null,
            )
        }
        speakSentence(startIndex)
    }

    fun pause() {
        if (_state.value.status != TtsPlaybackStatus.PLAYING) return
        tts?.stop()
        _state.update { it.copy(status = TtsPlaybackStatus.PAUSED) }
    }

    fun stop() {
        tts?.stop()
        sentences = emptyList()
        _state.update {
            it.copy(
                status = TtsPlaybackStatus.IDLE,
                currentSentenceIndex = 0,
                totalSentences = 0,
            )
        }
    }

    fun release() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    private fun configureOfflineVoice(engine: TextToSpeech, languageCode: String): Boolean {
        val locale = Locale.forLanguageTag(languageCode)
        val availability = engine.isLanguageAvailable(locale)
        if (availability < TextToSpeech.LANG_AVAILABLE) {
            _state.update {
                it.copy(
                    status = TtsPlaybackStatus.IDLE,
                    statusMessage = "Offline TTS voice for ${locale.displayLanguage.ifBlank { languageCode }} is not installed on this device.",
                )
            }
            return false
        }

        engine.language = locale
        val offlineVoice = engine.voices?.firstOrNull { voice ->
            voice.locale.language.equals(locale.language, ignoreCase = true) &&
                !voice.isNetworkConnectionRequired
        }
        if (offlineVoice != null) {
            engine.voice = offlineVoice
        }
        return true
    }

    private fun speakSentence(index: Int) {
        val engine = tts ?: return
        val sentence = sentences.getOrNull(index) ?: return
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "utt_$index")
        }
        engine.speak(sentence, TextToSpeech.QUEUE_FLUSH, params, "utt_$index")
    }
}

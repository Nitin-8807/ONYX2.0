package com.example.core.audio

import android.content.Context
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Lightweight on-device TextToSpeech wrapper with speaking-state callbacks so
 * hands-free wake-word listening pauses automatically while Onyx is speaking.
 */
class VoiceController(
    context: Context,
    private val onSpeakingStateChanged: (Boolean) -> Unit = {},
) : TextToSpeech.OnInitListener {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = TextToSpeech(appContext, this)
    private var isReady: Boolean = false
    private var pendingRate: Float = 1.0f

    @Volatile
    var isSpeaking: Boolean = false
        private set

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale.US)
            isReady = result != TextToSpeech.LANG_MISSING_DATA &&
                result != TextToSpeech.LANG_NOT_SUPPORTED
            tts?.setSpeechRate(pendingRate)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    isSpeaking = true
                    onSpeakingStateChanged(true)
                }

                override fun onDone(utteranceId: String?) {
                    isSpeaking = false
                    onSpeakingStateChanged(false)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    isSpeaking = false
                    onSpeakingStateChanged(false)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    isSpeaking = false
                    onSpeakingStateChanged(false)
                }
            })
        }
    }

    fun setSpeechRate(rate: Float) {
        pendingRate = rate.coerceIn(0.6f, 1.6f)
        if (isReady) {
            tts?.setSpeechRate(pendingRate)
        }
    }

    fun speak(text: String) {
        if (!isReady || text.isBlank()) return
        val clean = text
            .replace("[Sample Response • Firebase required for Gemini]", "")
            .trim()
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "onyx_utt")
    }

    fun stop() {
        isSpeaking = false
        tts?.stop()
        onSpeakingStateChanged(false)
    }

    fun release() {
        isSpeaking = false
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    fun isSpeechRecognitionAvailable(): Boolean {
        return SpeechRecognizer.isRecognitionAvailable(appContext)
    }
}

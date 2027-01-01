package com.example.core.audio

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import java.util.Locale

/**
 * Lightweight, zero-model-weight hands-free Wake Word & Active-Until-Sleep listener
 * using Android's built-in SpeechRecognizer (safe for 1–2 GB RAM devices).
 *
 * - In STANDBY: listens for the wake phrase (custom phrase, "hey onyx", "onyx", or "jarvis").
 * - In AWAKE mode: stays active turn after turn until the user speaks a sleep phrase
 *   ("sleep", "so jao", "stop listening", "go to sleep", "band ho jao", "good night onyx", "dismiss").
 */
class OnyxWakeWordManager(
    context: Context,
    private val onWakeDetected: (trailingCommand: String?) -> Unit,
    private val onCommandHeard: (command: String) -> Unit,
    private val onSleepDetected: () -> Unit,
    private val onPartialText: (String) -> Unit,
    private val onListeningChanged: (Boolean) -> Unit,
    private val onErrorMessage: (String) -> Unit,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null

    private var shouldRunLoop = false
    private var isAwakeActive = false
    private var isPausedForTts = false
    private var wakePhrase: String = "hey onyx"
    private var consecutiveErrors = 0

    private val restartRunnable = Runnable {
        if (shouldRunLoop && !isPausedForTts) {
            startSingleRecognitionCycle()
        }
    }

    fun setWakePhrase(phrase: String) {
        val cleaned = phrase.trim().lowercase(Locale.ROOT)
        wakePhrase = if (cleaned.isNotBlank()) cleaned.take(40) else "hey onyx"
    }

    fun setAwakeMode(awake: Boolean) {
        isAwakeActive = awake
    }

    fun pauseForSpeech(speaking: Boolean) {
        mainHandler.post {
            isPausedForTts = speaking
            if (speaking) {
                mainHandler.removeCallbacks(restartRunnable)
                stopRecognizerSafely()
                onListeningChanged(false)
            } else if (shouldRunLoop) {
                scheduleRestart(450L)
            }
        }
    }

    fun startLoop() {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                onErrorMessage("On-device speech recognizer unavailable on this device.")
                onListeningChanged(false)
                return@post
            }
            shouldRunLoop = true
            consecutiveErrors = 0
            if (!isPausedForTts) {
                startSingleRecognitionCycle()
            }
        }
    }

    fun stopLoop() {
        mainHandler.post {
            shouldRunLoop = false
            mainHandler.removeCallbacks(restartRunnable)
            stopRecognizerSafely()
            onPartialText("")
            onListeningChanged(false)
        }
    }

    fun release() {
        mainHandler.post {
            shouldRunLoop = false
            mainHandler.removeCallbacks(restartRunnable)
            stopRecognizerSafely()
            runCatching { recognizer?.destroy() }
            recognizer = null
            onListeningChanged(false)
        }
    }

    private fun startSingleRecognitionCycle() {
        if (!shouldRunLoop || isPausedForTts) return
        try {
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
                    setRecognitionListener(listener)
                }
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_500L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1_200L)
            }
            recognizer?.startListening(intent)
            onListeningChanged(true)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start SpeechRecognizer cycle", e)
            onListeningChanged(false)
            scheduleRestart(1_500L)
        }
    }

    private fun stopRecognizerSafely() {
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.stopListening() }
    }

    private fun scheduleRestart(delayMs: Long) {
        mainHandler.removeCallbacks(restartRunnable)
        if (shouldRunLoop && !isPausedForTts) {
            mainHandler.postDelayed(restartRunnable, delayMs)
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            consecutiveErrors = 0
            onListeningChanged(true)
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            onListeningChanged(false)
        }

        override fun onError(error: Int) {
            onListeningChanged(false)
            onPartialText("")
            if (!shouldRunLoop || isPausedForTts) return

            val delayMs = when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    shouldRunLoop = false
                    onErrorMessage("Grant microphone permission to use Wake Word.")
                    return
                }
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                -> 280L
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                    runCatching { recognizer?.cancel() }
                    900L
                }
                SpeechRecognizer.ERROR_CLIENT,
                SpeechRecognizer.ERROR_AUDIO,
                -> {
                    consecutiveErrors++
                    if (consecutiveErrors >= 5) {
                        runCatching { recognizer?.destroy() }
                        recognizer = null
                        consecutiveErrors = 0
                    }
                    1_200L
                }
                else -> {
                    consecutiveErrors++
                    (600L * consecutiveErrors.coerceAtMost(5))
                }
            }
            scheduleRestart(delayMs)
        }

        override fun onResults(results: Bundle?) {
            onListeningChanged(false)
            onPartialText("")
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            val best = matches.firstOrNull()?.trim().orEmpty()
            if (best.isNotEmpty()) {
                handleTranscript(best)
            }
            if (shouldRunLoop && !isPausedForTts) {
                scheduleRestart(350L)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotEmpty() && isAwakeActive) {
                onPartialText(partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun handleTranscript(raw: String) {
        val lower = raw.lowercase(Locale.ROOT).trim()

        if (isAwakeActive) {
            if (matchesSleepPhrase(lower)) {
                isAwakeActive = false
                onSleepDetected()
                return
            }
            // Strip wake phrase prefix if user repeated it while already awake.
            val cleaned = stripWakePrefix(raw) ?: raw
            if (cleaned.isNotBlank()) {
                onCommandHeard(cleaned)
            }
        } else {
            val wakeMatch = matchWakeWord(raw)
            if (wakeMatch != null) {
                isAwakeActive = true
                onWakeDetected(wakeMatch.takeIf { it.isNotBlank() })
            }
        }
    }

    private fun matchWakeWord(raw: String): String? {
        val lower = raw.lowercase(Locale.ROOT)
        val candidates = linkedSetOf(
            wakePhrase,
            "hey onyx",
            "ok onyx",
            "hello onyx",
            "onyx",
            "hey jarvis",
            "jarvis",
        ).filter { it.isNotBlank() }

        for (phrase in candidates) {
            val idx = lower.indexOf(phrase)
            if (idx >= 0) {
                val after = raw.substring(idx + phrase.length).trim(' ', ',', '.', '!', '?')
                return after
            }
        }
        return null
    }

    private fun stripWakePrefix(raw: String): String? {
        val lower = raw.lowercase(Locale.ROOT)
        val candidates = listOf(wakePhrase, "hey onyx", "ok onyx", "onyx", "jarvis")
        for (phrase in candidates) {
            if (lower.startsWith(phrase)) {
                return raw.substring(phrase.length).trim(' ', ',', '.', '!', '?')
            }
        }
        return null
    }

    companion object {
        private const val TAG = "OnyxWakeWord"

        private val SLEEP_PHRASES = listOf(
            "go to sleep",
            "stop listening",
            "good night onyx",
            "goodnight onyx",
            "so jao",
            "band ho jao",
            "sleep onyx",
            "dismiss",
            "sleep",
        )

        fun matchesSleepPhrase(lowerInput: String): Boolean {
            val trimmed = lowerInput.trim(' ', '.', '!', '?')
            return SLEEP_PHRASES.any { phrase ->
                trimmed == phrase ||
                    trimmed.startsWith("$phrase ") ||
                    trimmed.endsWith(" $phrase")
            }
        }
    }
}

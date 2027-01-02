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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener as VoskRecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.util.Locale

/**
 * Dual-engine hands-free Wake Word & Active-Until-Sleep listener:
 *
 * 1. Primary: **Vosk Offline** (`org.vosk.android.SpeechService`) — captures raw PCM audio
 *    directly via AudioRecord for **100% silent (zero beep), 100% offline** listening once a
 *    compact model (~40–42 MB) is downloaded in Settings.
 * 2. Fallback: Android `SpeechRecognizer` with gentler restart backoff when no Vosk model
 *    is installed yet.
 */
class OnyxWakeWordManager(
    context: Context,
    private val onWakeDetected: (trailingCommand: String?) -> Unit,
    private val onCommandHeard: (command: String) -> Unit,
    private val onSleepDetected: () -> Unit,
    private val onPartialText: (String) -> Unit,
    private val onListeningChanged: (Boolean) -> Unit,
    private val onErrorMessage: (String) -> Unit,
    private val onEngineChanged: (String) -> Unit = {},
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val voskMutex = Mutex()

    // Fallback Android SpeechRecognizer (used only when no Vosk model is installed)
    private var androidRecognizer: SpeechRecognizer? = null

    // Primary Vosk silent offline engine
    @Volatile private var voskModel: Model? = null
    @Volatile private var voskRecognizer: Recognizer? = null
    @Volatile private var voskService: SpeechService? = null
    @Volatile private var usingVoskEngine: Boolean = false

    @Volatile private var shouldRunLoop = false
    @Volatile private var isAwakeActive = false
    @Volatile private var isPausedForTts = false
    @Volatile private var wakePhrase: String = "hey onyx"
    @Volatile private var loopGeneration: Long = 0L
    @Volatile private var lastWakeTriggerMs: Long = 0L
    private var consecutiveErrors = 0
    private var consecutiveVoskErrors = 0
    private var lastPartialHandled = ""

    private val restartRunnable = Runnable {
        if (shouldRunLoop && !isPausedForTts && !usingVoskEngine) {
            startAndroidRecognitionCycle()
        }
    }

    private val voskRetryRunnable = Runnable {
        if (shouldRunLoop && !isPausedForTts) {
            val installedModelDir = VoskModelManager.getInstalledModelDir(appContext)
            if (installedModelDir != null) {
                startOrResumeVosk(installedModelDir)
            } else {
                onEngineChanged(ENGINE_ANDROID_FALLBACK)
                startAndroidFallbackIfAvailable()
            }
        }
    }

    fun setWakePhrase(phrase: String) {
        val cleaned = phrase.trim().lowercase(Locale.ROOT)
        wakePhrase = if (cleaned.isNotBlank()) cleaned.take(40) else "hey onyx"
    }

    fun setAwakeMode(awake: Boolean) {
        isAwakeActive = awake
    }

    fun refreshEngineLabel() {
        val label = when {
            usingVoskEngine && voskService != null -> activeVoskLabel()
            VoskModelManager.isModelInstalled(appContext) -> ENGINE_VOSK_READY
            else -> ENGINE_ANDROID_FALLBACK
        }
        mainHandler.post { onEngineChanged(label) }
    }

    private fun activeVoskLabel(): String {
        val lang = VoskModelManager.getInstalledLang(appContext)
        return when (lang) {
            VoskModelLang.EN_IN -> ENGINE_VOSK_EN_IN_ACTIVE
            VoskModelLang.HI -> ENGINE_VOSK_HI_ACTIVE
            VoskModelLang.EN_US -> ENGINE_VOSK_EN_ACTIVE
            null -> ENGINE_VOSK_ACTIVE
        }
    }

    fun pauseForSpeech(speaking: Boolean) {
        mainHandler.post {
            isPausedForTts = speaking
            if (usingVoskEngine) {
                runCatching { voskService?.setPause(speaking) }
                onListeningChanged(!speaking && shouldRunLoop)
                if (speaking) onPartialText("")
            } else {
                if (speaking) {
                    mainHandler.removeCallbacks(restartRunnable)
                    stopAndroidRecognizerSafely()
                    onListeningChanged(false)
                } else if (shouldRunLoop) {
                    scheduleAndroidRestart(650L)
                }
            }
        }
    }

    fun startLoop() {
        mainHandler.post {
            loopGeneration++
            shouldRunLoop = true
            consecutiveErrors = 0
            consecutiveVoskErrors = 0
            mainHandler.removeCallbacks(voskRetryRunnable)
            val installedModelDir = VoskModelManager.getInstalledModelDir(appContext)
            if (installedModelDir != null) {
                startOrResumeVosk(installedModelDir)
            } else {
                onEngineChanged(ENGINE_ANDROID_FALLBACK)
                startAndroidFallbackIfAvailable()
            }
        }
    }

    fun stopLoop() {
        mainHandler.post {
            loopGeneration++
            shouldRunLoop = false
            mainHandler.removeCallbacks(restartRunnable)
            mainHandler.removeCallbacks(voskRetryRunnable)
            stopAndroidRecognizerSafely()
            if (usingVoskEngine) {
                runCatching { voskService?.setPause(true) }
            }
            onPartialText("")
            onListeningChanged(false)
        }
    }

    /**
     * Fully stops and destroys Vosk SpeechService/Model + Android SpeechRecognizer so the
     * hardware AudioRecord handle and ~42 MB RAM model are immediately freed during
     * MAIN_APP <-> FLOATING_OVERLAY mic handoff.
     */
    fun releaseAudioForHandoff() {
        val gen = ++loopGeneration
        shouldRunLoop = false
        mainHandler.post {
            mainHandler.removeCallbacks(restartRunnable)
            mainHandler.removeCallbacks(voskRetryRunnable)
            stopAndroidRecognizerSafely()
            onPartialText("")
            onListeningChanged(false)
        }
        ioScope.launch {
            voskMutex.withLock {
                // Only tear down if no newer startLoop() reclaimed ownership meanwhile.
                if (loopGeneration == gen || !shouldRunLoop) {
                    releaseVoskObjectsUnsafe()
                }
            }
        }
    }

    fun reloadEngine() {
        ioScope.launch {
            val wasRunning = shouldRunLoop
            shutdownVoskLocked()
            withContext(Dispatchers.Main) {
                mainHandler.removeCallbacks(restartRunnable)
                stopAndroidRecognizerSafely()
                onListeningChanged(false)
                onPartialText("")
            }
            val modelDir = VoskModelManager.getInstalledModelDir(appContext)
            if (wasRunning) {
                withContext(Dispatchers.Main) {
                    if (modelDir != null) {
                        startOrResumeVosk(modelDir)
                    } else {
                        onEngineChanged(ENGINE_ANDROID_FALLBACK)
                        startAndroidFallbackIfAvailable()
                    }
                }
            } else {
                refreshEngineLabel()
            }
        }
    }

    suspend fun unloadVoskAndRun(block: suspend () -> Unit) {
        val wasRunning = shouldRunLoop
        withContext(Dispatchers.Main) {
            mainHandler.removeCallbacks(restartRunnable)
            stopAndroidRecognizerSafely()
            onListeningChanged(false)
            onPartialText("")
        }
        withContext(Dispatchers.IO) {
            shutdownVoskLocked()
            block()
        }
        if (wasRunning) {
            withContext(Dispatchers.Main) {
                val modelDir = VoskModelManager.getInstalledModelDir(appContext)
                if (modelDir != null) {
                    startOrResumeVosk(modelDir)
                } else {
                    onEngineChanged(ENGINE_ANDROID_FALLBACK)
                    startAndroidFallbackIfAvailable()
                }
            }
        } else {
            refreshEngineLabel()
        }
    }

    fun release() {
        shouldRunLoop = false
        mainHandler.post {
            mainHandler.removeCallbacks(restartRunnable)
            stopAndroidRecognizerSafely()
            runCatching { androidRecognizer?.destroy() }
            androidRecognizer = null
            onListeningChanged(false)
        }
        ioScope.launch {
            shutdownVoskLocked()
            ioScope.cancel()
        }
    }

    private fun startOrResumeVosk(modelDir: File) {
        // Stop Android fallback immediately so mic is free for Vosk AudioRecord.
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.removeCallbacks(voskRetryRunnable)
        stopAndroidRecognizerSafely()

        val existingService = voskService
        if (usingVoskEngine && existingService != null) {
            runCatching { existingService.setPause(isPausedForTts) }
            onEngineChanged(activeVoskLabel())
            onListeningChanged(!isPausedForTts)
            return
        }

        val myGen = loopGeneration
        onEngineChanged(ENGINE_VOSK_LOADING)
        ioScope.launch {
            val startResult = voskMutex.withLock {
                try {
                    if (!shouldRunLoop || myGen != loopGeneration) return@withLock Result.success(false)
                    // Dispose stale instances if any
                    releaseVoskObjectsUnsafe()

                    val model = Model(modelDir.absolutePath)
                    if (!shouldRunLoop || myGen != loopGeneration) {
                        runCatching { model.close() }
                        return@withLock Result.success(false)
                    }
                    val recognizer = Recognizer(model, SAMPLE_RATE_HZ)
                    val service = SpeechService(recognizer, SAMPLE_RATE_HZ)

                    voskModel = model
                    voskRecognizer = recognizer
                    voskService = service
                    usingVoskEngine = true

                    service.startListening(voskListener)
                    if (isPausedForTts) {
                        service.setPause(true)
                    }
                    Result.success(true)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to initialize Vosk offline engine", e)
                    releaseVoskObjectsUnsafe()
                    Result.failure(e)
                }
            }

            withContext(Dispatchers.Main) {
                if (myGen != loopGeneration) return@withContext
                if (startResult.isSuccess && startResult.getOrDefault(false)) {
                    consecutiveVoskErrors = 0
                    onEngineChanged(activeVoskLabel())
                    onListeningChanged(!isPausedForTts && shouldRunLoop)
                } else if (startResult.isFailure && shouldRunLoop) {
                    onEngineChanged(ENGINE_ANDROID_FALLBACK)
                    onErrorMessage("Vosk could not start (${startResult.exceptionOrNull()?.message ?: "mic error"}). Using fallback.")
                    startAndroidFallbackIfAvailable()
                }
            }
        }
    }

    private suspend fun shutdownVoskLocked() {
        voskMutex.withLock {
            releaseVoskObjectsUnsafe()
        }
    }

    private fun releaseVoskObjectsUnsafe() {
        usingVoskEngine = false
        val service = voskService
        voskService = null
        val recognizer = voskRecognizer
        voskRecognizer = null
        val model = voskModel
        voskModel = null

        runCatching { service?.stop() }
        runCatching { service?.shutdown() }
        runCatching { recognizer?.close() }
        runCatching { model?.close() }
    }

    private val voskListener = object : VoskRecognitionListener {
        override fun onPartialResult(hypothesis: String?) {
            val text = parseVoskField(hypothesis, "partial")
            if (text.isBlank()) return
            mainHandler.post {
                if (!shouldRunLoop || isPausedForTts) return@post
                if (isAwakeActive) {
                    if (text != lastPartialHandled) {
                        lastPartialHandled = text
                        onPartialText(text)
                    }
                } else {
                    // Instant wake-word detection on partial speech (no waiting for long silence!)
                    val wakeMatch = matchWakeWord(text)
                    val now = System.currentTimeMillis()
                    if (wakeMatch != null && now - lastWakeTriggerMs > WAKE_DEBOUNCE_MS) {
                        lastWakeTriggerMs = now
                        isAwakeActive = true
                        lastPartialHandled = ""
                        onPartialText("")
                        onWakeDetected(null)
                    }
                }
            }
        }

        override fun onResult(hypothesis: String?) {
            val text = parseVoskField(hypothesis, "text")
            if (text.isBlank()) return
            mainHandler.post {
                lastPartialHandled = ""
                onPartialText("")
                if (!shouldRunLoop || isPausedForTts) return@post
                handleTranscript(text)
            }
        }

        override fun onFinalResult(hypothesis: String?) {
            val text = parseVoskField(hypothesis, "text")
            mainHandler.post {
                lastPartialHandled = ""
                onPartialText("")
                if (text.isNotBlank() && shouldRunLoop && !isPausedForTts) {
                    handleTranscript(text)
                }
            }
        }

        override fun onError(exception: Exception?) {
            Log.w(TAG, "Vosk recognition error", exception)
            mainHandler.post {
                onPartialText("")
                onListeningChanged(false)
                if (!shouldRunLoop) return@post
                consecutiveVoskErrors++
                val retryGen = loopGeneration
                ioScope.launch {
                    shutdownVoskLocked()
                    withContext(Dispatchers.Main) {
                        if (!shouldRunLoop || retryGen != loopGeneration || isPausedForTts) return@withContext
                        if (consecutiveVoskErrors <= 3) {
                            onErrorMessage("Vosk reconnecting… (${exception?.message ?: "audio busy"})")
                            mainHandler.removeCallbacks(voskRetryRunnable)
                            mainHandler.postDelayed(voskRetryRunnable, 1_800L)
                        } else {
                            onEngineChanged(ENGINE_ANDROID_FALLBACK)
                            onErrorMessage("Vosk mic busy — switched to fallback listener.")
                            startAndroidFallbackIfAvailable()
                        }
                    }
                }
            }
        }

        override fun onTimeout() {
            mainHandler.post {
                onPartialText("")
            }
        }
    }

    private fun parseVoskField(json: String?, field: String): String {
        if (json.isNullOrBlank()) return ""
        return runCatching {
            JSONObject(json).optString(field, "").trim()
        }.getOrDefault("")
    }

    // ---- Android SpeechRecognizer Fallback (softened backoff to reduce beeps) ----

    private fun startAndroidFallbackIfAvailable() {
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            onErrorMessage("Speech recognizer unavailable. Download Vosk model in Settings for offline listening.")
            onListeningChanged(false)
            return
        }
        if (!isPausedForTts) {
            startAndroidRecognitionCycle()
        }
    }

    private fun startAndroidRecognitionCycle() {
        if (!shouldRunLoop || isPausedForTts || usingVoskEngine) return
        try {
            if (androidRecognizer == null) {
                androidRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
                    setRecognitionListener(androidListener)
                }
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2_000L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1_600L)
            }
            androidRecognizer?.startListening(intent)
            onListeningChanged(true)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start fallback SpeechRecognizer cycle", e)
            onListeningChanged(false)
            scheduleAndroidRestart(2_400L)
        }
    }

    private fun stopAndroidRecognizerSafely() {
        runCatching { androidRecognizer?.cancel() }
        runCatching { androidRecognizer?.stopListening() }
    }

    private fun scheduleAndroidRestart(delayMs: Long) {
        mainHandler.removeCallbacks(restartRunnable)
        if (shouldRunLoop && !isPausedForTts && !usingVoskEngine) {
            mainHandler.postDelayed(restartRunnable, delayMs)
        }
    }

    private val androidListener = object : RecognitionListener {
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
            if (!shouldRunLoop || isPausedForTts || usingVoskEngine) return

            // Gentler backoff than before so Android fallback doesn't spam chimes continuously.
            val delayMs = when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    shouldRunLoop = false
                    onErrorMessage("Grant microphone permission to use Wake Word.")
                    return
                }
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                -> 2_200L
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                    runCatching { androidRecognizer?.cancel() }
                    1_500L
                }
                SpeechRecognizer.ERROR_CLIENT,
                SpeechRecognizer.ERROR_AUDIO,
                -> {
                    consecutiveErrors++
                    if (consecutiveErrors >= 5) {
                        runCatching { androidRecognizer?.destroy() }
                        androidRecognizer = null
                        consecutiveErrors = 0
                    }
                    2_200L
                }
                else -> {
                    consecutiveErrors++
                    (1_200L * consecutiveErrors.coerceAtMost(4))
                }
            }
            scheduleAndroidRestart(delayMs)
        }

        override fun onResults(results: Bundle?) {
            onListeningChanged(false)
            onPartialText("")
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            val best = matches.firstOrNull()?.trim().orEmpty()
            if (best.isNotEmpty()) {
                handleTranscript(best)
            }
            if (shouldRunLoop && !isPausedForTts && !usingVoskEngine) {
                scheduleAndroidRestart(900L)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isEmpty()) return
            if (isAwakeActive) {
                onPartialText(partial)
            } else {
                val now = System.currentTimeMillis()
                if (matchWakeWord(partial) != null && now - lastWakeTriggerMs > WAKE_DEBOUNCE_MS) {
                    lastWakeTriggerMs = now
                    isAwakeActive = true
                    onWakeDetected(null)
                }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    // ---- Shared Wake / Sleep transcript routing ----

    private fun handleTranscript(raw: String) {
        val lower = raw.lowercase(Locale.ROOT).trim()
        val now = System.currentTimeMillis()

        if (isAwakeActive) {
            if (matchesSleepPhrase(lower)) {
                isAwakeActive = false
                onSleepDetected()
                return
            }
            val stripped = stripWakePrefix(raw)
            // If user just triggered wake word via partial result a moment ago, swallow bare duplicate wake word
            if (stripped != null && stripped.isBlank() && now - lastWakeTriggerMs <= WAKE_DEBOUNCE_MS) {
                return
            }
            val cleaned = stripped ?: raw
            if (cleaned.isNotBlank()) {
                onCommandHeard(cleaned)
            }
        } else {
            val wakeMatch = matchWakeWord(raw)
            if (wakeMatch != null) {
                lastWakeTriggerMs = now
                isAwakeActive = true
                onWakeDetected(wakeMatch.takeIf { it.isNotBlank() })
            }
        }
    }

    private fun matchWakeWord(raw: String): String? {
        val lower = raw.lowercase(Locale.ROOT).trim()
        val candidates = linkedSetOf(
            wakePhrase,
            // English & phonetic variants heard by Vosk EN small model
            "hey onyx",
            "ok onyx",
            "hello onyx",
            "hi onyx",
            "he onyx",
            "hay onyx",
            "a onyx",
            "hey onix",
            "ok onix",
            "hey onx",
            "hey on ex",
            "onyx",
            "onix",
            "honics",
            "on ex",
            "on ix",
            "annex",
            "hey jarvis",
            "ok jarvis",
            "hello jarvis",
            "jarvis",
            "jarves",
            // Devanagari phonetic variants heard by Vosk Hindi small model (vosk-model-small-hi-0.22)
            "हे ओनिक्स",
            "ओके ओनिक्स",
            "है ओनिक्स",
            "हाय ओनिक्स",
            "ए ओनिक्स",
            "हे ऑनिक्स",
            "हे आनिक्स",
            "ओनिक्स",
            "ऑनिक्स",
            "आनिक्स",
            "आनेक्स",
            "अनेक्स",
            "ओनिख्स",
            "ऑन एक्स",
            "ओनिस",
            "हे जार्विस",
            "ओके जार्विस",
            "हे जरविस",
            "जार्विस",
            "जरविस",
            "जर्विस",
        ).filter { it.isNotBlank() }

        for (phrase in candidates) {
            val isAscii = phrase.all { it.code < 128 }
            val matchIdx = if (isAscii && phrase.length <= 6) {
                val regex = Regex("""\b${Regex.escape(phrase)}\b""", RegexOption.IGNORE_CASE)
                regex.find(lower)?.range?.first ?: -1
            } else {
                lower.indexOf(phrase)
            }
            if (matchIdx >= 0) {
                val after = raw.substring((matchIdx + phrase.length).coerceAtMost(raw.length))
                    .trim(' ', ',', '.', '!', '?')
                return after
            }
        }
        return null
    }

    private fun stripWakePrefix(raw: String): String? {
        val lower = raw.lowercase(Locale.ROOT).trim()
        val candidates = listOf(
            wakePhrase,
            "hey onyx",
            "ok onyx",
            "hello onyx",
            "hi onyx",
            "hey onix",
            "hey on ex",
            "onyx",
            "onix",
            "honics",
            "hey jarvis",
            "ok jarvis",
            "jarvis",
            "हे ओनिक्स",
            "हे ऑनिक्स",
            "है ओनिक्स",
            "हाय ओनिक्स",
            "ए ओनिक्स",
            "ओके ओनिक्स",
            "ओनिक्स",
            "ऑनिक्स",
            "आनिक्स",
            "अनेक्स",
            "ऑन एक्स",
            "हे जार्विस",
            "जार्विस",
            "जरविस",
            "जर्विस",
        ).filter { it.isNotBlank() }
        for (phrase in candidates) {
            if (lower.startsWith(phrase)) {
                return raw.substring(phrase.length.coerceAtMost(raw.length)).trim(' ', ',', '.', '!', '?')
            }
        }
        return null
    }

    companion object {
        private const val TAG = "OnyxWakeWord"
        private const val SAMPLE_RATE_HZ = 16000.0f
        private const val WAKE_DEBOUNCE_MS = 2_500L

        const val ENGINE_VOSK_ACTIVE = "Vosk Offline (No Beep)"
        const val ENGINE_VOSK_EN_IN_ACTIVE = "Vosk IN Offline (No Beep)"
        const val ENGINE_VOSK_HI_ACTIVE = "Vosk HI Offline (No Beep)"
        const val ENGINE_VOSK_EN_ACTIVE = "Vosk EN Offline (No Beep)"
        const val ENGINE_VOSK_READY = "Vosk Ready (No Beep)"
        const val ENGINE_VOSK_LOADING = "Loading Vosk…"
        const val ENGINE_ANDROID_FALLBACK = "Android Fallback (May Beep)"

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
            "सो जाओ",
            "बंद हो जाओ",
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

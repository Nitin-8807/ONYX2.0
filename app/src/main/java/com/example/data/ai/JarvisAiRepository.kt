package com.example.data.ai

import android.content.Context
import android.util.Log
import com.example.core.engine.OnyxIntentEngine
import com.example.core.engine.OnyxSystemAction
import com.example.core.engine.OnyxTelemetry
import com.example.core.engine.SafetyFloorAndTaintGuard
import com.example.core.engine.SafetySeverity
import com.example.core.model.CompanionPersona
import com.example.core.model.OnyxReasoningStep
import com.example.core.security.SecureKeyStore
import com.example.core.security.ensureFirebaseInitialized
import com.example.core.security.getFirebaseInitDiagnostic
import com.example.data.local.CloudAiMode
import com.example.data.local.LearnedMemoryEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

private const val TAG = "OnyxAiRepo"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val CUSTOM_GEMINI_HOST = "generativelanguage.googleapis.com"

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class JarvisStreamChunk(
    val intentTag: String,
    val accumulatedSpeech: String,
    val accumulatedDsl: String,
    val safetySeverity: SafetySeverity,
    val confirmationToken: String?,
    val systemAction: OnyxSystemAction?,
    val reasoningTrace: List<OnyxReasoningStep>,
    val taughtFact: Pair<String, String>?,
    val isComplete: Boolean,
    val isSampleCloudNotice: Boolean = false,
)

/**
 * Single AI boundary for Onyx.
 *
 * 1) Runs the compact offline Local Brain & hardware/safety engine first (zero RAM bloat, instant).
 * 2) Routes open-ended prompts to either:
 *    - [CloudAiMode.FIREBASE_AI_LOGIC] (keyless via Firebase App Check, default),
 *    - [CloudAiMode.CUSTOM_API_KEY] (user's own Gemini API key stored encrypted on device), or
 *    - [CloudAiMode.OFFLINE_ONLY] (strictly local 1–2 GB RAM engine).
 */
interface JarvisAiRepository {
    val isLiveAiEnabled: Boolean
    val statusBannerText: String

    fun streamCompanionResponse(
        prompt: String,
        companion: CompanionPersona,
        telemetry: OnyxTelemetry,
        learnedMemories: List<LearnedMemoryEntity>,
        cloudAiMode: CloudAiMode,
    ): Flow<JarvisStreamChunk>
}

class HybridOnyxAiRepository(
    private val secureKeyStore: SecureKeyStore,
    private val appContext: Context? = null,
) : JarvisAiRepository {

    override val isLiveAiEnabled: Boolean = true

    override val statusBannerText: String =
        "Hybrid AI • Local Brain + Gemini (Firebase AI Logic / Custom Key)"

    private val onyxSystemInstruction by lazy {
        content {
            text(
                "You are Onyx, a sharp, concise, helpful Android voice assistant. " +
                    "Reply clearly in the same language the user uses (English, Hindi, or Hinglish). " +
                    "Keep replies practical and under 4 short sentences unless the user asks for detail. " +
                    "Never claim you executed sensitive device actions without user confirmation."
            )
        }
    }

    private val primaryFirebaseModel: GenerativeModel by lazy {
        // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW keeps latency low safely.
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = onyxSystemInstruction,
        )
    }

    private val fallbackFirebaseModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = onyxSystemInstruction,
        )
    }

    override fun streamCompanionResponse(
        prompt: String,
        companion: CompanionPersona,
        telemetry: OnyxTelemetry,
        learnedMemories: List<LearnedMemoryEntity>,
        cloudAiMode: CloudAiMode,
    ): Flow<JarvisStreamChunk> = flow {
        val decision = OnyxIntentEngine.analyze(prompt, companion, telemetry, learnedMemories)

        // Open-ended prompt that local commands & taught facts didn't resolve -> route to selected Cloud Gemini provider
        if (decision.isSampleCloudFallback && cloudAiMode != CloudAiMode.OFFLINE_ONLY) {
            val cloudPrompt = buildContextPrompt(decision.safetyReport.sanitizedText, learnedMemories)
            when (cloudAiMode) {
                CloudAiMode.FIREBASE_AI_LOGIC -> {
                    streamFromFirebaseAiLogic(
                        prompt = cloudPrompt,
                        baseTrace = decision.reasoningTrace,
                        safetySeverity = decision.safetyReport.overallSeverity,
                        confirmationToken = decision.safetyReport.confirmationToken,
                    )
                }

                CloudAiMode.CUSTOM_API_KEY -> {
                    streamFromCustomApiKey(
                        prompt = cloudPrompt,
                        baseTrace = decision.reasoningTrace,
                        safetySeverity = decision.safetyReport.overallSeverity,
                        confirmationToken = decision.safetyReport.confirmationToken,
                    )
                }

                CloudAiMode.OFFLINE_ONLY -> Unit
            }
            return@flow
        }

        // Fast offline path (hardware controls, math, telemetry, teachable memories, safety block, or OFFLINE_ONLY)
        val speechTokens = decision.speechText.split(" ")
        val speechBuilder = StringBuilder()
        val dslBuilder = StringBuilder()

        for (token in speechTokens) {
            if (speechBuilder.isNotEmpty()) speechBuilder.append(' ')
            speechBuilder.append(token)
            emit(
                JarvisStreamChunk(
                    intentTag = decision.intentTag,
                    accumulatedSpeech = speechBuilder.toString(),
                    accumulatedDsl = dslBuilder.toString(),
                    safetySeverity = decision.safetyReport.overallSeverity,
                    confirmationToken = decision.safetyReport.confirmationToken,
                    systemAction = decision.systemAction,
                    reasoningTrace = decision.reasoningTrace,
                    taughtFact = decision.taughtFact,
                    isComplete = false,
                    isSampleCloudNotice = decision.isSampleCloudFallback,
                )
            )
            delay(18L)
        }

        for (line in decision.dslLines) {
            if (dslBuilder.isNotEmpty()) dslBuilder.append('\n')
            dslBuilder.append(line)
            emit(
                JarvisStreamChunk(
                    intentTag = decision.intentTag,
                    accumulatedSpeech = speechBuilder.toString(),
                    accumulatedDsl = dslBuilder.toString(),
                    safetySeverity = decision.safetyReport.overallSeverity,
                    confirmationToken = decision.safetyReport.confirmationToken,
                    systemAction = decision.systemAction,
                    reasoningTrace = decision.reasoningTrace,
                    taughtFact = decision.taughtFact,
                    isComplete = false,
                    isSampleCloudNotice = decision.isSampleCloudFallback,
                )
            )
            delay(65L)
        }

        emit(
            JarvisStreamChunk(
                intentTag = decision.intentTag,
                accumulatedSpeech = speechBuilder.toString(),
                accumulatedDsl = dslBuilder.toString(),
                safetySeverity = decision.safetyReport.overallSeverity,
                confirmationToken = decision.safetyReport.confirmationToken,
                systemAction = decision.systemAction,
                reasoningTrace = decision.reasoningTrace,
                taughtFact = decision.taughtFact,
                isComplete = true,
                isSampleCloudNotice = decision.isSampleCloudFallback,
            )
        )
    }

    private suspend fun FlowCollector<JarvisStreamChunk>.streamFromFirebaseAiLogic(
        prompt: String,
        baseTrace: List<OnyxReasoningStep>,
        safetySeverity: SafetySeverity,
        confirmationToken: String?,
    ) {
        val tStart = System.nanoTime()
        val firebaseReady = appContext == null || ensureFirebaseInitialized(appContext)
        if (!firebaseReady) {
            if (secureKeyStore.hasGeminiApiKey()) {
                streamFromCustomApiKey(
                    prompt = prompt,
                    baseTrace = baseTrace + OnyxReasoningStep("Cloud", "Firebase unavailable • Custom Key fallback", 1),
                    safetySeverity = safetySeverity,
                    confirmationToken = confirmationToken,
                )
            } else {
                val diag = appContext?.let { getFirebaseInitDiagnostic(it) } ?: "unknown"
                emitErrorChunk(
                    intentTag = "FIREBASE_NOT_INIT",
                    message = "Cloud AI (Firebase) not initialized: $diag Reopen Onyx or add a Gemini API key in Settings → AI Brain.",
                    baseTrace = baseTrace,
                    safetySeverity = safetySeverity,
                    confirmationToken = confirmationToken,
                )
            }
            return
        }
        val thinkingTrace = baseTrace + OnyxReasoningStep("Cloud", "Firebase AI Logic ($PRIMARY_MODEL)", 1)
        emit(
            JarvisStreamChunk(
                intentTag = "GEMINI_FIREBASE",
                accumulatedSpeech = "",
                accumulatedDsl = "SAY Connecting to Firebase AI Logic",
                safetySeverity = safetySeverity,
                confirmationToken = confirmationToken,
                systemAction = null,
                reasoningTrace = thinkingTrace,
                taughtFact = null,
                isComplete = false,
            )
        )

        var usedModel = PRIMARY_MODEL
        val fullText = StringBuilder()
        try {
            val firebaseStream = channelFlow<Pair<String, String>> {
                var activeModel = PRIMARY_MODEL
                val resultText = runFirebaseWithFallback(
                    onModelSwitch = { newModel ->
                        activeModel = newModel
                    },
                ) { model ->
                    val acc = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            acc.append(delta)
                            send(activeModel to acc.toString())
                        }
                    }
                    acc.toString()
                }
                if (resultText.isNotBlank()) {
                    send(activeModel to resultText)
                }
            }

            firebaseStream.collect { (modelName, accumulated) ->
                usedModel = modelName
                fullText.setLength(0)
                fullText.append(accumulated)
                emit(
                    JarvisStreamChunk(
                        intentTag = "GEMINI_FIREBASE",
                        accumulatedSpeech = accumulated,
                        accumulatedDsl = "SAY Streaming from $usedModel",
                        safetySeverity = safetySeverity,
                        confirmationToken = confirmationToken,
                        systemAction = null,
                        reasoningTrace = baseTrace + OnyxReasoningStep(
                            "Cloud",
                            "Firebase AI • $usedModel",
                            elapsedMs(tStart),
                        ),
                        taughtFact = null,
                        isComplete = false,
                    )
                )
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Firebase AI Logic timed out after fallback attempt", e)
            emitErrorChunk(
                intentTag = "CLOUD_TIMEOUT",
                message = "Firebase AI timed out. Check your internet connection and try again.",
                baseTrace = baseTrace,
                safetySeverity = safetySeverity,
                confirmationToken = confirmationToken,
            )
            return
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI Logic request failed", e)
            val errMsg = formatCloudError(e.localizedMessage, isCustomKey = false)
            emitErrorChunk(
                intentTag = "CLOUD_ERROR",
                message = errMsg,
                baseTrace = baseTrace,
                safetySeverity = safetySeverity,
                confirmationToken = confirmationToken,
            )
            return
        }

        val finalReply = fullText.toString()
        if (finalReply.isBlank()) {
            emitErrorChunk(
                intentTag = "CLOUD_ERROR",
                message = "Gemini returned an empty response. Please try rephrasing your question.",
                baseTrace = baseTrace,
                safetySeverity = safetySeverity,
                confirmationToken = confirmationToken,
            )
            return
        }

        emit(
            JarvisStreamChunk(
                intentTag = "GEMINI_FIREBASE",
                accumulatedSpeech = finalReply,
                accumulatedDsl = "SAY Reply from Firebase AI ($usedModel)\nDONE",
                safetySeverity = safetySeverity,
                confirmationToken = confirmationToken,
                systemAction = null,
                reasoningTrace = baseTrace + OnyxReasoningStep(
                    "Cloud",
                    "Firebase AI • $usedModel",
                    elapsedMs(tStart),
                ),
                taughtFact = null,
                isComplete = true,
            )
        )
    }

    private suspend fun <T> runFirebaseWithFallback(
        onModelSwitch: (String) -> Unit,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryFirebaseModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Firebase model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFirebaseFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary Firebase model hit transient error; falling back", e)
        }
        onModelSwitch(FALLBACK_MODEL)
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackFirebaseModel) }
    }

    private fun isTransientFirebaseFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun FlowCollector<JarvisStreamChunk>.streamFromCustomApiKey(
        prompt: String,
        baseTrace: List<OnyxReasoningStep>,
        safetySeverity: SafetySeverity,
        confirmationToken: String?,
    ) {
        val apiKey = secureKeyStore.getGeminiApiKey()
        if (apiKey.isNullOrBlank()) {
            emitErrorChunk(
                intentTag = "API_KEY_MISSING",
                message = "No custom Gemini API key is saved yet. Add your key in Settings → Cloud Gemini, or switch to Firebase AI (no key needed).",
                baseTrace = baseTrace,
                safetySeverity = safetySeverity,
                confirmationToken = confirmationToken,
            )
            return
        }

        val tStart = System.nanoTime()
        emit(
            JarvisStreamChunk(
                intentTag = "GEMINI_CUSTOM_KEY",
                accumulatedSpeech = "",
                accumulatedDsl = "SAY Connecting with Custom API Key",
                safetySeverity = safetySeverity,
                confirmationToken = confirmationToken,
                systemAction = null,
                reasoningTrace = baseTrace + OnyxReasoningStep("Cloud", "Custom Key ($PRIMARY_MODEL)", 1),
                taughtFact = null,
                isComplete = false,
            )
        )

        var usedModel = PRIMARY_MODEL
        val streamFlow = flow {
            val acc = StringBuilder()
            val primaryResult = streamHttpsGemini(
                apiKey = apiKey,
                modelName = PRIMARY_MODEL,
                thinkingLevel = "LOW",
                timeoutMs = PRIMARY_TIMEOUT_MS.toInt(),
                prompt = prompt,
                onDelta = { delta ->
                    acc.append(delta)
                    emit(usedModel to acc.toString())
                },
            )
            if (primaryResult.isFailure) {
                val err = primaryResult.exceptionOrNull()
                if (err is TransientHttpException) {
                    currentCoroutineContext().ensureActive()
                    usedModel = FALLBACK_MODEL
                    acc.setLength(0)
                    val fallbackResult = streamHttpsGemini(
                        apiKey = apiKey,
                        modelName = FALLBACK_MODEL,
                        thinkingLevel = "MINIMAL",
                        timeoutMs = FALLBACK_TIMEOUT_MS.toInt(),
                        prompt = prompt,
                        onDelta = { delta ->
                            acc.append(delta)
                            emit(usedModel to acc.toString())
                        },
                    )
                    fallbackResult.getOrThrow()
                } else if (err != null) {
                    throw err
                }
            }
        }.flowOn(Dispatchers.IO)

        var latestText = ""
        try {
            streamFlow.collect { (model, text) ->
                usedModel = model
                latestText = text
                emit(
                    JarvisStreamChunk(
                        intentTag = "GEMINI_CUSTOM_KEY",
                        accumulatedSpeech = text,
                        accumulatedDsl = "SAY Streaming from $model",
                        safetySeverity = safetySeverity,
                        confirmationToken = confirmationToken,
                        systemAction = null,
                        reasoningTrace = baseTrace + OnyxReasoningStep(
                            "Cloud",
                            "Custom Key • $model",
                            elapsedMs(tStart),
                        ),
                        taughtFact = null,
                        isComplete = false,
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Custom API key request failed", e)
            emitErrorChunk(
                intentTag = "CLOUD_ERROR",
                message = formatCloudError(e.localizedMessage, isCustomKey = true),
                baseTrace = baseTrace,
                safetySeverity = safetySeverity,
                confirmationToken = confirmationToken,
            )
            return
        }

        if (latestText.isBlank()) {
            emitErrorChunk(
                intentTag = "CLOUD_ERROR",
                message = "Gemini returned an empty response. Check your API key quota and try again.",
                baseTrace = baseTrace,
                safetySeverity = safetySeverity,
                confirmationToken = confirmationToken,
            )
            return
        }

        emit(
            JarvisStreamChunk(
                intentTag = "GEMINI_CUSTOM_KEY",
                accumulatedSpeech = latestText,
                accumulatedDsl = "SAY Reply from Custom Key ($usedModel)\nDONE",
                safetySeverity = safetySeverity,
                confirmationToken = confirmationToken,
                systemAction = null,
                reasoningTrace = baseTrace + OnyxReasoningStep(
                    "Cloud",
                    "Custom Key • $usedModel",
                    elapsedMs(tStart),
                ),
                taughtFact = null,
                isComplete = true,
            )
        )
    }

    private suspend fun streamHttpsGemini(
        apiKey: String,
        modelName: String,
        thinkingLevel: String,
        timeoutMs: Int,
        prompt: String,
        onDelta: suspend (String) -> Unit,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val endpoint = URL("https://$CUSTOM_GEMINI_HOST/v1beta/models/$modelName:streamGenerateContent?alt=sse")
            conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10_000
                readTimeout = timeoutMs
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "text/event-stream")
                // Always send key via HTTP header rather than URL query string.
                setRequestProperty("x-goog-api-key", apiKey)
            }

            val payload = JSONObject().apply {
                put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(
                            JSONObject().put(
                                "text",
                                "You are Onyx, a sharp, concise Android voice assistant. " +
                                    "Reply in the user's language (English, Hindi, or Hinglish) in under 4 short sentences unless asked for detail."
                            )
                        )
                    )
                )
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().put(
                        "thinkingConfig",
                        JSONObject().put("thinkingLevel", thinkingLevel)
                    )
                )
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val errSummary = extractGoogleErrorMessage(errBody) ?: "HTTP $code"
                return@withContext if (code == 429 || code == 503 || code == 504) {
                    Result.failure(TransientHttpException(errSummary))
                } else {
                    Result.failure(IllegalStateException("HTTP $code: $errSummary"))
                }
            }

            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val jsonStr = line.removePrefix("data:").trim()
                    if (jsonStr.isEmpty() || jsonStr == "[DONE]") continue
                    val delta = extractSseTextDelta(jsonStr)
                    if (!delta.isNullOrEmpty()) {
                        onDelta(delta)
                    }
                }
            }
            Result.success(Unit)
        } catch (e: SocketTimeoutException) {
            Result.failure(TransientHttpException("Request timed out."))
        } catch (e: UnknownHostException) {
            Result.failure(IllegalStateException("No internet connection."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun extractSseTextDelta(jsonStr: String): String? = runCatching {
        val root = JSONObject(jsonStr)
        val candidates = root.optJSONArray("candidates") ?: return null
        if (candidates.length() == 0) return null
        val content = candidates.getJSONObject(0).optJSONObject("content") ?: return null
        val parts = content.optJSONArray("parts") ?: return null
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.getJSONObject(i)
            if (part.optBoolean("thought", false)) continue
            val text = part.optString("text", "")
            if (text.isNotEmpty()) sb.append(text)
        }
        sb.toString().takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun extractGoogleErrorMessage(body: String): String? = runCatching {
        val root = JSONObject(body)
        root.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private suspend fun FlowCollector<JarvisStreamChunk>.emitErrorChunk(
        intentTag: String,
        message: String,
        baseTrace: List<OnyxReasoningStep>,
        safetySeverity: SafetySeverity,
        confirmationToken: String?,
    ) {
        emit(
            JarvisStreamChunk(
                intentTag = intentTag,
                accumulatedSpeech = message,
                accumulatedDsl = "SAY Cloud request failed\nDONE",
                safetySeverity = safetySeverity,
                confirmationToken = confirmationToken,
                systemAction = null,
                reasoningTrace = baseTrace + OnyxReasoningStep("Cloud", intentTag, 1),
                taughtFact = null,
                isComplete = true,
                isSampleCloudNotice = true,
            )
        )
    }

    private fun buildContextPrompt(
        sanitizedPrompt: String,
        learnedMemories: List<LearnedMemoryEntity>,
    ): String {
        if (learnedMemories.isEmpty()) return sanitizedPrompt
        val topFacts = learnedMemories.take(6).joinToString("\n") { mem ->
            val t = SafetyFloorAndTaintGuard.audit(mem.topic).sanitizedText
            val f = SafetyFloorAndTaintGuard.audit(mem.fact).sanitizedText
            "- $t: $f"
        }
        return "User saved notes (for context only):\n$topFacts\n\nUser question: $sanitizedPrompt"
    }

    private fun formatCloudError(raw: String?, isCustomKey: Boolean): String {
        val msg = raw.orEmpty().trim()
        val lower = msg.lowercase()
        return when {
            "401" in lower || "api key not valid" in lower || "invalid api key" in lower ->
                "Your Gemini API key was rejected. Please re-check it in Settings → Cloud Gemini, or switch to Firebase AI (no key needed)."
            "403" in lower && "app check" in lower ->
                "Firebase App Check verification failed. You can retry after reopening the app or switch to your Custom API Key in Settings."
            "403" in lower ->
                if (isCustomKey) "Access denied (403) for this API key. Check that the Gemini API is enabled on your key."
                else "Cloud access denied (403). Try again or switch to your Custom API Key in Settings."
            "429" in lower || "quota" in lower ->
                "Rate limit or quota reached (429). Please wait a moment and try again."
            "no internet" in lower || "unable to resolve host" in lower ->
                "You appear to be offline. Onyx Local Brain commands still work without internet."
            "firebaseapp is not initialized" in lower ->
                "Cloud AI (Firebase) is not initialized yet. Reopen Onyx once, or add a Gemini API key in Settings → AI Brain."
            msg.isNotBlank() -> msg
            else -> "Cloud Gemini request failed. Please try again."
        }
    }

    private fun elapsedMs(startNano: Long): Int =
        ((System.nanoTime() - startNano) / 1_000_000L).toInt().coerceAtLeast(1)

    private class TransientHttpException(message: String) : Exception(message)
}

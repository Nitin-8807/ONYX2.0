package com.example.core.engine

import com.example.data.local.LearnedMemoryEntity
import kotlin.math.ln

enum class BrainRamProfile(val label: String, val budgetLabel: String, val maxContextTurns: Int) {
    AUTO("Auto", "Adaptive RAM", 6),
    ULTRA_LITE_1_2GB("1–2 GB Lite", "< 4 MB Heap", 4),
    BALANCED("Balanced", "< 12 MB Heap", 10),
}

data class BrainMemoryStats(
    val activeProfile: BrainRamProfile,
    val effectiveModeLabel: String,
    val appHeapUsedMb: Float,
    val appHeapMaxMb: Float,
    val knowledgeEntries: Int,
    val learnedFactsCount: Int,
    val contextWindowTurns: Int,
)

data class LocalBrainReply(
    val answer: String,
    val topicTag: String,
    val confidencePercent: Int,
    val taughtFact: Pair<String, String>? = null,
)

private data class OfflineKnowledgeItem(
    val topic: String,
    val keywords: List<String>,
    val answer: String,
)

/**
 * Ultra-lightweight offline Local Brain built for 1–2 GB RAM Android devices.
 * Uses zero heavyweight model weights — pure token-weighted retrieval, fuzzy
 * cross-script matching, and user-teachable persistent facts (< 4 MB heap).
 */
object OnyxLocalBrain {

    private val knowledgeBase: List<OfflineKnowledgeItem> = listOf(
        OfflineKnowledgeItem(
            topic = "Identity",
            keywords = listOf("who are you", "what is your name", "tum kaun ho", "mera naam", "onyx", "introduce yourself"),
            answer = "I'm Onyx, your offline-first Android companion. My compact local brain runs right on your device using minimal memory (< 4 MB heap) for 1–2 GB RAM phones—no internet or cloud key required.",
        ),
        OfflineKnowledgeItem(
            topic = "Greeting",
            keywords = listOf("hello", "hi", "hey", "namaste", "kaise ho", "how are you", "good morning", "good evening", "good night", "salam"),
            answer = "Hello! Onyx local brain is online and running smoothly. Ask me about device telemetry, math, unit conversions, quick facts, or tell me 'remember ...' to save a personal note.",
        ),
        OfflineKnowledgeItem(
            topic = "RAM Optimization",
            keywords = listOf("ram", "slow", "lag", "hang", "1gb", "2gb", "low memory", "speed up", "optimize phone", "fast"),
            answer = "To keep a 1–2 GB RAM phone fast: switch Onyx to '1–2 GB Lite' in Settings, close unused background apps, keep at least 15% storage free, disable heavy live wallpapers, and turn on Data/Battery Saver.",
        ),
        OfflineKnowledgeItem(
            topic = "Battery Saving",
            keywords = listOf("save battery", "battery drain", "battery tips", "charge fast", "overheating", "garam"),
            answer = "Battery tips: lower screen brightness or use dark mode, turn off Wi-Fi/Bluetooth/GPS when idle, enable Battery Saver below 20%, and avoid charging while gaming to reduce heat.",
        ),
        OfflineKnowledgeItem(
            topic = "Kotlin & Android",
            keywords = listOf("kotlin", "jetpack compose", "android", "viewmodel", "coroutine", "room database", "app development"),
            answer = "Modern Android uses Kotlin + Jetpack Compose for UI, ViewModel with StateFlow for lifecycle-safe state, Coroutines for non-blocking work, and Room for fast local SQLite storage.",
        ),
        OfflineKnowledgeItem(
            topic = "Python & Coding",
            keywords = listOf("python", "git", "algorithm", "coding", "programming", "bug", "debug"),
            answer = "Quick dev tip: isolate bugs with small reproducible inputs, check boundary conditions first, commit working checkpoints in Git, and keep functions short with one clear responsibility.",
        ),
        OfflineKnowledgeItem(
            topic = "Productivity & Focus",
            keywords = listOf("focus", "study", "pomodoro", "productivity", "time management", "padhai", "plan"),
            answer = "Try a 25-minute focus sprint followed by a 5-minute break (say 'set timer 25 minutes' to launch it). Pick just 1–3 priority outcomes for today and silence non-urgent alerts.",
        ),
        OfflineKnowledgeItem(
            topic = "Health & Hydration",
            keywords = listOf("water", "hydration", "sleep", "tired", "stress", "health", "break", "eyes"),
            answer = "Quick reset: drink a glass of water, follow the 20-20-20 eye rule (look 20 ft away for 20s every 20 min), stretch your shoulders, and aim for 7–8 hours of steady sleep.",
        ),
        OfflineKnowledgeItem(
            topic = "Space & Science",
            keywords = listOf("speed of light", "gravity", "earth", "sun", "moon", "mars", "universe", "science", "atom"),
            answer = "Science quick facts: light travels at ~299,792 km/s, Earth's gravity is 9.81 m/s², sunlight takes ~8 minutes 20 seconds to reach Earth, and the Moon orbits Earth roughly every 27.3 days.",
        ),
        OfflineKnowledgeItem(
            topic = "Writing Helper",
            keywords = listOf("leave application", "email draft", "write message", "sick leave", "chhutti", "application"),
            answer = "Quick leave note: 'Hello, I am unwell today and need to take a rest day. I will catch up on pending work as soon as I return. Thank you for understanding.'",
        ),
        OfflineKnowledgeItem(
            topic = "Offline Capabilities",
            keywords = listOf("what can you do", "help", "commands", "features", "kya kar sakte ho", "capabilities"),
            answer = "Offline I can: check battery/RAM/storage/network, toggle torch, open Wi-Fi/Bluetooth/Display/Camera, set timers/alarms, solve math (e.g. 25*14), convert units (100 km to miles), match Devanagari/Hinglish text, audit safety, and remember facts you teach me!",
        ),
        OfflineKnowledgeItem(
            topic = "Thanks",
            keywords = listOf("thank you", "thanks", "shukriya", "dhanyavad", "nice", "good job", "great"),
            answer = "Happy to help! Anytime you need a quick calculation, device control, or saved note, just ask Onyx.",
        ),
        OfflineKnowledgeItem(
            topic = "Privacy & Security",
            keywords = listOf("privacy", "secure", "safe", "backup", "otp", "password", "data"),
            answer = "Your data stays on-device: backups and cleartext traffic are disabled, OTPs/PINs/emails/phone numbers/cards are masked before saving to logs, and outbound messages always require your approval.",
        ),
        OfflineKnowledgeItem(
            topic = "Low RAM Brain",
            keywords = listOf("local brain", "offline brain", "offline ai", "model", "teach", "remember how"),
            answer = "This local brain uses compact token matching + your saved Room memories so it stays fast even on 1–2 GB RAM devices. Teach me anytime by typing: 'Remember that <fact>'.",
        ),
    )

    private val stopWords = setOf(
        "the", "is", "a", "an", "to", "of", "in", "on", "for", "and", "or",
        "me", "my", "please", "can", "you", "tell", "about", "what", "how",
        "hai", "ko", "ki", "ka", "ke", "mein", "se", "batao", "karo",
    )

    fun memoryStats(
        requestedProfile: BrainRamProfile,
        telemetry: OnyxTelemetry,
        learnedCount: Int,
    ): BrainMemoryStats {
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024f * 1024f)
        val maxMb = rt.maxMemory() / (1024f * 1024f)
        val isLowRamDevice = telemetry.ramTotalGb in 0.1..2.5
        val effective = when (requestedProfile) {
            BrainRamProfile.AUTO -> if (isLowRamDevice) BrainRamProfile.ULTRA_LITE_1_2GB else BrainRamProfile.BALANCED
            else -> requestedProfile
        }
        return BrainMemoryStats(
            activeProfile = requestedProfile,
            effectiveModeLabel = if (effective == BrainRamProfile.ULTRA_LITE_1_2GB) "Ultra-Lite (1–2 GB RAM)" else "Balanced",
            appHeapUsedMb = usedMb.coerceAtLeast(0.1f),
            appHeapMaxMb = maxMb.coerceAtLeast(1f),
            knowledgeEntries = knowledgeBase.size,
            learnedFactsCount = learnedCount,
            contextWindowTurns = effective.maxContextTurns,
        )
    }

    fun compactHeap() {
        System.gc()
    }

    fun parseTeachCommand(rawInput: String): Pair<String, String>? {
        val trimmed = rawInput.trim()
        val patterns = listOf(
            Regex("^(?:remember that|remember|note that|save fact|learn that|yaad rakho ki|yaad rakho|yaad rakhna)\\s+(.+)", RegexOption.IGNORE_CASE),
        )
        for (regex in patterns) {
            val match = regex.find(trimmed) ?: continue
            val body = match.groupValues[1].trim()
            if (body.length < 3) continue
            // Try splitting "key is value" or "key = value"
            val kvMatch = Regex("^(.{2,40}?)\\s+(?:is|=|hai|:)\\s+(.+)$", RegexOption.IGNORE_CASE).find(body)
            return if (kvMatch != null) {
                kvMatch.groupValues[1].trim() to kvMatch.groupValues[2].trim()
            } else {
                val words = body.split(" ").take(3).joinToString(" ")
                words to body
            }
        }
        return null
    }

    fun query(
        prompt: String,
        learnedMemories: List<LearnedMemoryEntity>,
    ): LocalBrainReply? {
        // 1. Check if user is teaching a new local fact
        parseTeachCommand(prompt)?.let { (topic, fact) ->
            return LocalBrainReply(
                answer = "Saved in Onyx Local Brain under \"$topic\": \"$fact\". I'll recall it offline anytime you ask.",
                topicTag = "MEMORY_SAVED",
                confidencePercent = 100,
                taughtFact = topic to fact,
            )
        }

        val queryTokens = tokenize(prompt)
        val translit = CrossScriptMatcher.transliterateToLatin(prompt).lowercase()

        // 2. Search user-taught persistent memories first (higher priority!)
        var bestMem: LearnedMemoryEntity? = null
        var bestMemScore = 0.0
        for (mem in learnedMemories) {
            val memTokens = tokenize("${mem.topic} ${mem.fact}")
            val score = scoreMatch(queryTokens, translit, memTokens, "${mem.topic} ${mem.fact}".lowercase())
            if (score > bestMemScore) {
                bestMemScore = score
                bestMem = mem
            }
        }
        if (bestMem != null && bestMemScore >= 0.42) {
            val pct = (bestMemScore * 100).toInt().coerceIn(55, 99)
            return LocalBrainReply(
                answer = "From your saved memory (${bestMem.topic}): ${bestMem.fact}",
                topicTag = "LOCAL_MEMORY",
                confidencePercent = pct,
            )
        }

        // 3. Search built-in compact offline knowledge base (word-boundary safe so "lagao" never triggers "lag"!)
        var bestItem: OfflineKnowledgeItem? = null
        var bestScore = 0.0
        for (item in knowledgeBase) {
            val phraseHit = item.keywords.any { kw ->
                if (' ' in kw) {
                    translit.contains(kw)
                } else {
                    Regex("\\b${Regex.escape(kw)}\\b").containsMatchIn(translit)
                }
            }
            val kwTokens = item.keywords.flatMap { tokenize(it) }.toSet()
            val tokenScore = scoreMatch(queryTokens, translit, kwTokens, item.keywords.joinToString(" "))
            val total = if (phraseHit) maxOf(tokenScore, 0.86) else tokenScore
            if (total > bestScore) {
                bestScore = total
                bestItem = item
            }
        }

        if (bestItem != null && bestScore >= 0.45) {
            val pct = (bestScore * 100).toInt().coerceIn(50, 98)
            return LocalBrainReply(
                answer = bestItem.answer,
                topicTag = bestItem.topic.uppercase().replace(' ', '_'),
                confidencePercent = pct,
            )
        }

        return null
    }

    private fun tokenize(text: String): Set<String> {
        val latin = CrossScriptMatcher.transliterateToLatin(text).lowercase()
        return latin.split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 2 && it !in stopWords }
            .toSet()
    }

    private fun scoreMatch(
        queryTokens: Set<String>,
        queryText: String,
        targetTokens: Set<String>,
        targetText: String,
    ): Double {
        if (queryTokens.isEmpty() || targetTokens.isEmpty()) return 0.0
        var hits = 0.0
        for (qt in queryTokens) {
            if (qt in targetTokens) {
                hits += 1.0
            } else if (targetTokens.any { tt -> tt.length >= 4 && (tt.startsWith(qt) || qt.startsWith(tt)) }) {
                hits += 0.65
            }
        }
        val norm = ln(1.0 + targetTokens.size.toDouble()).coerceAtLeast(1.0)
        val recall = hits / queryTokens.size.toDouble()
        val density = hits / (norm * 1.4)
        val substringBonus = if (queryText.length >= 4 && targetText.contains(queryText)) 0.35 else 0.0
        return (recall * 0.68 + density * 0.32 + substringBonus).coerceIn(0.0, 1.0)
    }
}

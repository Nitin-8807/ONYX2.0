package com.example.core.engine

import com.example.core.model.ScreenElement
import kotlin.math.max
import kotlin.math.min

data class ScriptMatchResult(
    val element: ScreenElement,
    val score: Int,
    val querySkeleton: String,
    val candidateSkeleton: String,
    val transliteratedQuery: String,
    val matchReason: String,
)

/**
 * On-device cross-script matcher for Onyx:
 * Transliterates Devanagari/Hinglish into Latin and compares consonant skeletons
 * resilient to schwa-deletion (e.g. "सेटिंग्स" -> "stngs" matches "Settings" -> "stngs").
 */
object CrossScriptMatcher {

    private val devanagariConsonants = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "f", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v",
        'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
        'ळ' to "l", 'क़' to "k", 'ख़' to "kh", 'ग़' to "g", 'ज़' to "z",
        'ड़' to "d", 'ढ़' to "dh", 'फ़' to "f",
    )

    private val devanagariVowels = mapOf(
        'अ' to "a", 'आ' to "a", 'इ' to "i", 'ई' to "i", 'उ' to "u", 'ऊ' to "u",
        'ऋ' to "ri", 'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
        'ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "u",
        'ृ' to "ri", 'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au",
        'ं' to "n", 'ँ' to "n", 'ः' to "h", '्' to "",
    )

    private val hinglishAliases = mapOf(
        "kholo" to "open",
        "khol" to "open",
        "chalao" to "open",
        "band" to "close",
        "bhej" to "send",
        "bhejo" to "send",
        "likho" to "type",
        "padho" to "read",
        "awaaz" to "volume",
        "roshni" to "brightness",
        "bijli" to "battery",
        "batori" to "battery",
        "sethings" to "settings",
        "seting" to "settings",
        "sandesh" to "messages",
        "kol" to "call",
    )

    fun transliterateToLatin(input: String): String {
        val sb = StringBuilder()
        val chars = input.trim().take(200).toCharArray()
        for (i in chars.indices) {
            val ch = chars[i]
            val consonant = devanagariConsonants[ch]
            val vowel = devanagariVowels[ch]
            when {
                consonant != null -> {
                    sb.append(consonant)
                    val next = chars.getOrNull(i + 1)
                    if (next != null && next !in devanagariVowels.keys && next != '्' && next != ' ') {
                        sb.append('a')
                    }
                }
                vowel != null -> sb.append(vowel)
                ch == '़' -> Unit
                else -> sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    fun consonantSkeleton(raw: String): String {
        val latin = transliterateToLatin(raw)
        val aliasExpanded = latin.split(" ")
            .joinToString(" ") { hinglishAliases[it] ?: it }
        val normalized = aliasExpanded.lowercase()
            .replace("ph", "f")
            .replace("bh", "b")
            .replace("dh", "d")
            .replace("gh", "g")
            .replace("kh", "k")
            .replace("th", "t")
            .replace("chh", "c")
            .replace("ch", "c")
            .replace("sh", "s")
            .replace("w", "v")
            .replace("z", "j")
            .replace("q", "k")
            .replace(Regex("[aeiouy\\s\\d\\p{Punct}]"), "")
        val dedup = StringBuilder()
        for (ch in normalized) {
            if (dedup.isEmpty() || dedup.last() != ch) {
                dedup.append(ch)
            }
        }
        return dedup.toString()
    }

    fun match(query: String, candidates: List<ScreenElement>): List<ScriptMatchResult> {
        val cleanQuery = query.trim().take(120)
        if (cleanQuery.isEmpty()) return emptyList()

        val transliterated = transliterateToLatin(cleanQuery)
        val expanded = transliterated.split(" ")
            .joinToString(" ") { hinglishAliases[it] ?: it }
        val qSkeleton = consonantSkeleton(cleanQuery)

        return candidates.map { element ->
            val labelLatin = element.label.lowercase()
            val cSkeleton = consonantSkeleton(element.label)

            val exactHit = labelLatin == expanded || labelLatin == transliterated
            val containsHit = labelLatin.contains(expanded) || expanded.contains(labelLatin) ||
                element.subtitle.lowercase().contains(expanded)
            val skelExact = qSkeleton.isNotEmpty() && qSkeleton == cSkeleton
            val skelContains = qSkeleton.length >= 2 &&
                (cSkeleton.contains(qSkeleton) || qSkeleton.contains(cSkeleton))

            val skelSim = similarityPercent(qSkeleton, cSkeleton)
            val textSim = similarityPercent(expanded, labelLatin)

            val (score, reason) = when {
                exactHit -> 100 to "Exact Latin/transliterated match"
                skelExact -> 96 to "Exact consonant skeleton ($qSkeleton)"
                containsHit -> max(88, textSim) to "Phrase/alias overlap"
                skelContains -> max(80, skelSim) to "Skeleton substring ($qSkeleton ↔ $cSkeleton)"
                skelSim >= textSim -> skelSim to "Phonetic skeleton distance ($qSkeleton ↔ $cSkeleton)"
                else -> textSim to "Character edit distance"
            }

            ScriptMatchResult(
                element = element,
                score = score.coerceIn(0, 100),
                querySkeleton = qSkeleton.ifEmpty { "—" },
                candidateSkeleton = cSkeleton.ifEmpty { "—" },
                transliteratedQuery = expanded,
                matchReason = reason,
            )
        }.sortedByDescending { it.score }
    }

    private fun similarityPercent(a: String, b: String): Int {
        if (a.isEmpty() && b.isEmpty()) return 100
        if (a.isEmpty() || b.isEmpty()) return 0
        val dist = levenshtein(a, b)
        val maxLen = max(a.length, b.length)
        return (((maxLen - dist).toFloat() / maxLen) * 100f).toInt().coerceIn(0, 100)
    }

    private fun levenshtein(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = min(min(dp[j] + 1, dp[j - 1] + 1), prev + cost)
                prev = temp
            }
        }
        return dp[b.length]
    }

    val sampleScreenElements: List<ScreenElement> = listOf(
        ScreenElement("e1", 1, "Contacts", "Directory & quick dial", "System", 300, 210, 480, 92),
        ScreenElement("e2", 2, "Settings", "System preferences panel", "System", 780, 210, 280, 92),
        ScreenElement("e3", 3, "Battery", "Power & charging status", "Device", 260, 355, 360, 96),
        ScreenElement("e4", 4, "Display", "Brightness & screen mode", "Device", 720, 355, 360, 96),
        ScreenElement("e5", 5, "Messages", "SMS & chat inbox", "App", 260, 505, 360, 96),
        ScreenElement("e6", 6, "Storage", "Internal disk usage", "Device", 720, 505, 360, 96),
        ScreenElement("e7", 7, "Camera", "Photo & video capture", "App", 300, 655, 480, 92),
        ScreenElement("e8", 8, "Send", "Outbound message button", "Action", 805, 655, 210, 92),
        ScreenElement("e9", 9, "OTP Field", "Sensitive code (auto-masked)", "Auth", 320, 815, 420, 92, isSensitive = true),
        ScreenElement("e10", 10, "NFC & Pay", "Tap-to-pay toggle", "System", 760, 815, 300, 92),
    )
}

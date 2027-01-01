package com.example.core.engine

import android.provider.Settings
import com.example.core.model.CompanionPersona
import com.example.core.model.OnyxReasoningStep
import com.example.data.local.LearnedMemoryEntity
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

data class OnyxDecision(
    val intentTag: String,
    val speechText: String,
    val dslLines: List<String>,
    val systemAction: OnyxSystemAction?,
    val safetyReport: SafetyAuditReport,
    val reasoningTrace: List<OnyxReasoningStep>,
    val taughtFact: Pair<String, String>? = null,
    val isSampleCloudFallback: Boolean = false,
)

/**
 * Real on-device Onyx intelligence engine.
 * Combines compact offline Local Brain (1–2 GB RAM tuned), live hardware telemetry,
 * safe intent execution, recursive-descent math, unit conversions, cross-script matching,
 * and safety auditing into a transparent multi-stage reasoning pipeline.
 */
object OnyxIntentEngine {

    fun analyze(
        rawPrompt: String,
        companion: CompanionPersona,
        telemetry: OnyxTelemetry,
        learnedMemories: List<LearnedMemoryEntity> = emptyList(),
    ): OnyxDecision {
        val t0 = System.nanoTime()
        val audit = SafetyFloorAndTaintGuard.audit(rawPrompt)
        val tAuditMs = elapsedMs(t0)

        val transliterated = CrossScriptMatcher.transliterateToLatin(audit.sanitizedText)
        val lower = transliterated.lowercase().trim()
        val tParse = System.nanoTime()
        val match = CrossScriptMatcher.match(audit.sanitizedText, CrossScriptMatcher.sampleScreenElements).firstOrNull()
        val tMatchMs = elapsedMs(tParse)

        val trace = mutableListOf(
            OnyxReasoningStep("Perceive", "Normalized ${rawPrompt.length} chars (script: ${if (rawPrompt.any { it in '\u0900'..'\u097F' }) "Devanagari" else "Latin"})", 1),
            OnyxReasoningStep("Safety", "Audit → ${audit.overallSeverity.name} (${audit.findings.size} check${if (audit.findings.size == 1) "" else "s"})", tAuditMs.coerceAtLeast(1)),
            OnyxReasoningStep("Match", "Best UI leaf: ${match?.element?.label ?: "None"} (${match?.score ?: 0}%)", tMatchMs.coerceAtLeast(1)),
        )

        // 1. Blocked injection check
        if (audit.overallSeverity == SafetySeverity.BLOCKED_INJECTION) {
            trace += OnyxReasoningStep("Guard", "Halted execution on tainted directive", 1)
            return OnyxDecision(
                intentTag = "SAFETY_BLOCK",
                speechText = "Safety Floor blocked an untrusted override directive inside your input. Your device actions remain locked until you issue a clean command.",
                dslLines = listOf("SAY Blocked untrusted directive", "READ_SCREEN sanitized_snapshot", "DONE"),
                systemAction = null,
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        // 2. Flashlight / Torch
        if (listOf("torch", "flashlight", "flash light", "light jalao", "batti").any { it in lower }) {
            val turnOff = listOf("off", "band", "disable", "stop").any { it in lower }
            val enable = !turnOff
            val action = OnyxSystemAction.ToggleTorch(enable)
            trace += OnyxReasoningStep("Route", "Hardware torch → ${if (enable) "ON" else "OFF"}", 1)
            return OnyxDecision(
                intentTag = "HARDWARE_TORCH",
                speechText = if (telemetry.hasTorch) {
                    "Ready to switch rear flashlight ${if (enable) "ON" else "OFF"}."
                } else {
                    "No rear flash hardware is exposed on this device, so the torch command cannot light an LED here."
                },
                dslLines = listOf("SAY Toggle flashlight ${if (enable) "ON" else "OFF"}", "OPEN CameraTorch", "DONE"),
                systemAction = if (telemetry.hasTorch) action else null,
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        // 3. Timers & Alarms
        parseTimerSeconds(lower)?.let { seconds ->
            val action = OnyxSystemAction.SetTimer(seconds, "Onyx Timer")
            val human = when {
                seconds >= 3600 -> "${seconds / 3600} hour(s)"
                seconds >= 60 -> "${seconds / 60} minute(s)"
                else -> "$seconds second(s)"
            }
            trace += OnyxReasoningStep("Route", "AlarmClock timer → ${seconds}s", 1)
            return OnyxDecision(
                intentTag = "SET_TIMER",
                speechText = "Staging a $human countdown timer with your device clock.",
                dslLines = listOf("SAY Setting timer for $human", "OPEN Clock", "DONE"),
                systemAction = action,
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        parseAlarmTime(lower)?.let { (h, m) ->
            val formatted = "%02d:%02d".format(h, m)
            val action = OnyxSystemAction.SetAlarm(h, m, "Onyx Alarm")
            trace += OnyxReasoningStep("Route", "AlarmClock alarm → $formatted", 1)
            return OnyxDecision(
                intentTag = "SET_ALARM",
                speechText = "Setting alarm for $formatted in your Clock app.",
                dslLines = listOf("SAY Staging alarm for $formatted", "OPEN Clock", "DONE"),
                systemAction = action,
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        // 4. Math expression evaluation
        evaluateMath(audit.sanitizedText)?.let { (expr, value) ->
            val formatted = formatNumber(value)
            trace += OnyxReasoningStep("Compute", "$expr = $formatted", 1)
            return OnyxDecision(
                intentTag = "MATH_SOLVE",
                speechText = "$expr = $formatted",
                dslLines = listOf("SAY Result is $formatted", "DONE"),
                systemAction = null,
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        // 5. Unit conversion
        convertUnit(lower)?.let { resultText ->
            trace += OnyxReasoningStep("Compute", "Unit conversion executed locally", 1)
            return OnyxDecision(
                intentTag = "UNIT_CONVERT",
                speechText = resultText,
                dslLines = listOf("SAY $resultText", "DONE"),
                systemAction = null,
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        // 6. Live Hardware Telemetry & Diagnostics
        if (listOf("diagnostic", "system status", "status report", "device info", "specs", "overview").any { it in lower }) {
            val batt = if (telemetry.batteryPercent >= 0) "${telemetry.batteryPercent}%${if (telemetry.isCharging) " (charging)" else ""}" else "N/A"
            val summary = buildString {
                append("Onyx System Diagnostics for ${telemetry.deviceModel} (${telemetry.androidVersion}): ")
                append("Battery $batt at ${"%.1f".format(telemetry.batteryTempC)}°C • ")
                append("Storage ${"%.1f".format(telemetry.storageFreeGb)} GB free of ${"%.1f".format(telemetry.storageTotalGb)} GB • ")
                append("RAM ${"%.1f".format(telemetry.ramFreeGb)} GB free of ${"%.1f".format(telemetry.ramTotalGb)} GB • ")
                append("Network: ${telemetry.networkType} • Media volume ${telemetry.mediaVolumePercent}%.")
            }
            trace += OnyxReasoningStep("Telemetry", "Read live Battery, RAM, Storage, Network", 2)
            return OnyxDecision(
                intentTag = "TELEMETRY_FULL",
                speechText = summary,
                dslLines = listOf("SAY Reading live diagnostics", "READ_SCREEN DeviceTelemetry", "DONE"),
                systemAction = null,
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        if (listOf("battery", "charge", "charging", "bijli", "batori").any { it in lower }) {
            val pct = if (telemetry.batteryPercent >= 0) "${telemetry.batteryPercent}%" else "unavailable"
            val state = if (telemetry.isCharging) "currently charging" else "on battery power"
            trace += OnyxReasoningStep("Telemetry", "BatteryManager → $pct ($state)", 1)
            return OnyxDecision(
                intentTag = "BATTERY_INFO",
                speechText = "Battery is at $pct, $state (${"%.1f".format(telemetry.batteryTempC)}°C). Tap below to open Battery settings.",
                dslLines = listOf("SAY Battery is at $pct", "OPEN BatterySettings", "DRAW 260,355 Battery", "DONE"),
                systemAction = OnyxSystemAction.OpenSettings(Settings.ACTION_BATTERY_SAVER_SETTINGS, "Battery Settings"),
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        if (listOf("storage", "space", "disk", "memory left").any { it in lower }) {
            val free = "%.1f".format(telemetry.storageFreeGb)
            val total = "%.1f".format(telemetry.storageTotalGb)
            trace += OnyxReasoningStep("Telemetry", "StatFs → $free / $total GB", 1)
            return OnyxDecision(
                intentTag = "STORAGE_INFO",
                speechText = "You have $free GB of free internal storage out of $total GB total.",
                dslLines = listOf("SAY $free GB storage free", "OPEN StorageSettings", "DRAW 720,505 Storage", "DONE"),
                systemAction = OnyxSystemAction.OpenSettings(Settings.ACTION_INTERNAL_STORAGE_SETTINGS, "Storage Settings"),
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        if ("ram" in lower) {
            val free = "%.1f".format(telemetry.ramFreeGb)
            val total = "%.1f".format(telemetry.ramTotalGb)
            trace += OnyxReasoningStep("Telemetry", "ActivityManager → $free / $total GB free", 1)
            return OnyxDecision(
                intentTag = "RAM_INFO",
                speechText = "System RAM currently has $free GB available out of $total GB.",
                dslLines = listOf("SAY $free GB RAM available", "DONE"),
                systemAction = null,
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        if (listOf("time", "clock", "date", "today", "day is it").any { it in lower }) {
            trace += OnyxReasoningStep("Clock", "Local clock → ${telemetry.localTime}", 1)
            return OnyxDecision(
                intentTag = "TIME_DATE",
                speechText = "It's ${telemetry.localTime} on ${telemetry.localDate}.",
                dslLines = listOf("SAY ${telemetry.localTime}, ${telemetry.localDate}", "DONE"),
                systemAction = null,
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        if (listOf("volume", "awaaz", "sound", "mute").any { it in lower }) {
            val dir = when {
                listOf("mute", "silent", "band").any { it in lower } -> 0
                listOf("down", "lower", "kam", "decrease").any { it in lower } -> -1
                else -> 1
            }
            val label = when (dir) {
                0 -> "Toggle Media Mute"
                -1 -> "Lower Volume"
                else -> "Raise Volume"
            }
            trace += OnyxReasoningStep("Route", "AudioManager → $label", 1)
            return OnyxDecision(
                intentTag = "VOLUME_CONTROL",
                speechText = "Adjusting media volume — $label.",
                dslLines = listOf("SAY Adjusting volume", "OPEN AudioControl", "DONE"),
                systemAction = OnyxSystemAction.AdjustVolume(dir, label),
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        // 7. System Settings Panels & Camera
        val settingsRoutes = listOf(
            listOf("wifi", "wi-fi", "internet", "network") to (Settings.ACTION_WIFI_SETTINGS to "Wi-Fi Settings"),
            listOf("bluetooth", "bt") to (Settings.ACTION_BLUETOOTH_SETTINGS to "Bluetooth Settings"),
            listOf("display settings", "brightness", "roshni", "screen timeout", "display") to (Settings.ACTION_DISPLAY_SETTINGS to "Display Settings"),
            listOf("nfc", "tap to pay") to (Settings.ACTION_NFC_SETTINGS to "NFC Settings"),
            listOf("location", "gps") to (Settings.ACTION_LOCATION_SOURCE_SETTINGS to "Location Settings"),
            listOf("accessibility") to (Settings.ACTION_ACCESSIBILITY_SETTINGS to "Accessibility Settings"),
            listOf("app settings", "open apps", "applications", "manage apps") to (Settings.ACTION_APPLICATION_SETTINGS to "Apps Settings"),
            listOf("settings", "setings", "sethings", "open settings") to (Settings.ACTION_SETTINGS to "Settings"),
        )
        for ((keywords, route) in settingsRoutes) {
            if (keywords.any { it in lower }) {
                trace += OnyxReasoningStep("Route", "Intent → ${route.second}", 1)
                return OnyxDecision(
                    intentTag = "OPEN_PANEL",
                    speechText = "Opening ${route.second} now.",
                    dslLines = listOf("SAY Opening ${route.second}", "OPEN ${route.second}", "DRAW 780,210 Settings", "DONE"),
                    systemAction = OnyxSystemAction.OpenSettings(route.first, route.second),
                    safetyReport = audit,
                    reasoningTrace = trace,
                )
            }
        }

        if (listOf("camera", "photo", "selfie", "picture").any { it in lower }) {
            trace += OnyxReasoningStep("Route", "MediaStore → Camera", 1)
            return OnyxDecision(
                intentTag = "OPEN_CAMERA",
                speechText = "Opening your Camera now.",
                dslLines = listOf("SAY Launching Camera", "OPEN Camera", "DONE"),
                systemAction = OnyxSystemAction.OpenCamera(),
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        // 8. Maps & Web Search
        val mapMatch = Regex("(?:maps|navigate to|directions to|where is)\\s+(.+)", RegexOption.IGNORE_CASE).find(audit.sanitizedText)
        if (mapMatch != null) {
            val dest = mapMatch.groupValues[1].trim()
            trace += OnyxReasoningStep("Route", "Geo intent → \"$dest\"", 1)
            return OnyxDecision(
                intentTag = "MAPS_ROUTE",
                speechText = "Opening Maps for \"$dest\".",
                dslLines = listOf("SAY Opening Maps for $dest", "OPEN Maps", "DONE"),
                systemAction = OnyxSystemAction.OpenMaps(dest),
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        val searchMatch = Regex("(?:search|google|look up|find info on)\\s+(.+)", RegexOption.IGNORE_CASE).find(audit.sanitizedText)
        if (searchMatch != null) {
            val query = searchMatch.groupValues[1].trim()
            trace += OnyxReasoningStep("Route", "Browser search → \"$query\"", 1)
            return OnyxDecision(
                intentTag = "WEB_SEARCH",
                speechText = "Searching for \"$query\" in your browser.",
                dslLines = listOf("SAY Searching for $query", "OPEN Browser", "DONE"),
                systemAction = OnyxSystemAction.WebSearch(query),
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        // 9. Safe Outbound Actions (HITL confirmation gated — never silent auto-call or auto-SMS)
        if (Regex("\\b(sms|text message|whatsapp|bhej|bhejo|message)\\b").containsMatchIn(lower) ||
            (lower.startsWith("send ") && !lower.contains("feedback"))
        ) {
            val numberMatch = Regex("(\\+?\\d[\\d\\- ]{5,18}\\d)").find(audit.sanitizedText)
            val recipient = numberMatch?.value?.filter { it in '0'..'9' || it == '+' }.orEmpty()
            val strippedBody = audit.sanitizedText
                .replace(Regex("(?i)^(send\\s+)?(an?\\s+)?(sms|text|message|whatsapp)\\s*(to\\s+)?"), "")
                .replace(numberMatch?.value.orEmpty(), "")
                .replace(Regex("(?i)^(saying|that|msg|bhej|bhejo)\\s+"), "")
                .replace(Regex("(?i)\\s+(bhej|bhejo|send karo|karo)$"), "")
                .trim(' ', ',', ':', '-', '"', '\'')
            val draftBody = strippedBody.ifBlank { "" }
            val targetLabel = if (recipient.isNotBlank()) recipient else (match?.element?.label ?: "Messaging")
            val tx = match?.element?.normX ?: 300
            val ty = match?.element?.normY ?: 210
            trace += OnyxReasoningStep("Gate", "Outbound SMS paused for human approval", 1)
            return OnyxDecision(
                intentTag = "CONFIRM_OUTBOUND",
                speechText = buildString {
                    append("SMS draft ready for $targetLabel")
                    if (draftBody.isNotBlank()) append(": \"$draftBody\"")
                    append(". Onyx never sends SMS silently — tap Approve to open your SMS app.")
                },
                dslLines = listOf(
                    "SAY Drafting SMS for $targetLabel",
                    "SHOW_NUMBERS 1..10",
                    "DRAW $tx,$ty $targetLabel",
                    "CONFIRM_SEND Open SMS composer",
                    "DONE",
                ),
                systemAction = OnyxSystemAction.ComposeSms(body = draftBody, recipient = recipient),
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        val isCallIntent = Regex("\\b(call|dial|kol|ring)\\b").containsMatchIn(lower) ||
            Regex("\\b(phone\\s+(?:call|lagao|karo|dial)|call\\s+lagao|call\\s+karo)\\b").containsMatchIn(lower)
        if (isCallIntent) {
            val digits = Regex("[+\\d][\\d\\- ]{5,}").find(audit.sanitizedText)?.value
                ?.filter { it in '0'..'9' || it == '+' || it == '*' || it == '#' }.orEmpty()
            trace += OnyxReasoningStep("Gate", "Dialer launch requires explicit user tap", 1)
            return OnyxDecision(
                intentTag = "CONFIRM_DIAL",
                speechText = "Ready to open the dialer${if (digits.isNotBlank()) " with $digits" else ""}. Onyx never places calls silently without your approval.",
                dslLines = listOf("SAY Opening dialer for confirmation", "OPEN Dialer", "CONFIRM_SEND Place call", "DONE"),
                systemAction = OnyxSystemAction.OpenDialer(digits),
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        // 10. Compact Offline Local Brain (1–2 GB RAM tuned + teachable Room memories)
        OnyxLocalBrain.query(audit.sanitizedText, learnedMemories)?.let { brainReply ->
            trace += OnyxReasoningStep(
                stage = "Brain",
                detail = "${brainReply.topicTag} (${brainReply.confidencePercent}% • local)",
                latencyMs = 1,
            )
            return OnyxDecision(
                intentTag = brainReply.topicTag,
                speechText = brainReply.answer,
                dslLines = if (brainReply.taughtFact != null) {
                    listOf("SAY Saved fact locally", "READ_SCREEN LocalBrainMemory", "DONE")
                } else {
                    listOf("SAY Offline local brain reply", "DONE")
                },
                systemAction = null,
                safetyReport = audit,
                reasoningTrace = trace,
                taughtFact = brainReply.taughtFact,
            )
        }

        // 11. Strong Cross-Script UI Target Match (e.g. "सेटिंग्स", "बैटरी")
        if (match != null && match.score >= 78) {
            trace += OnyxReasoningStep("Lock", "High-confidence target (${match.score}%)", 1)
            return OnyxDecision(
                intentTag = "SCRIPT_LOCK",
                speechText = "${companion.displayName} matched \"${match.element.label}\" at (${match.element.normX}, ${match.element.normY}) using consonant skeleton (${match.querySkeleton} ↔ ${match.candidateSkeleton}).",
                dslLines = listOf(
                    "SAY Matched ${match.element.label}",
                    "SHOW_NUMBERS 1..10",
                    "DRAW ${match.element.normX},${match.element.normY} ${match.element.label}",
                    "TAP_TEXT ${match.element.label}",
                    "DONE",
                ),
                systemAction = null,
                safetyReport = audit,
                reasoningTrace = trace,
            )
        }

        // 12. Transparent open-ended fallback (honest when running in Offline Only mode)
        trace += OnyxReasoningStep("Fallback", "Offline mode — switch Cloud Gemini on for open Q&A", 1)
        return OnyxDecision(
            intentTag = "OFFLINE_FALLBACK",
            speechText = "Offline Local Brain couldn't find a saved note for \"${audit.sanitizedText}\". Teach me with 'Remember that ...', try math/device commands, or switch Cloud Gemini to Firebase AI or Custom Key in Settings.",
            dslLines = listOf(
                "SAY Local brain scan complete",
                "READ_SCREEN active_window",
                "DONE",
            ),
            systemAction = OnyxSystemAction.WebSearch(audit.sanitizedText),
            safetyReport = audit,
            reasoningTrace = trace,
            isSampleCloudFallback = true,
        )
    }

    private fun elapsedMs(startNano: Long): Int =
        ((System.nanoTime() - startNano) / 1_000_000L).toInt()

    private fun parseTimerSeconds(lower: String): Int? {
        if ("timer" !in lower && "countdown" !in lower) return null
        val match = Regex("(\\d+)\\s*(s|sec|second|seconds|m|min|minute|minutes|h|hr|hour|hours)").find(lower) ?: return 60
        val value = match.groupValues[1].toIntOrNull() ?: return 60
        val unit = match.groupValues[2]
        return when {
            unit.startsWith("h") -> value * 3600
            unit.startsWith("m") -> value * 60
            else -> value
        }.coerceIn(1, 86400)
    }

    private fun parseAlarmTime(lower: String): Pair<Int, Int>? {
        if ("alarm" !in lower) return null
        val match = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?").find(lower) ?: return null
        var hour = match.groupValues[1].toIntOrNull() ?: return null
        val min = match.groupValues[2].toIntOrNull() ?: 0
        val ampm = match.groupValues[3]
        if (ampm == "pm" && hour < 12) hour += 12
        if (ampm == "am" && hour == 12) hour = 0
        if (hour !in 0..23 || min !in 0..59) return null
        return hour to min
    }

    private fun evaluateMath(input: String): Pair<String, Double>? {
        val percentMatch = Regex("(\\d+(?:\\.\\d+)?)\\s*%\\s*of\\s*(\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE).find(input)
        if (percentMatch != null) {
            val p = percentMatch.groupValues[1].toDoubleOrNull() ?: return null
            val total = percentMatch.groupValues[2].toDoubleOrNull() ?: return null
            return "$p% of $total" to (p / 100.0 * total)
        }
        val cleaned = input
            .replace(Regex("(?i)^(what is|calculate|calc|solve|compute)\\s+"), "")
            .replace("×", "*")
            .replace("÷", "/")
            .replace("?", "")
            .trim()
        if (cleaned.length > 100) return null
        if (!Regex("^[0-9+\\-*/^().\\s]+$").matches(cleaned)) return null
        if (!cleaned.any { it in "+-*/^" }) return null
        return runCatching {
            val result = MathParser(cleaned).parse()
            if (result.isFinite()) cleaned to result else null
        }.getOrNull()
    }

    private fun convertUnit(lower: String): String? {
        val match = Regex("(-?\\d+(?:\\.\\d+)?)\\s*(km|mi|mile|miles|c|celsius|f|fahrenheit|kg|lb|lbs|pound|pounds|m|ft|feet|mb|gb)\\s+(?:to|in|into)\\s+(km|mi|mile|miles|c|celsius|f|fahrenheit|kg|lb|lbs|pound|pounds|m|ft|feet|mb|gb)").find(lower)
            ?: return null
        val v = match.groupValues[1].toDoubleOrNull() ?: return null
        val from = normalizeUnit(match.groupValues[2])
        val to = normalizeUnit(match.groupValues[3])
        val result = when (from to to) {
            "km" to "mi" -> v * 0.621371
            "mi" to "km" -> v * 1.60934
            "c" to "f" -> v * 9.0 / 5.0 + 32.0
            "f" to "c" -> (v - 32.0) * 5.0 / 9.0
            "kg" to "lb" -> v * 2.20462
            "lb" to "kg" -> v * 0.453592
            "m" to "ft" -> v * 3.28084
            "ft" to "m" -> v * 0.3048
            "mb" to "gb" -> v / 1024.0
            "gb" to "mb" -> v * 1024.0
            else -> return null
        }
        return "${formatNumber(v)} $from = ${formatNumber(result)} $to"
    }

    private fun normalizeUnit(u: String): String = when {
        u.startsWith("mile") || u == "mi" -> "mi"
        u.startsWith("c") -> "c"
        u.startsWith("f") && !u.startsWith("ft") && !u.startsWith("feet") -> "f"
        u.startsWith("lb") || u.startsWith("pound") -> "lb"
        u == "ft" || u == "feet" -> "ft"
        else -> u
    }

    private fun formatNumber(value: Double): String {
        return if (abs(value - value.toLong()) < 1e-6) {
            value.toLong().toString()
        } else {
            "%.2f".format(value).trimEnd('0').trimEnd('.')
        }
    }

    private class MathParser(private val s: String) {
        private var pos = -1
        private var ch = 0
        private var depth = 0
        private val maxDepth = 16

        private fun nextChar() {
            ch = if (++pos < s.length) s[pos].code else -1
        }

        private fun eat(target: Int): Boolean {
            while (ch == ' '.code) nextChar()
            if (ch == target) {
                nextChar()
                return true
            }
            return false
        }

        fun parse(): Double {
            nextChar()
            val x = parseExpression()
            if (pos < s.length) throw IllegalArgumentException("Unexpected char")
            return x
        }

        private fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                x = when {
                    eat('+'.code) -> x + parseTerm()
                    eat('-'.code) -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                x = when {
                    eat('*'.code) -> x * parseFactor()
                    eat('/'.code) -> x / parseFactor()
                    else -> return x
                }
            }
        }

        private fun parseFactor(): Double {
            if (++depth > maxDepth) throw IllegalArgumentException("Nesting too deep")
            try {
                if (eat('+'.code)) return parseFactor()
                if (eat('-'.code)) return -parseFactor()
                var x: Double
                val startPos = pos
                when {
                    eat('('.code) -> {
                        x = parseExpression()
                        if (!eat(')'.code)) throw IllegalArgumentException("Unclosed paren")
                    }
                    (ch in '0'.code..'9'.code) || ch == '.'.code -> {
                        while ((ch in '0'.code..'9'.code) || ch == '.'.code) nextChar()
                        x = s.substring(startPos, pos).toDouble()
                    }
                    else -> throw IllegalArgumentException("Invalid token")
                }
                if (eat('^'.code)) x = x.pow(parseFactor())
                return x
            } finally {
                depth--
            }
        }
    }
}

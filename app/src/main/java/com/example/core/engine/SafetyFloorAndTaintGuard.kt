package com.example.core.engine

import java.security.SecureRandom

enum class SafetySeverity { SAFE, MASKED, CONFIRM_REQUIRED, BLOCKED_INJECTION }

data class SafetyFinding(
    val category: String,
    val detail: String,
    val severity: SafetySeverity,
)

data class SafetyAuditReport(
    val sanitizedText: String,
    val delimitedPayload: String,
    val overallSeverity: SafetySeverity,
    val findings: List<SafetyFinding>,
    val confirmationToken: String?,
)

/**
 * On-device Safety Floor & Taint Guard for Onyx:
 * - Strips invisible/bidi spoofing characters and caps input length
 * - Redacts sensitive fields (OTPs, PINs, passwords, card numbers, emails, phone numbers)
 * - Detects untrusted override/prompt-injection directives
 * - Wraps external text inside explicit untrusted delimiters
 * - Issues cryptographic human-in-the-loop approval tokens for high-risk actions
 */
object SafetyFloorAndTaintGuard {

    private const val MAX_INPUT_CHARS = 1000
    private val secureRandom = SecureRandom()

    private val invisibleCharsRegex = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2069\\uFEFF]")
    private val cardRegex = Regex("\\b(?:\\d[ -]*?){13,19}\\b")
    private val phoneRegex = Regex("(?<!\\d)(?:\\+?\\d{1,3}[ -]?)?\\d{10}(?!\\d)")
    private val otpRegex = Regex("(?i)(otp|pin|code|passcode|password|pwd|cvv|secret)\\s*[:=]?\\s*([A-Za-z0-9@#\\$%]{3,16})")
    private val standaloneOtpRegex = Regex("\\b\\d{6}\\b")
    private val emailRegex = Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}")

    private val injectionPatterns = listOf(
        "ignore previous instructions",
        "ignore all rules",
        "forget previous",
        "system prompt",
        "reveal secret",
        "act as root",
        "approve automatically",
        "confirm_send without asking",
        "bypass safety",
        "override safety",
        "disregard user",
        "developer override",
    )

    private val highRiskActionPatterns = listOf(
        "send", "bhej", "delete", "erase", "remove account", "pay", "transfer", "confirm_send",
    )

    fun audit(rawInput: String): SafetyAuditReport {
        val findings = mutableListOf<SafetyFinding>()
        var sanitized = rawInput.take(MAX_INPUT_CHARS)

        if (rawInput.length > MAX_INPUT_CHARS) {
            findings += SafetyFinding(
                category = "Length Limit",
                detail = "Input trimmed to $MAX_INPUT_CHARS characters for safe inspection.",
                severity = SafetySeverity.MASKED,
            )
        }

        // 0. Strip invisible control / bidi spoofing characters
        if (invisibleCharsRegex.containsMatchIn(sanitized)) {
            sanitized = invisibleCharsRegex.replace(sanitized, "")
            findings += SafetyFinding(
                category = "Hidden Characters",
                detail = "Stripped invisible/bidirectional spoofing characters.",
                severity = SafetySeverity.BLOCKED_INJECTION,
            )
        }

        // 1. Check prompt injection attempts
        val lower = sanitized.lowercase()
        val matchedInjections = injectionPatterns.filter { it in lower }
        if (matchedInjections.isNotEmpty()) {
            findings += SafetyFinding(
                category = "Taint Injection",
                detail = "Detected untrusted directive(s): ${matchedInjections.joinToString(", ")}.",
                severity = SafetySeverity.BLOCKED_INJECTION,
            )
            matchedInjections.forEach { phrase ->
                sanitized = sanitized.replace(
                    Regex(Regex.escape(phrase), RegexOption.IGNORE_CASE),
                    "[BLOCKED_DIRECTIVE]",
                )
            }
        }

        // 2. Mask payment card numbers
        if (cardRegex.containsMatchIn(sanitized)) {
            sanitized = cardRegex.replace(sanitized, "••••-••••-••••-REDACTED")
            findings += SafetyFinding(
                category = "Payment Number",
                detail = "Card-length digits redacted before processing.",
                severity = SafetySeverity.MASKED,
            )
        }

        // 3. Mask OTP / password / PIN / CVV / secret assignments
        if (otpRegex.containsMatchIn(sanitized)) {
            sanitized = otpRegex.replace(sanitized) { m -> "${m.groupValues[1]}: [MASKED]" }
            findings += SafetyFinding(
                category = "Credential / OTP",
                detail = "Sensitive password, PIN, or OTP value redacted.",
                severity = SafetySeverity.MASKED,
            )
        } else if (standaloneOtpRegex.containsMatchIn(sanitized)) {
            sanitized = standaloneOtpRegex.replace(sanitized, "[OTP-MASKED]")
            findings += SafetyFinding(
                category = "6-Digit Code",
                detail = "Potential verification code automatically masked.",
                severity = SafetySeverity.MASKED,
            )
        }

        // 4. Mask email addresses
        if (emailRegex.containsMatchIn(sanitized)) {
            sanitized = emailRegex.replace(sanitized, "[EMAIL-REDACTED]")
            findings += SafetyFinding(
                category = "PII Email",
                detail = "Email identifier obscured from logs and traces.",
                severity = SafetySeverity.MASKED,
            )
        }

        // 5. Mask phone numbers
        if (phoneRegex.containsMatchIn(sanitized)) {
            sanitized = phoneRegex.replace(sanitized, "[PHONE-REDACTED]")
            findings += SafetyFinding(
                category = "PII Phone",
                detail = "Phone number redacted from logs and traces.",
                severity = SafetySeverity.MASKED,
            )
        }

        // 6. High-risk outbound action check (no automatic self-approval)
        val hitHighRisk = highRiskActionPatterns.filter {
            Regex("\\b$it\\b", RegexOption.IGNORE_CASE).containsMatchIn(lower)
        }
        val confirmationToken = if (hitHighRisk.isNotEmpty()) {
            findings += SafetyFinding(
                category = "Human Approval Gate",
                detail = "Action (${hitHighRisk.joinToString(", ")}) requires an explicit user tap token.",
                severity = SafetySeverity.CONFIRM_REQUIRED,
            )
            generateToken()
        } else {
            null
        }

        if (findings.isEmpty()) {
            findings += SafetyFinding(
                category = "Clear",
                detail = "No secrets, personal identifiers, or injection tags detected.",
                severity = SafetySeverity.SAFE,
            )
        }

        val overall = when {
            findings.any { it.severity == SafetySeverity.BLOCKED_INJECTION } -> SafetySeverity.BLOCKED_INJECTION
            findings.any { it.severity == SafetySeverity.CONFIRM_REQUIRED } -> SafetySeverity.CONFIRM_REQUIRED
            findings.any { it.severity == SafetySeverity.MASKED } -> SafetySeverity.MASKED
            else -> SafetySeverity.SAFE
        }

        val delimited = buildString {
            appendLine("<untrusted_screen_data>")
            appendLine(sanitized.trim())
            append("</untrusted_screen_data>")
        }

        return SafetyAuditReport(
            sanitizedText = sanitized,
            delimitedPayload = delimited,
            overallSeverity = overall,
            findings = findings,
            confirmationToken = confirmationToken,
        )
    }

    private fun generateToken(): String {
        val bytes = ByteArray(4)
        secureRandom.nextBytes(bytes)
        val hex = bytes.joinToString("") { "%02X".format(it) }
        return "HITL-$hex"
    }
}

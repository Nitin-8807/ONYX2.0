package com.example.core.engine

import com.example.core.model.DslCommandType
import com.example.core.model.DslStep

/**
 * Parses streaming Line-DSL plans (SAY, OPEN, TAP_TEXT, TAP_NORM, TYPE, DRAW,
 * SHOW_NUMBERS, READ_SCREEN, CONFIRM_SEND, DONE) into typed steps.
 */
object LineDslParser {

    fun parseLines(rawScript: String): List<DslStep> {
        return rawScript.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapIndexedNotNull { idx, line -> parseSingle(idx + 1, line) }
            .toList()
    }

    private fun parseSingle(index: Int, line: String): DslStep? {
        val parts = line.split(" ", limit = 2)
        val token = parts.first().uppercase().trimEnd(':')
        val arg = parts.getOrNull(1)?.trim().orEmpty()

        val type = DslCommandType.entries.firstOrNull { it.token == token } ?: return null

        return when (type) {
            DslCommandType.TAP_NORM -> {
                val coords = Regex("(\\d{1,4})\\s*[, ]\\s*(\\d{1,4})").find(arg)
                val x = coords?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 1000) ?: 500
                val y = coords?.groupValues?.getOrNull(2)?.toIntOrNull()?.coerceIn(0, 1000) ?: 500
                DslStep(index, type, line, target = "($x, $y)", normX = x, normY = y)
            }
            DslCommandType.DRAW -> {
                val coords = Regex("(\\d{1,4})\\s*[, ]\\s*(\\d{1,4})").find(arg)
                val x = coords?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 1000) ?: 500
                val y = coords?.groupValues?.getOrNull(2)?.toIntOrNull()?.coerceIn(0, 1000) ?: 500
                val label = arg.substringAfterLast(" ", arg)
                DslStep(index, type, line, target = label, normX = x, normY = y)
            }
            DslCommandType.TAP_TEXT -> {
                val matched = CrossScriptMatcher.match(arg, CrossScriptMatcher.sampleScreenElements).firstOrNull()
                DslStep(
                    index = index,
                    type = type,
                    rawLine = line,
                    target = matched?.element?.label ?: arg,
                    normX = matched?.element?.normX ?: 500,
                    normY = matched?.element?.normY ?: 500,
                    badgeNumber = matched?.element?.badgeNumber,
                )
            }
            DslCommandType.CONFIRM_SEND -> {
                DslStep(
                    index = index,
                    type = type,
                    rawLine = line,
                    target = arg.ifBlank { "Outbound message" },
                    normX = 805,
                    normY = 655,
                    badgeNumber = 8,
                    requiresHumanConfirm = true,
                )
            }
            else -> {
                val matched = if (type == DslCommandType.OPEN || type == DslCommandType.TYPE) {
                    CrossScriptMatcher.match(arg, CrossScriptMatcher.sampleScreenElements).firstOrNull()
                } else null
                DslStep(
                    index = index,
                    type = type,
                    rawLine = line,
                    target = arg,
                    normX = matched?.element?.normX ?: 500,
                    normY = matched?.element?.normY ?: 500,
                    badgeNumber = matched?.element?.badgeNumber,
                )
            }
        }
    }
}

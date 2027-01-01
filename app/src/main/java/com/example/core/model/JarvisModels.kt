package com.example.core.model

import androidx.compose.ui.graphics.Color
import com.example.core.engine.OnyxSystemAction
import com.example.core.engine.SafetySeverity
import com.example.ui.theme.AuroraViolet
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.PearlCeramic
import com.example.ui.theme.RoseGold
import com.example.ui.theme.SapphireCrystal
import com.example.ui.theme.SolarAmber
import com.example.ui.theme.TitaniumSlate

enum class CompanionPersona(
    val displayName: String,
    val badgeTitle: String,
    val materialNote: String,
    val voiceHint: String,
    val accentColor: Color,
    val secondaryColor: Color,
    val greeting: String,
) {
    AURA(
        displayName = "ONYX CORE",
        badgeTitle = "Obsidian Ion Intelligence",
        materialNote = "Liquid titanium ear-fins • Ceramic ion core • Tactical halo",
        voiceHint = "Calm • Tactical",
        accentColor = ElectricCyan,
        secondaryColor = PearlCeramic,
        greeting = "Onyx online. Telemetry synced—speak a command, run a calculation, or control this device.",
    ),
    WINGED_VISOR(
        displayName = "FALCON 3D",
        badgeTitle = "Aerial Scout Crest",
        materialNote = "3-tier swept airfoil wings with glowing tactical visor",
        voiceHint = "Swift • Alert",
        accentColor = SapphireCrystal,
        secondaryColor = ElectricCyan,
        greeting = "Falcon wings armed. Ready to scan layouts and execute system routes.",
    ),
    AERO(
        displayName = "AERO 3D",
        badgeTitle = "Explorer Drone",
        materialNote = "Matte-slate & solar-amber chassis with twin antennas",
        voiceHint = "Bright • Agile",
        accentColor = SolarAmber,
        secondaryColor = TitaniumSlate,
        greeting = "Aero hovering on standby. Give me a target, timer, or map search.",
    ),
    NOVA(
        displayName = "NOVA 3D",
        badgeTitle = "Porcelain Companion",
        materialNote = "Warm cream porcelain cat-ear pet with rose-gold bell",
        voiceHint = "Warm • Friendly",
        accentColor = RoseGold,
        secondaryColor = SolarAmber,
        greeting = "Hey! Nova is active and ready to organize tasks or look things up.",
    ),
    LUMI(
        displayName = "LUMI 3D",
        badgeTitle = "Astrolabe Crystal",
        materialNote = "Sapphire crystal orb with star finial & gold rings",
        voiceHint = "Poised • Analytic",
        accentColor = AuroraViolet,
        secondaryColor = SolarAmber,
        greeting = "Lumi calibrated. Ask for math, unit conversions, scripts, or safety audits.",
    ),
    PULSE(
        displayName = "PULSE 3D",
        badgeTitle = "Hex Reactor Mecha",
        materialNote = "Titanium-slate hover mecha with horns & reactor core",
        voiceHint = "Focused • Bold",
        accentColor = EmeraldPulse,
        secondaryColor = ElectricCyan,
        greeting = "Pulse reactor nominal. Issue a Line-DSL plan or hardware control order.",
    ),
}

enum class CompanionAnimationState(val label: String) {
    IDLE("Standby"),
    LISTEN("Listen"),
    THINK("Reason"),
    WAVE("Sync"),
    HAPPY("Ready"),
}

enum class DslCommandType(val token: String, val isHighRisk: Boolean = false) {
    SAY("SAY"),
    OPEN("OPEN"),
    TAP_TEXT("TAP_TEXT"),
    TAP_NORM("TAP_NORM"),
    TYPE("TYPE"),
    DRAW("DRAW"),
    SHOW_NUMBERS("SHOW_NUMBERS"),
    READ_SCREEN("READ_SCREEN"),
    CONFIRM_SEND("CONFIRM_SEND", isHighRisk = true),
    DONE("DONE"),
}

data class DslStep(
    val index: Int,
    val type: DslCommandType,
    val rawLine: String,
    val target: String = "",
    val normX: Int = 500,
    val normY: Int = 500,
    val badgeNumber: Int? = null,
    val requiresHumanConfirm: Boolean = false,
)

data class OnyxReasoningStep(
    val stage: String,
    val detail: String,
    val latencyMs: Int,
)

data class OnyxChatMessage(
    val id: Long,
    val isUser: Boolean,
    val text: String,
    val companionName: String = "",
    val intentTag: String = "",
    val safetySeverity: SafetySeverity = SafetySeverity.SAFE,
    val dslSteps: List<DslStep> = emptyList(),
    val reasoningTrace: List<OnyxReasoningStep> = emptyList(),
    val systemAction: OnyxSystemAction? = null,
    val confirmationToken: String? = null,
    val isSampleCloudNotice: Boolean = false,
    val timestampMillis: Long = System.currentTimeMillis(),
)

data class ScreenElement(
    val id: String,
    val badgeNumber: Int,
    val label: String,
    val subtitle: String,
    val category: String,
    val normX: Int,
    val normY: Int,
    val normW: Int,
    val normH: Int,
    val isSensitive: Boolean = false,
)

enum class VisualInkStyle(val label: String, val coreColor: Color, val glowColor: Color) {
    ELECTRIC_CYAN("Cyan Arc", ElectricCyan, SapphireCrystal),
    SOLAR_AMBER("Solar Amber", SolarAmber, RoseGold),
    AURORA_VIOLET("Aurora Violet", AuroraViolet, ElectricCyan),
    EMERALD_PULSE("Emerald Pulse", EmeraldPulse, ElectricCyan),
}

enum class NavTab(val route: String) {
    COMPANION("companion"),
    AUTOMATE("automate"),
    TOOLS("tools"),
    HISTORY("history"),
    SETTINGS("settings"),
}

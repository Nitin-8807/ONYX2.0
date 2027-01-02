package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.engine.OnyxSystemAction
import com.example.core.model.CompanionAnimationState
import com.example.core.model.CompanionPersona
import com.example.data.local.UserPreferences
import com.example.ui.JarvisUiState
import com.example.ui.components.Companion3DAvatar
import com.example.ui.components.DslTokenChip
import com.example.ui.components.OfflineAiBanner
import com.example.ui.components.SafetyStatusPill
import com.example.ui.components.StatusDot
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.SolarAmber
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private val jarvisVoicePrompts = listOf(
    "show numbers",
    "read screen",
    "fill form",
    "play lo-fi on youtube",
    "aadhaar download",
    "open digilocker",
    "system diagnostics",
    "25 * 14 + 50",
)

@Composable
fun CompanionScreen(
    uiState: JarvisUiState,
    preferences: UserPreferences,
    onStepCompanion: (Int) -> Unit,
    onSelectCompanion: (CompanionPersona) -> Unit,
    onSelectAnimationState: (CompanionAnimationState) -> Unit,
    onPromptInputChange: (String) -> Unit,
    onSubmitPrompt: (String?) -> Unit,
    onVoiceButtonClick: () -> Unit,
    onOpenLiveCall: () -> Unit,
    onToggleTts: () -> Unit,
    onApproveConfirm: () -> Unit,
    onExecuteAction: (OnyxSystemAction) -> Unit,
    onToggleTorch: () -> Unit,
    onOpenAutomate: () -> Unit,
    onOpenSettings: () -> Unit,
    onWakeOrSleepClick: () -> Unit,
    onToggleSystemOverlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val persona = preferences.selectedCompanion
    val tel = uiState.telemetry
    val scrollState = rememberScrollState()
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_jarvis_backdrop_1798772484502)
    } else {
        null
    }

    val coreAccent = when {
        uiState.isAwakeActive -> EmeraldPulse
        uiState.isStreaming -> SolarAmber
        else -> persona.accentColor
    }

    val statusText = when {
        uiState.isStreaming -> "EXECUTING"
        uiState.isAwakeActive && uiState.voskModelInstalled -> "AWAKE • VOSK SILENT"
        uiState.isAwakeActive -> "AWAKE • LISTENING"
        preferences.wakeWordEnabled && uiState.voskModelInstalled -> "VOSK ARMED"
        preferences.wakeWordEnabled -> "WAKE ARMED"
        else -> "STANDBY"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(modifier = Modifier.height(6.dp))

        // 1. Tactical HUD Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ONYX",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 4.sp,
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusDot(color = coreAccent)
                    Text(
                        text = buildString {
                            append(statusText)
                            if (tel.localTime.isNotBlank()) append("  //  ${tel.localTime}")
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.8.sp,
                        ),
                        color = coreAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onToggleTts,
                    modifier = Modifier.testTag("toggle_tts_button"),
                ) {
                    Icon(
                        imageVector = if (preferences.ttsEnabled) {
                            Icons.AutoMirrored.Outlined.VolumeUp
                        } else {
                            Icons.AutoMirrored.Outlined.VolumeOff
                        },
                        contentDescription = stringResource(R.string.cd_toggle_tts),
                        tint = if (preferences.ttsEnabled) coreAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onOpenLiveCall,
                    modifier = Modifier.testTag("live_call_button"),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(coreAccent.copy(alpha = 0.16f))
                            .border(1.dp, coreAccent.copy(alpha = 0.65f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Call,
                            contentDescription = stringResource(R.string.cd_live_call),
                            tint = coreAccent,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("header_settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.cd_open_settings),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 2. Live System Readiness & Hardware Telemetry Strip
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
        ) {
            item {
                SystemGaugePill(
                    icon = Icons.Filled.TouchApp,
                    label = if (uiState.isAccessibilityEnabled) "Screen ON" else "Screen OFF",
                    accent = if (uiState.isAccessibilityEnabled) EmeraldPulse else SolarAmber,
                    onClick = onOpenSettings,
                )
            }
            item {
                SystemGaugePill(
                    icon = Icons.Filled.GraphicEq,
                    label = if (uiState.voskModelInstalled) "Vosk Silent" else "Vosk Off",
                    accent = if (uiState.voskModelInstalled) EmeraldPulse else SolarAmber,
                    onClick = onOpenSettings,
                )
            }
            item {
                SystemGaugePill(
                    icon = Icons.Outlined.OpenInNew,
                    label = if (uiState.isSystemOverlayRunning) "Orb LIVE" else "Float Orb",
                    accent = if (uiState.isSystemOverlayRunning) EmeraldPulse else MaterialTheme.colorScheme.primary,
                    onClick = onToggleSystemOverlay,
                    testTag = "telemetry_float_overlay_chip",
                )
            }
            item {
                TelemetryPill(
                    icon = Icons.Filled.BatteryChargingFull,
                    label = if (tel.batteryPercent >= 0) "${tel.batteryPercent}%" else "—",
                    accent = if (tel.isCharging) EmeraldPulse else MaterialTheme.colorScheme.primary,
                )
            }
            item {
                TelemetryPill(
                    icon = Icons.Outlined.Memory,
                    label = "RAM ${"%.1f".format(tel.ramFreeGb)}G",
                    accent = MaterialTheme.colorScheme.primary,
                )
            }
            item {
                TelemetryPill(
                    icon = Icons.Outlined.Storage,
                    label = "${"%.1f".format(tel.storageFreeGb)}G",
                    accent = MaterialTheme.colorScheme.tertiary,
                )
            }
            item {
                TelemetryPill(
                    icon = Icons.Outlined.Wifi,
                    label = tel.networkType,
                    accent = if (tel.networkType == "Offline") SolarAmber else EmeraldPulse,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 3. Arc-Reactor 3D Command Core Stage (Tap center to Wake/Sleep hands-free)
        Card(
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.2.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            coreAccent.copy(alpha = 0.65f),
                            coreAccent.copy(alpha = 0.18f),
                        )
                    ),
                    shape = RoundedCornerShape(28.dp),
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(238.dp)
                    .clickable(onClick = onWakeOrSleepClick)
                    .testTag("telemetry_wake_chip"),
            ) {
                AsyncImage(
                    model = R.drawable.img_jarvis_backdrop_1798772484502,
                    contentDescription = stringResource(R.string.cd_jarvis_backdrop),
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(0.36f),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    coreAccent.copy(alpha = if (uiState.isAwakeActive) 0.22f else 0.10f),
                                    Color.Transparent,
                                    MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                                ),
                            )
                        ),
                )

                // Rotating HUD compass ring behind the 3D Core
                ArcHudReticle(
                    accent = coreAccent,
                    isActive = uiState.isAwakeActive || uiState.isStreaming,
                    modifier = Modifier.fillMaxSize(),
                )

                // Top HUD badges (Core switcher & live intent tag)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
                        modifier = Modifier
                            .border(1.dp, coreAccent.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                            .clickable { onStepCompanion(1) }
                            .testTag("next_companion_button"),
                    ) {
                        Text(
                            text = "${persona.displayName.uppercase()} ↻",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.8.sp,
                            ),
                            color = coreAccent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
                        modifier = Modifier.border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(8.dp),
                        ),
                    ) {
                        Text(
                            text = uiState.lastIntentTag.take(20),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }

                // Centered 3D Core Avatar
                Companion3DAvatar(
                    persona = persona,
                    animationState = when {
                        uiState.isStreaming -> CompanionAnimationState.THINK
                        uiState.isAwakeActive -> CompanionAnimationState.LISTEN
                        else -> uiState.animationState
                    },
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(148.dp)
                        .padding(bottom = 8.dp),
                )

                // Bottom HUD prompt / live partial transcript
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = when {
                            uiState.livePartialTranscript.isNotBlank() ->
                                "» \"${uiState.livePartialTranscript}\""
                            uiState.isAwakeActive ->
                                "LISTENING • TAP CORE OR SAY \"SLEEP\""
                            else ->
                                "TAP CORE TO WAKE • \"${preferences.wakePhrase.uppercase()}\""
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.8.sp,
                        ),
                        color = if (uiState.isAwakeActive) EmeraldPulse else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Compact Provider Indicator
        OfflineAiBanner(
            cloudAiMode = preferences.cloudAiMode,
            hasCustomKey = uiState.hasCustomApiKey,
        )

        Spacer(modifier = Modifier.height(12.dp))

        // 4. Jarvis Tactical Command Matrix (2x4 Real Instant Actions)
        Text(
            text = "COMMAND DECK",
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.6.sp,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TacticalTile(
                icon = Icons.Filled.Tag,
                label = if (uiState.isScreenNumbersVisible) "Hide #" else "Badges",
                accent = if (uiState.isScreenNumbersVisible) EmeraldPulse else persona.accentColor,
                active = uiState.isScreenNumbersVisible,
                onClick = {
                    onSubmitPrompt(if (uiState.isScreenNumbersVisible) "hide numbers" else "show numbers")
                },
                modifier = Modifier.weight(1f).testTag("hud_tile_badges"),
            )
            TacticalTile(
                icon = Icons.Filled.ArrowDownward,
                label = "Scroll ↓",
                accent = persona.accentColor,
                onClick = { onSubmitPrompt("scroll down") },
                modifier = Modifier.weight(1f).testTag("hud_tile_scroll"),
            )
            TacticalTile(
                icon = Icons.Filled.Visibility,
                label = "Read",
                accent = persona.accentColor,
                onClick = { onSubmitPrompt("read screen") },
                modifier = Modifier.weight(1f).testTag("hud_tile_read"),
            )
            TacticalTile(
                icon = Icons.Filled.Description,
                label = "Form",
                accent = EmeraldPulse,
                onClick = { onSubmitPrompt("fill form") },
                modifier = Modifier.weight(1f).testTag("hud_tile_form"),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TacticalTile(
                icon = Icons.Filled.PlayArrow,
                label = "YouTube",
                accent = Color(0xFFFF5C72),
                onClick = { onSubmitPrompt("open youtube") },
                modifier = Modifier.weight(1f).testTag("hud_tile_youtube"),
            )
            TacticalTile(
                icon = Icons.Filled.Public,
                label = "Browser",
                accent = persona.accentColor,
                onClick = { onSubmitPrompt("open browser") },
                modifier = Modifier.weight(1f).testTag("hud_tile_browser"),
            )
            TacticalTile(
                icon = Icons.Filled.Badge,
                label = "Aadhaar",
                accent = SolarAmber,
                onClick = { onSubmitPrompt("aadhaar download") },
                modifier = Modifier.weight(1f).testTag("hud_tile_aadhaar"),
            )
            TacticalTile(
                icon = if (tel.isTorchOn) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                label = if (tel.isTorchOn) "Torch ON" else "Torch",
                accent = if (tel.isTorchOn) SolarAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                active = tel.isTorchOn,
                onClick = onToggleTorch,
                modifier = Modifier.weight(1f).testTag("telemetry_torch_chip"),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 5. Tactical Output Console (Command Readout — NOT a chat bubble thread)
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = coreAccent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (uiState.lastUserPrompt.isBlank()) "SYSTEM READOUT" else "LAST EXECUTION",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    SafetyStatusPill(severity = uiState.lastSafetySeverity)
                }

                if (uiState.isStreaming) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape),
                        color = coreAccent,
                    )
                }

                if (uiState.reasoningTrace.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(uiState.reasoningTrace) { step ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            ) {
                                Text(
                                    text = "${step.stage}:${step.latencyMs}ms",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                    ),
                                    color = coreAccent,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }

                if (uiState.lastUserPrompt.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "> ${uiState.lastUserPrompt}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = uiState.streamingSpeech.ifBlank { persona.greeting },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                // Human approval gate ONLY for outbound call/SMS actions
                AnimatedVisibility(
                    visible = uiState.pendingConfirmToken != null && !uiState.confirmApproved,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(SolarAmber.copy(alpha = 0.14f))
                            .border(1.dp, SolarAmber.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Approval Required",
                                style = MaterialTheme.typography.labelLarge,
                                color = SolarAmber,
                            )
                            Text(
                                text = uiState.pendingConfirmToken.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(
                            onClick = onApproveConfirm,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SolarAmber,
                                contentColor = Color(0xFF2B1900),
                            ),
                            modifier = Modifier.testTag("approve_hitl_button"),
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Approve")
                        }
                    }
                }

                uiState.pendingSystemAction?.let { action ->
                    val unlocked = !action.requiresConfirm || uiState.confirmApproved
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { onExecuteAction(action) },
                        enabled = unlocked,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = coreAccent,
                            contentColor = Color(0xFF040914),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("execute_system_action_button"),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (unlocked) "Execute: ${action.label}" else "Approve above to run: ${action.label}")
                    }
                }

                if (uiState.parsedSteps.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            items(uiState.parsedSteps.take(4)) { step ->
                                DslTokenChip(
                                    type = step.type,
                                    isActive = step.index - 1 == uiState.activeStepIndex,
                                )
                            }
                        }
                        TextButton(
                            onClick = onOpenAutomate,
                            modifier = Modifier.testTag("open_automate_preview_button"),
                        ) {
                            Text("Ink")
                            Spacer(modifier = Modifier.width(3.dp))
                            Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 6. Voice Script Shortcuts
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(jarvisVoicePrompts) { prompt ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        .clickable { onSubmitPrompt(prompt) },
                ) {
                    Text(
                        text = "\"$prompt\"",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 7. Sleek Voice-First Command Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = uiState.promptInput,
                onValueChange = onPromptInputChange,
                placeholder = { Text("Issue voice or text command…", maxLines = 1) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedBorderColor = coreAccent,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSubmitPrompt(null) }),
                trailingIcon = {
                    IconButton(
                        onClick = { onSubmitPrompt(null) },
                        enabled = uiState.promptInput.isNotBlank() && !uiState.isStreaming,
                        modifier = Modifier.testTag("send_command_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.cd_send_button),
                            tint = if (uiState.promptInput.isNotBlank()) coreAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("prompt_input"),
            )

            Surface(
                shape = CircleShape,
                color = if (uiState.isAwakeActive) EmeraldPulse else coreAccent,
                modifier = Modifier
                    .size(54.dp)
                    .border(
                        width = 2.dp,
                        color = (if (uiState.isAwakeActive) EmeraldPulse else coreAccent).copy(alpha = 0.45f),
                        shape = CircleShape,
                    )
                    .clickable(onClick = onVoiceButtonClick)
                    .testTag("mic_command_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (uiState.isAwakeActive) Icons.Filled.MicOff else Icons.Filled.Mic,
                        contentDescription = stringResource(R.string.cd_mic_button),
                        tint = Color(0xFF040914),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ArcHudReticle(
    accent: Color,
    isActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val infinite = rememberInfiniteTransition(label = "hud_reticle")
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActive) 6_000 else 24_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "reticle_spin",
    )

    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f - 4.dp.toPx()
        val r = min(size.width, size.height) * 0.42f
        if (r <= 0f) return@Canvas
        val c = Offset(cx, cy)

        // Concentric radar rings
        listOf(1.0f, 0.88f, 0.68f).forEachIndexed { idx, k ->
            drawCircle(
                color = accent.copy(alpha = if (isActive) (0.28f - idx * 0.05f) else (0.14f - idx * 0.02f)),
                radius = r * k,
                center = c,
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        // 72 precision radar ticks (major ticks every 30 deg)
        for (i in 0 until 72) {
            rotate(degrees = i * 5f, pivot = c) {
                val isMajor = i % 6 == 0
                drawLine(
                    color = accent.copy(alpha = if (isMajor) (if (isActive) 0.78f else 0.45f) else 0.16f),
                    start = Offset(cx, cy - r),
                    end = Offset(cx, cy - r * (if (isMajor) 0.91f else 0.95f)),
                    strokeWidth = if (isMajor) 1.8.dp.toPx() else 0.9.dp.toPx(),
                )
            }
        }

        // 3 counter-rotating segmented hologram arcs
        listOf(
            Triple(0.84f, 1.0f, 0.62f),
            Triple(0.76f, -1.6f, 0.46f),
            Triple(0.62f, 2.2f, 0.36f),
        ).forEach { (k, speed, alphaBase) ->
            val arcR = r * k
            val topLeft = Offset(cx - arcR, cy - arcR)
            val arcSize = androidx.compose.ui.geometry.Size(arcR * 2f, arcR * 2f)
            val col = accent.copy(alpha = if (isActive) alphaBase + 0.18f else alphaBase * 0.65f)
            for (start in listOf(0f, 180f)) {
                drawArc(
                    color = col,
                    startAngle = start + spin * speed,
                    sweepAngle = 70f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = (r * 0.025f).coerceAtLeast(1.4.dp.toPx()), cap = StrokeCap.Round),
                )
            }
        }

        // Subtle 12-line counter-rotating star behind the 3D core
        val starR = r * 0.50f
        rotate(degrees = -spin * 0.7f, pivot = c) {
            for (i in 0 until 12) {
                val a = Math.toRadians(i * 30.0)
                val b = Math.toRadians((i + 5) * 30.0)
                drawLine(
                    color = accent.copy(alpha = if (isActive) 0.28f else 0.12f),
                    start = Offset(cx + (starR * cos(a)).toFloat(), cy + (starR * sin(a)).toFloat()),
                    end = Offset(cx + (starR * cos(b)).toFloat(), cy + (starR * sin(b)).toFloat()),
                    strokeWidth = 1.dp.toPx(),
                )
            }
        }

        // Tactical corner targeting brackets ([  ])
        val arm = r * 0.17f
        val bracketColor = accent.copy(alpha = if (isActive) 0.75f else 0.38f)
        for (dx in listOf(-1f, 1f)) {
            for (dy in listOf(-1f, 1f)) {
                val p = Offset(cx + dx * r * 1.08f, cy + dy * r * 0.90f)
                drawLine(bracketColor, p, Offset(p.x - dx * arm, p.y), 2.dp.toPx())
                drawLine(bracketColor, p, Offset(p.x, p.y - dy * arm), 2.dp.toPx())
            }
        }
    }
}

@Composable
private fun TacticalTile(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (active) accent.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .height(62.dp)
            .border(
                width = 1.dp,
                color = if (active) accent else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SystemGaugePill(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    testTag: String? = null,
) {
    Surface(
        shape = CircleShape,
        color = accent.copy(alpha = 0.14f),
        modifier = Modifier
            .border(1.dp, accent.copy(alpha = 0.55f), CircleShape)
            .clickable(onClick = onClick)
            .let { if (testTag != null) it.testTag(testTag) else it },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = accent,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TelemetryPill(
    icon: ImageVector,
    label: String,
    accent: Color,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

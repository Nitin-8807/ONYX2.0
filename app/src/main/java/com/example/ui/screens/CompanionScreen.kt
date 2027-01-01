package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.WbSunny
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
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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

private val quickPrompts = listOf(
    "How to speed up 2GB RAM?",
    "Remember my focus time is 8 PM",
    "System diagnostics",
    "25 * 14 + 50",
    "100 km to miles",
    "Set timer 5 minutes",
    "Battery saving tips",
    "Open Wi-Fi",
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        // Top Onyx Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ONYX",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusDot(color = if (uiState.isStreaming) MaterialTheme.colorScheme.primary else EmeraldPulse)
                    Text(
                        text = buildString {
                            append(if (uiState.isStreaming) "Reasoning…" else "Online")
                            if (tel.localTime.isNotBlank()) append(" • ${tel.localTime}")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        tint = if (preferences.ttsEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onOpenLiveCall,
                    modifier = Modifier.testTag("live_call_button"),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Call,
                            contentDescription = stringResource(R.string.cd_live_call),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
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

        // Live Real Hardware Telemetry Strip
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
        ) {
            item {
                val awake = uiState.isAwakeActive
                val chipColor = when {
                    awake -> EmeraldPulse
                    preferences.wakeWordEnabled -> SolarAmber
                    else -> MaterialTheme.colorScheme.primary
                }
                Surface(
                    shape = CircleShape,
                    color = chipColor.copy(alpha = if (awake) 0.24f else 0.14f),
                    modifier = Modifier
                        .border(1.dp, chipColor.copy(alpha = 0.7f), CircleShape)
                        .clickable(onClick = onWakeOrSleepClick)
                        .testTag("telemetry_wake_chip"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = if (awake) Icons.Filled.NightsStay else Icons.Filled.WbSunny,
                            contentDescription = stringResource(if (awake) R.string.cd_sleep_onyx else R.string.cd_wake_onyx),
                            tint = chipColor,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = when {
                                awake -> "Awake • Tap Sleep"
                                preferences.wakeWordEnabled -> "Wake Listening"
                                else -> "Wake Onyx"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = chipColor,
                        )
                    }
                }
            }
            item {
                val running = uiState.isSystemOverlayRunning
                val floatColor = if (running) EmeraldPulse else MaterialTheme.colorScheme.tertiary
                Surface(
                    shape = CircleShape,
                    color = floatColor.copy(alpha = if (running) 0.24f else 0.14f),
                    modifier = Modifier
                        .border(1.dp, floatColor.copy(alpha = 0.7f), CircleShape)
                        .clickable(onClick = onToggleSystemOverlay)
                        .testTag("telemetry_float_overlay_chip"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.OpenInNew,
                            contentDescription = null,
                            tint = floatColor,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = if (running) "Orb ON (All Apps)" else "Float Over Apps",
                            style = MaterialTheme.typography.labelSmall,
                            color = floatColor,
                        )
                    }
                }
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
                    icon = Icons.Outlined.Storage,
                    label = "${"%.1f".format(tel.storageFreeGb)} GB",
                    accent = MaterialTheme.colorScheme.tertiary,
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
                    icon = Icons.Outlined.Wifi,
                    label = tel.networkType,
                    accent = if (tel.networkType == "Offline") SolarAmber else EmeraldPulse,
                )
            }
            item {
                Surface(
                    shape = CircleShape,
                    color = if (tel.isTorchOn) SolarAmber.copy(alpha = 0.24f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .border(
                            1.dp,
                            if (tel.isTorchOn) SolarAmber else MaterialTheme.colorScheme.outlineVariant,
                            CircleShape,
                        )
                        .clickable(onClick = onToggleTorch)
                        .testTag("telemetry_torch_chip"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = if (tel.isTorchOn) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                            contentDescription = stringResource(R.string.cd_toggle_torch),
                            tint = if (tel.isTorchOn) SolarAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = if (tel.isTorchOn) "Torch ON" else "Torch",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (tel.isTorchOn) SolarAmber else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        OfflineAiBanner(
            cloudAiMode = preferences.cloudAiMode,
            hasCustomKey = uiState.hasCustomApiKey,
        )
        Spacer(modifier = Modifier.height(12.dp))

        // Onyx 3D Core Hero Stage
        Card(
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, persona.accentColor.copy(alpha = 0.38f), RoundedCornerShape(28.dp)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp),
            ) {
                AsyncImage(
                    model = R.drawable.img_jarvis_backdrop_1798772484502,
                    contentDescription = stringResource(R.string.cd_jarvis_backdrop),
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(0.66f),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Transparent,
                                    MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.78f),
                                )
                            )
                        ),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f),
                    ) {
                        Text(
                            text = persona.badgeTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = persona.accentColor,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f),
                    ) {
                        Text(
                            text = uiState.lastIntentTag,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 18.dp, bottom = 50.dp, start = 4.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = { onStepCompanion(-1) },
                        modifier = Modifier.testTag("prev_companion_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_prev_companion),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    Companion3DAvatar(
                        persona = persona,
                        animationState = uiState.animationState,
                        modifier = Modifier
                            .weight(1f)
                            .height(160.dp),
                    )

                    IconButton(
                        onClick = { onStepCompanion(1) },
                        modifier = Modifier.testTag("next_companion_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = stringResource(R.string.cd_next_companion),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = 12.dp, start = 16.dp, end = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = persona.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = persona.materialNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CompanionPersona.entries.forEach { item ->
                            val selected = item == persona
                            Box(
                                modifier = Modifier
                                    .size(width = if (selected) 20.dp else 7.dp, height = 7.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) item.accentColor else MaterialTheme.colorScheme.outline)
                                    .clickable { onSelectCompanion(item) },
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Core state chips
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
        ) {
            items(CompanionAnimationState.entries) { state ->
                FilterChip(
                    selected = uiState.animationState == state,
                    onClick = { onSelectAnimationState(state) },
                    label = { Text(state.label, style = MaterialTheme.typography.labelLarge) },
                    modifier = Modifier.testTag("state_chip_${state.name.lowercase()}"),
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Onyx Neural Response & Reasoning Trace Card
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp)),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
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
                            tint = persona.accentColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (uiState.lastUserPrompt.isBlank()) "Onyx Neural Console" else "Active Response",
                            style = MaterialTheme.typography.titleSmall,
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
                            .clip(CircleShape),
                        color = persona.accentColor,
                    )
                }

                if (uiState.reasoningTrace.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(uiState.reasoningTrace) { step ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            ) {
                                Text(
                                    text = "${step.stage} • ${step.latencyMs}ms",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = persona.accentColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }

                if (uiState.lastUserPrompt.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "You: ${uiState.lastUserPrompt}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = uiState.streamingSpeech.ifBlank { persona.greeting },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                // Human approval gate for outbound/dialer actions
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

                // Real Android Action Execution Button
                uiState.pendingSystemAction?.let { action ->
                    val unlocked = !action.requiresConfirm || uiState.confirmApproved
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { onExecuteAction(action) },
                        enabled = unlocked,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = persona.accentColor,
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
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(uiState.parsedSteps) { step ->
                            DslTokenChip(
                                type = step.type,
                                isActive = step.index - 1 == uiState.activeStepIndex,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${uiState.parsedSteps.size} Line-DSL steps planned",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(
                            onClick = onOpenAutomate,
                            modifier = Modifier.testTag("open_automate_preview_button"),
                        ) {
                            Text("Visual Ink")
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // Compact Multi-turn Thread
        if (uiState.chatMessages.size > 2) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Recent Session Thread",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            uiState.chatMessages.takeLast(4).dropLast(2).forEach { msg ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (msg.isUser) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            else MaterialTheme.colorScheme.surfaceContainerLow
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = (if (msg.isUser) "You: " else "${msg.companionName}: ") + msg.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Quick Command Deck
        Text(
            text = "Instant Commands",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(quickPrompts) { prompt ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        .clickable { onSubmitPrompt(prompt) },
                ) {
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Voice & Text Composer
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
                placeholder = { Text(stringResource(R.string.voice_hint)) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedBorderColor = persona.accentColor,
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
                            tint = if (uiState.promptInput.isNotBlank()) persona.accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("prompt_input"),
            )

            Surface(
                shape = CircleShape,
                color = if (uiState.isListeningVoice) MaterialTheme.colorScheme.secondary else persona.accentColor,
                modifier = Modifier
                    .size(54.dp)
                    .clickable(onClick = onVoiceButtonClick)
                    .testTag("mic_command_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Mic,
                        contentDescription = stringResource(R.string.cd_mic_button),
                        tint = Color(0xFF050B14),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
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
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

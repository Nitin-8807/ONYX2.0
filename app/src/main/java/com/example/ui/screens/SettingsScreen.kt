package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.Assistant
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Hearing
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.accessibility.AccessibilityHelper
import com.example.core.accessibility.OnyxFormProfile
import com.example.core.audio.VoskModelLang
import com.example.core.engine.BrainRamProfile
import com.example.core.model.CompanionPersona
import com.example.core.model.VisualInkStyle
import com.example.core.overlay.SystemOverlayHelper
import com.example.data.local.CloudAiMode
import com.example.data.local.UserPreferences
import com.example.ui.JarvisUiState
import com.example.ui.theme.CoralFlare
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.SolarAmber

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: JarvisUiState,
    preferences: UserPreferences,
    onSelectBrainProfile: (BrainRamProfile) -> Unit,
    onCompactBrainHeap: () -> Unit,
    onTeachFact: (String, String) -> Unit,
    onSelectCompanion: (CompanionPersona) -> Unit,
    onSelectInkStyle: (VisualInkStyle) -> Unit,
    onToggleBadges: (Boolean) -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onTestVoice: () -> Unit,
    onClearAllLogs: () -> Unit,
    onClearLearnedFacts: () -> Unit,
    onSelectCloudAiMode: (CloudAiMode) -> Unit,
    onSaveCustomApiKey: (String) -> Unit,
    onClearCustomApiKey: () -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onSaveWakePhrase: (String) -> Unit,
    onToggleFloatingChat: (Boolean) -> Unit,
    onWakeOrSleepClick: () -> Unit,
    onOpenDefaultAssistantSettings: () -> Unit,
    onToggleSystemOverlay: () -> Unit,
    onGrantAllPermissions: () -> Unit,
    onSelectVoskModelLang: (VoskModelLang) -> Unit,
    onDownloadVoskModel: (VoskModelLang) -> Unit,
    onDeleteVoskModel: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onToggleScreenNumbers: () -> Unit,
    onRunQuickScreenCommand: (String) -> Unit,
    onSaveFormProfile: (OnyxFormProfile) -> Unit,
    onClearFormProfile: () -> Unit,
    onToggleProactiveWatch: (Boolean) -> Unit,
    onOpenBatterySettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val stats = uiState.brainStats
    val heapFraction = (stats.appHeapUsedMb / stats.appHeapMaxMb).coerceIn(0.02f, 1f)

    var showTeachDialog by remember { mutableStateOf(false) }
    var showClearLogsDialog by remember { mutableStateOf(false) }
    var showClearFactsDialog by remember { mutableStateOf(false) }
    var showRemoveKeyDialog by remember { mutableStateOf(false) }
    var showDeleteVoskDialog by remember { mutableStateOf(false) }
    var showAccessibilityDisclosure by remember { mutableStateOf(false) }
    var showFormProfileDialog by remember { mutableStateOf(false) }
    var newTopic by remember { mutableStateOf("") }
    var newFact by remember { mutableStateOf("") }
    var apiKeyDraft by remember { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }
    var wakePhraseDraft by remember(preferences.wakePhrase) { mutableStateOf(preferences.wakePhrase) }
    val selectedVoskLang = VoskModelLang.fromStored(preferences.voskModelLang)
    val formProfile = preferences.toFormProfile()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Offline Local Brain, 3D core, voice, and privacy controls",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(14.dp))

        // 1. Offline Local Brain & Low-RAM Control Card
        SettingsSectionCard(
            icon = Icons.Outlined.Memory,
            title = "Offline Local Brain (1–2 GB RAM)",
            accent = MaterialTheme.colorScheme.primary,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Active Mode: ${stats.effectiveModeLabel}",
                    style = MaterialTheme.typography.labelLarge,
                    color = EmeraldPulse,
                )
                Text(
                    text = "${"%.1f".format(stats.appHeapUsedMb)} / ${"%.0f".format(stats.appHeapMaxMb)} MB",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { heapFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
                color = if (heapFraction < 0.7f) EmeraldPulse else SolarAmber,
            )
            Spacer(modifier = Modifier.height(12.dp))

            // Profile chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BrainRamProfile.entries.forEach { profile ->
                    FilterChip(
                        selected = preferences.brainRamProfile == profile,
                        onClick = { onSelectBrainProfile(profile) },
                        label = {
                            Text(
                                text = profile.label,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("brain_profile_${profile.name.lowercase()}"),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatChip(
                    label = "Built-in Topics",
                    value = stats.knowledgeEntries.toString(),
                    modifier = Modifier.weight(1f),
                )
                StatChip(
                    label = "Learned Facts",
                    value = stats.learnedFactsCount.toString(),
                    modifier = Modifier.weight(1f),
                )
                StatChip(
                    label = "Context",
                    value = "${stats.contextWindowTurns} turns",
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { showTeachDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_teach_fact_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Teach Fact")
                }
                OutlinedButton(
                    onClick = onCompactBrainHeap,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_compact_ram_button"),
                ) {
                    Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Free RAM")
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 1b. Wake Word, Active-Until-Sleep, Floating 3D Chat & Default Assistant
        SettingsSectionCard(
            icon = Icons.Outlined.Hearing,
            title = "Wake Word & Default Assistant",
            accent = if (uiState.isAwakeActive) EmeraldPulse else MaterialTheme.colorScheme.primary,
        ) {
            SettingsToggleRow(
                title = "Hands-Free Wake Word",
                subtitle = "Listen for \"${preferences.wakePhrase}\" while Onyx is open",
                checked = preferences.wakeWordEnabled,
                onCheckedChange = onToggleWakeWord,
                testTag = "settings_wake_word_switch",
            )
            Spacer(modifier = Modifier.height(8.dp))
            SettingsToggleRow(
                title = "Floating 3D Orb & Chat Box",
                subtitle = "Keep draggable 3D chat orb across all tabs",
                checked = preferences.floatingChatEnabled,
                onCheckedChange = onToggleFloatingChat,
                testTag = "settings_floating_chat_switch",
            )
            Spacer(modifier = Modifier.height(10.dp))

            // Offline Vosk Silent Engine (Zero Beep)
            val voskAccent = if (uiState.voskModelInstalled) EmeraldPulse else SolarAmber
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(1.dp, voskAccent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                    .padding(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.GraphicEq,
                            contentDescription = null,
                            tint = voskAccent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Vosk Offline Engine",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = voskAccent.copy(alpha = 0.16f),
                    ) {
                        Text(
                            text = if (uiState.voskModelInstalled) "Silent ✓" else "Fallback",
                            style = MaterialTheme.typography.labelSmall,
                            color = voskAccent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            maxLines = 1,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (uiState.voskModelInstalled) {
                        "Installed: ${uiState.voskInstalledLangLabel ?: "Ready"} • Silent offline listening (Indian EN ~36 MB works best for Hinglish)."
                    } else {
                        "Download once (~36–42 MB) to stop Android mic beeps. Pick Indian EN for Hinglish & Indian accent."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    VoskModelLang.entries.forEach { lang ->
                        FilterChip(
                            selected = selectedVoskLang == lang,
                            onClick = { onSelectVoskModelLang(lang) },
                            enabled = !uiState.isVoskDownloading,
                            label = {
                                Text(
                                    text = "${lang.label} (${lang.sizeLabel})",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                )
                            },
                            modifier = Modifier.testTag("vosk_lang_${lang.name.lowercase()}"),
                        )
                    }
                }
                if (uiState.isVoskDownloading) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { (uiState.voskDownloadProgress / 100f).coerceIn(0.02f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                        color = EmeraldPulse,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Downloading & verifying ${selectedVoskLang.label} model… ${uiState.voskDownloadProgress}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldPulse,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { onDownloadVoskModel(selectedVoskLang) },
                        enabled = !uiState.isVoskDownloading,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_download_vosk_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                uiState.isVoskDownloading -> "Downloading…"
                                uiState.voskModelInstalled -> "Install ${selectedVoskLang.label}"
                                else -> "Download (No Beep)"
                            },
                            maxLines = 1,
                        )
                    }
                    if (uiState.voskModelInstalled) {
                        OutlinedButton(
                            onClick = { showDeleteVoskDialog = true },
                            enabled = !uiState.isVoskDownloading,
                            modifier = Modifier.testTag("settings_delete_vosk_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(R.string.cd_delete_item),
                                tint = CoralFlare,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = wakePhraseDraft,
                    onValueChange = { wakePhraseDraft = it },
                    label = { Text("Wake Phrase") },
                    placeholder = { Text("hey onyx") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_wake_phrase_input"),
                )
                Button(
                    onClick = { onSaveWakePhrase(wakePhraseDraft) },
                    modifier = Modifier.testTag("settings_save_wake_phrase_button"),
                ) {
                    Text("Save")
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onWakeOrSleepClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_wake_sleep_button"),
                ) {
                    Icon(
                        imageVector = if (uiState.isAwakeActive) Icons.Filled.NightsStay else Icons.Filled.WbSunny,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (uiState.isAwakeActive) "Sleep Now" else "Wake Now")
                }
                OutlinedButton(
                    onClick = onOpenDefaultAssistantSettings,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_default_assistant_button"),
                ) {
                    Icon(Icons.Outlined.Assistant, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (uiState.isDefaultAssistant) "Default ✓" else "Set Default")
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onToggleSystemOverlay,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_system_overlay_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Assistant,
                    contentDescription = null,
                    tint = if (uiState.isSystemOverlayRunning) EmeraldPulse else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = when {
                        uiState.isSystemOverlayRunning -> "Stop Orb Over Other Apps"
                        uiState.hasOverlayPermission -> "Show 3D Orb Over Other Apps"
                        else -> "Allow & Float Orb Over Other Apps"
                    }
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PermissionMiniChip("Mic", uiState.hasMicPermission, Modifier.weight(1f))
                PermissionMiniChip("Alerts", uiState.hasNotificationPermission, Modifier.weight(1f))
                PermissionMiniChip("Overlay", uiState.hasOverlayPermission, Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PermissionMiniChip("Assist", uiState.isDefaultAssistant, Modifier.weight(1f))
                PermissionMiniChip("Screen", uiState.isAccessibilityEnabled, Modifier.weight(1f))
                PermissionMiniChip("Battery", uiState.hasBatteryUnrestricted, Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(8.dp))
            val allGranted = uiState.hasMicPermission &&
                uiState.hasNotificationPermission &&
                uiState.hasOverlayPermission &&
                uiState.isDefaultAssistant &&
                uiState.isAccessibilityEnabled &&
                uiState.hasBatteryUnrestricted
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onGrantAllPermissions,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_grant_all_permissions_button"),
                ) {
                    Icon(
                        imageVector = if (allGranted) Icons.Filled.Check else Icons.Outlined.Shield,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (allGranted) "All Ready ✓" else "Grant All", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onOpenBatterySettings,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_battery_unrestricted_button"),
                ) {
                    Text(
                        text = if (uiState.hasBatteryUnrestricted) "Battery OK ✓" else "No Kill Mode",
                        maxLines = 1,
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = when {
                    allGranted ->
                        "All 6 background & live-control permissions active. Calling/SMS use safe Dialer & SMS Composer (requires your tap)."
                    uiState.isSystemOverlayRunning ->
                        "Floating 3D Orb is live on top of all apps. Enable Screen + Battery so Android doesn't pause Jarvis."
                    uiState.isAwakeActive ->
                        "Active Mode ON: screen stays awake and listening until you say \"sleep\" or \"so jao\"."
                    else ->
                        "Tap Grant All to step through Mic, Alerts, Overlay, Screen Control, Battery No-Kill, and Default Assistant."
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (allGranted || uiState.isSystemOverlayRunning || uiState.isAwakeActive) {
                    EmeraldPulse
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 1c. Live Screen Control (Jarvis / Sky Accessibility)
        val localCtx = LocalContext.current
        val a11yStoppedByOs = remember(uiState.isAccessibilityEnabled, uiState.liveScreenNodeCount) {
            AccessibilityHelper.isSettingEnabledButStopped(localCtx)
        }
        val a11yAccent = when {
            uiState.isAccessibilityEnabled && !a11yStoppedByOs -> EmeraldPulse
            else -> SolarAmber
        }
        SettingsSectionCard(
            icon = Icons.Outlined.TouchApp,
            title = "Live Screen Control (Jarvis / Sky)",
            accent = a11yAccent,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = when {
                        a11yStoppedByOs -> "Toggled ON • Paused by battery saver"
                        uiState.isAccessibilityEnabled -> "Active • ${uiState.liveScreenNodeCount} items indexed"
                        else -> "Accessibility Service: Off"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = a11yAccent,
                )
                if (uiState.isAccessibilityEnabled && uiState.liveScreenPackage.isNotBlank()) {
                    Text(
                        text = uiState.liveScreenPackage.substringAfterLast('.'),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (a11yStoppedByOs) {
                    "Your phone stopped Onyx in background. Tap Auto-Start & App Info below: set Battery to Unrestricted, turn OFF 'Pause app activity if unused', then toggle Accessibility OFF→ON once."
                } else {
                    "Control any app by voice: numbered badges (#1, #2...), tap, scroll, type, split screen, and hands-free 'Yes/Haan' voice approval. Keep Auto-Start ON so your phone doesn't turn it off."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { SystemOverlayHelper.openOemAutostartSettings(localCtx) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_oem_autostart_button"),
                ) {
                    Text("Auto-Start", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { SystemOverlayHelper.openAppInfoSettings(localCtx) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_app_info_button"),
                ) {
                    Text("App Info", maxLines = 1)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            SettingsToggleRow(
                title = "Proactive Jarvis Watch",
                subtitle = "Safely watch screens & suggest help (Skip Ad, Fill Form, Read Page). Pauses on banking/finance apps.",
                checked = preferences.proactiveScreenAssist,
                onCheckedChange = onToggleProactiveWatch,
                testTag = "settings_proactive_watch_switch",
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { showAccessibilityDisclosure = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_accessibility_button"),
                ) {
                    Icon(
                        imageVector = if (uiState.isAccessibilityEnabled) Icons.Filled.Check else Icons.Outlined.TouchApp,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (uiState.isAccessibilityEnabled) "Enabled ✓" else "Enable Control",
                        maxLines = 1,
                    )
                }
                OutlinedButton(
                    onClick = onToggleScreenNumbers,
                    enabled = uiState.isAccessibilityEnabled,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_screen_numbers_button"),
                ) {
                    Text(
                        text = if (uiState.isScreenNumbersVisible) "Hide Numbers" else "Show Numbers",
                        maxLines = 1,
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    "Read" to "read screen",
                    "Back" to "back",
                    "Home" to "home",
                    "Scroll ↓" to "scroll down",
                ).forEach { (label, cmd) ->
                    FilterChip(
                        selected = false,
                        onClick = { onRunQuickScreenCommand(cmd) },
                        enabled = uiState.isAccessibilityEnabled,
                        label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Voice: \"show numbers\" • \"tap 3\" • \"scroll down\" • \"back\" • \"read screen\" • \"type hello\". Passwords are skipped; Pay/Send/Delete need manual tap.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 1d. Form Autofill Profile & Quick Portals (YouTube, Browser, Aadhaar, DigiLocker)
        SettingsSectionCard(
            icon = Icons.Outlined.Public,
            title = "Form Profile & Quick Portals",
            accent = if (formProfile.hasAnyField()) EmeraldPulse else MaterialTheme.colorScheme.primary,
        ) {
            Text(
                text = if (formProfile.hasAnyField()) {
                    "Saved locally: ${formProfile.filledCount()} non-sensitive field(s) ready for \"fill form\" / \"form bharo\"."
                } else {
                    "Save basic details (Name, Email, Phone, Address) for safe voice form filling. Aadhaar/PAN/OTP/passwords are NEVER saved."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { showFormProfileDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_edit_form_profile_button"),
                ) {
                    Text(if (formProfile.hasAnyField()) "Edit Form Profile" else "Add Form Profile", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { onRunQuickScreenCommand("fill form") },
                    enabled = uiState.isAccessibilityEnabled && formProfile.hasAnyField(),
                    modifier = Modifier.testTag("settings_fill_form_button"),
                ) {
                    Text("Fill Now", maxLines = 1)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Quick Voice Launchers",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    "YouTube" to "open youtube",
                    "Browser" to "open browser",
                    "myAadhaar" to "aadhaar download",
                    "DigiLocker" to "open digilocker",
                ).forEach { (label, cmd) ->
                    FilterChip(
                        selected = false,
                        onClick = { onRunQuickScreenCommand(cmd) },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Try: \"play lo-fi on youtube\" • \"skip ad\" • \"pause\" • \"open amazon.in\" • \"aadhaar download\" (official UIDAI HTTPS only; enter Aadhaar/CAPTCHA/OTP manually).",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 2. Appearance & Core Card
        SettingsSectionCard(
            icon = Icons.Outlined.Palette,
            title = "Appearance & Visual Core",
            accent = MaterialTheme.colorScheme.tertiary,
        ) {
            SettingsToggleRow(
                title = "Obsidian Dark Theme",
                subtitle = "Switch between dark cockpit and light ceramic",
                checked = preferences.darkTheme,
                onCheckedChange = onToggleDarkTheme,
                testTag = "settings_theme_switch",
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Active 3D Core",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 2.dp),
            ) {
                items(CompanionPersona.entries) { persona ->
                    val selected = preferences.selectedCompanion == persona
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) persona.accentColor.copy(alpha = 0.22f)
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) persona.accentColor else MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(14.dp),
                            )
                            .clickable { onSelectCompanion(persona) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(persona.accentColor),
                            )
                            Text(
                                text = persona.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = persona.accentColor,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Visual Ink Stroke",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(VisualInkStyle.entries) { style ->
                    FilterChip(
                        selected = preferences.visualInkStyle == style,
                        onClick = { onSelectInkStyle(style) },
                        label = { Text(style.label) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            SettingsToggleRow(
                title = "Numeric Overlay Badges",
                subtitle = "Show 1..10 labels in Visual Ink preview",
                checked = preferences.showNumericBadges,
                onCheckedChange = onToggleBadges,
                testTag = "settings_badges_switch",
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 3. Voice & Audio Card
        SettingsSectionCard(
            icon = Icons.Outlined.RecordVoiceOver,
            title = "Voice & Speech",
            accent = MaterialTheme.colorScheme.secondary,
        ) {
            SettingsToggleRow(
                title = "Spoken Replies (On-Device TTS)",
                subtitle = "Speak Onyx answers aloud automatically",
                checked = preferences.ttsEnabled,
                onCheckedChange = onToggleTts,
                testTag = "settings_tts_switch",
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Voice Rate: ${"%.1f".format(preferences.speechRate)}x",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                TextButton(
                    onClick = onTestVoice,
                    modifier = Modifier.testTag("settings_test_voice_button"),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Test Voice")
                }
            }
            Slider(
                value = preferences.speechRate,
                onValueChange = onSpeechRateChange,
                valueRange = 0.6f..1.6f,
                modifier = Modifier.testTag("speech_rate_slider"),
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 4. Safety, Privacy & Storage
        SettingsSectionCard(
            icon = Icons.Outlined.Shield,
            title = "Privacy & Storage",
            accent = EmeraldPulse,
        ) {
            Text(
                text = "Local-only storage • Auto-backup disabled • Cleartext HTTP blocked • Calling & SMS use safe Dialer/Composer intents (no silent calls or SMS) • Sensitive OTP/PIN/card/Aadhaar fields never saved.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { showClearFactsDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_clear_facts_button"),
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, tint = SolarAmber, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Clear Facts")
                }
                OutlinedButton(
                    onClick = { showClearLogsDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_clear_logs_button"),
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, tint = CoralFlare, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Clear Logs")
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 5. Dual Cloud Gemini Provider & API Key Manager
        val cloudAccent = when (preferences.cloudAiMode) {
            CloudAiMode.FIREBASE_AI_LOGIC -> EmeraldPulse
            CloudAiMode.CUSTOM_API_KEY -> if (uiState.hasCustomApiKey) EmeraldPulse else SolarAmber
            CloudAiMode.OFFLINE_ONLY -> SolarAmber
        }
        val cloudIcon = when (preferences.cloudAiMode) {
            CloudAiMode.FIREBASE_AI_LOGIC -> Icons.Outlined.CloudDone
            CloudAiMode.CUSTOM_API_KEY -> Icons.Outlined.Key
            CloudAiMode.OFFLINE_ONLY -> Icons.Outlined.CloudOff
        }
        SettingsSectionCard(
            icon = cloudIcon,
            title = "Cloud Gemini & API Key",
            accent = cloudAccent,
        ) {
            Text(
                text = "Local commands and your 1–2 GB Local Brain always run offline first. Choose how Onyx answers open-ended questions:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CloudAiMode.entries.forEach { mode ->
                    FilterChip(
                        selected = preferences.cloudAiMode == mode,
                        onClick = { onSelectCloudAiMode(mode) },
                        label = {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("cloud_mode_${mode.name.lowercase()}"),
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            val statusSummary = when (preferences.cloudAiMode) {
                CloudAiMode.FIREBASE_AI_LOGIC ->
                    "Active: Firebase AI Logic (ready — no API key needed)."
                CloudAiMode.CUSTOM_API_KEY ->
                    if (uiState.hasCustomApiKey) {
                        "Active: Custom API Key (${uiState.maskedCustomApiKey ?: "Saved"})."
                    } else {
                        "Custom Key selected — paste your Gemini API key below to connect."
                    }
                CloudAiMode.OFFLINE_ONLY ->
                    "Active: Offline Only — no internet calls will be made."
            }
            Text(
                text = statusSummary,
                style = MaterialTheme.typography.labelLarge,
                color = cloudAccent,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Optional: Your Gemini API Key",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (uiState.hasCustomApiKey) {
                    "Saved encrypted on this device: ${uiState.maskedCustomApiKey}. Paste a new key below to replace it."
                } else {
                    "Paste your Gemini API key here if you prefer using your own key instead of Firebase AI Logic."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = apiKeyDraft,
                onValueChange = { apiKeyDraft = it },
                label = { Text("Gemini API Key") },
                placeholder = { Text("Paste key…") },
                singleLine = true,
                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(
                        onClick = { showApiKey = !showApiKey },
                        modifier = Modifier.testTag("toggle_api_key_visibility"),
                    ) {
                        Icon(
                            imageVector = if (showApiKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = stringResource(R.string.cd_toggle_key_visibility),
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_api_key_input"),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        onSaveCustomApiKey(apiKeyDraft)
                        apiKeyDraft = ""
                        showApiKey = false
                    },
                    enabled = apiKeyDraft.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("save_api_key_button"),
                ) {
                    Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save Key")
                }
                OutlinedButton(
                    onClick = { showRemoveKeyDialog = true },
                    enabled = uiState.hasCustomApiKey,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("remove_api_key_button"),
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, tint = CoralFlare, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Remove")
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Encrypted with Android Keystore on this device, excluded from backups, and never logged. Only sent over HTTPS when Custom Key mode is active.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(20.dp))
    }

    if (showTeachDialog) {
        AlertDialog(
            onDismissRequest = { showTeachDialog = false },
            title = { Text("Teach Local Brain") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newTopic,
                        onValueChange = { newTopic = it },
                        label = { Text("Topic (e.g. Study time)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newFact,
                        onValueChange = { newFact = it },
                        label = { Text("Fact to remember offline") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newTopic.isNotBlank() && newFact.isNotBlank()) {
                            onTeachFact(newTopic, newFact)
                            newTopic = ""
                            newFact = ""
                            showTeachDialog = false
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showTeachDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showClearLogsDialog) {
        AlertDialog(
            onDismissRequest = { showClearLogsDialog = false },
            title = { Text("Clear conversation logs?") },
            text = { Text("This deletes saved conversation entries stored on this device.") },
            confirmButton = {
                TextButton(onClick = { onClearAllLogs(); showClearLogsDialog = false }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { showClearLogsDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showClearFactsDialog) {
        AlertDialog(
            onDismissRequest = { showClearFactsDialog = false },
            title = { Text("Clear learned facts?") },
            text = { Text("This removes custom facts you taught Onyx's local brain.") },
            confirmButton = {
                TextButton(onClick = { onClearLearnedFacts(); showClearFactsDialog = false }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { showClearFactsDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showRemoveKeyDialog) {
        AlertDialog(
            onDismissRequest = { showRemoveKeyDialog = false },
            title = { Text("Remove saved API key?") },
            text = { Text("Your encrypted custom Gemini API key will be erased from this device. Firebase AI Logic stays available with no key needed.") },
            confirmButton = {
                TextButton(onClick = { onClearCustomApiKey(); showRemoveKeyDialog = false }) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveKeyDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showDeleteVoskDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteVoskDialog = false },
            title = { Text("Remove Vosk offline model?") },
            text = { Text("This frees ~40 MB of app storage. Wake Word will fall back to Android speech recognition until you download it again.") },
            confirmButton = {
                TextButton(onClick = { onDeleteVoskModel(); showDeleteVoskDialog = false }) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteVoskDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showAccessibilityDisclosure) {
        AlertDialog(
            onDismissRequest = { showAccessibilityDisclosure = false },
            title = { Text("Enable Live Screen Control") },
            text = {
                Text(
                    "Onyx uses Android's Accessibility Service only when you trigger a live screen command:\n\n" +
                        "• Reads visible button labels & positions to draw numbered badges and summarize the screen.\n" +
                        "• Performs taps, scrolls, text entry, and Back/Home/Recents when you ask.\n" +
                        "• Password fields are always skipped and never read or saved.\n" +
                        "• Sensitive buttons (Pay, Send, Delete, Transfer) are never auto-tapped."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showAccessibilityDisclosure = false
                        onOpenAccessibilitySettings()
                    }
                ) { Text("Open Accessibility") }
            },
            dismissButton = {
                TextButton(onClick = { showAccessibilityDisclosure = false }) { Text("Cancel") }
            },
        )
    }

    if (showFormProfileDialog) {
        var nameDraft by remember(formProfile) { mutableStateOf(formProfile.fullName) }
        var emailDraft by remember(formProfile) { mutableStateOf(formProfile.email) }
        var phoneDraft by remember(formProfile) { mutableStateOf(formProfile.phone) }
        var cityDraft by remember(formProfile) { mutableStateOf(formProfile.city) }
        var stateDraft by remember(formProfile) { mutableStateOf(formProfile.state) }
        var pinDraft by remember(formProfile) { mutableStateOf(formProfile.pincode) }
        var addressDraft by remember(formProfile) { mutableStateOf(formProfile.address) }

        AlertDialog(
            onDismissRequest = { showFormProfileDialog = false },
            title = { Text("Non-Sensitive Form Profile") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Stored only on this device for \"fill form\". Do NOT enter Aadhaar, PAN, OTP, password, or bank/card details here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SolarAmber,
                    )
                    OutlinedTextField(value = nameDraft, onValueChange = { nameDraft = it }, label = { Text("Full Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = emailDraft, onValueChange = { emailDraft = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phoneDraft, onValueChange = { phoneDraft = it }, label = { Text("Phone / Mobile") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = cityDraft, onValueChange = { cityDraft = it }, label = { Text("City") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = stateDraft, onValueChange = { stateDraft = it }, label = { Text("State") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pinDraft, onValueChange = { pinDraft = it }, label = { Text("Pincode") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = addressDraft, onValueChange = { addressDraft = it }, label = { Text("Address") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveFormProfile(
                            OnyxFormProfile(
                                fullName = nameDraft,
                                email = emailDraft,
                                phone = phoneDraft,
                                city = cityDraft,
                                state = stateDraft,
                                pincode = pinDraft,
                                address = addressDraft,
                            )
                        )
                        showFormProfileDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                Row {
                    if (formProfile.hasAnyField()) {
                        TextButton(
                            onClick = {
                                onClearFormProfile()
                                showFormProfileDialog = false
                            }
                        ) { Text("Clear", color = CoralFlare) }
                    }
                    TextButton(onClick = { showFormProfileDialog = false }) { Text("Cancel") }
                }
            },
        )
    }
}

@Composable
private fun SettingsSectionCard(
    icon: ImageVector,
    title: String,
    accent: Color,
    content: @Composable () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp)),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun StatChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Text(value, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}

@Composable
private fun PermissionMiniChip(
    label: String,
    granted: Boolean,
    modifier: Modifier = Modifier,
) {
    val tint = if (granted) EmeraldPulse else SolarAmber
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.14f))
            .border(1.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (granted) "✓ $label" else "• $label",
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
        )
    }
}

package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.VisualInkStyle
import com.example.data.local.UserPreferences
import com.example.ui.JarvisUiState
import com.example.ui.components.DslTokenChip
import com.example.ui.components.OfflineAiBanner
import com.example.ui.components.VisualInkCanvas
import com.example.ui.theme.CoralFlare

@Composable
fun AutomateScreen(
    uiState: JarvisUiState,
    preferences: UserPreferences,
    onPlayPlan: () -> Unit,
    onStepPlan: () -> Unit,
    onResetPlan: () -> Unit,
    onSelectBadge: (Int) -> Unit,
    onSelectInkStyle: (VisualInkStyle) -> Unit,
    onToggleBadges: (Boolean) -> Unit,
    onSaveMacro: (String) -> Unit,
    onApproveConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    var showSaveDialog by remember { mutableStateOf(false) }
    var macroTitle by remember { mutableStateOf("") }

    val activeStep = uiState.parsedSteps.getOrNull(uiState.activeStepIndex)
    val selectedElement = uiState.screenElements.firstOrNull { it.badgeNumber == uiState.selectedBadgeNumber }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Visual Ink & Line-DSL",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "3-pass contrast-safe Bézier overlay with normalized (0..1000) targeting",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(10.dp))
        OfflineAiBanner(
            cloudAiMode = preferences.cloudAiMode,
            hasCustomKey = uiState.hasCustomApiKey,
        )
        Spacer(modifier = Modifier.height(14.dp))

        // Interactive phone simulation overlay canvas
        VisualInkCanvas(
            elements = uiState.screenElements,
            activeStep = activeStep,
            selectedBadgeNumber = uiState.selectedBadgeNumber,
            inkStyle = preferences.visualInkStyle,
            showBadges = preferences.showNumericBadges,
            onBadgeClick = { element -> onSelectBadge(element.badgeNumber) },
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .testTag("visual_ink_canvas"),
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Selected normalized coordinate readout
        selectedElement?.let { el ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "#${el.badgeNumber} • ${el.label}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = el.category + if (el.isSensitive) " • Masked by Safety Floor" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (el.isSensitive) CoralFlare else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "(${el.normX}, ${el.normY})",
                    style = MaterialTheme.typography.labelMedium,
                    color = preferences.visualInkStyle.coreColor,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Ink style selector + badges toggle
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
        ) {
            items(VisualInkStyle.entries) { style ->
                FilterChip(
                    selected = preferences.visualInkStyle == style,
                    onClick = { onSelectInkStyle(style) },
                    label = { Text(style.label, style = MaterialTheme.typography.labelLarge) },
                    modifier = Modifier.testTag("ink_style_${style.name.lowercase()}"),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Show numbered badges (1..10)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Switch(
                checked = preferences.showNumericBadges,
                onCheckedChange = onToggleBadges,
                modifier = Modifier.testTag("toggle_badges_switch"),
            )
        }

        // Playback controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Button(
                onClick = onPlayPlan,
                enabled = uiState.parsedSteps.isNotEmpty() && !uiState.isPlayingPlan,
                modifier = Modifier.testTag("play_plan_button"),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.cd_play_plan), modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (uiState.isPlayingPlan) "Running…" else "Play Plan")
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onStepPlan,
                    enabled = uiState.parsedSteps.isNotEmpty(),
                    modifier = Modifier.testTag("step_plan_button"),
                ) {
                    Icon(Icons.Filled.SkipNext, contentDescription = stringResource(R.string.cd_step_plan))
                }
                IconButton(
                    onClick = onResetPlan,
                    enabled = uiState.parsedSteps.isNotEmpty(),
                    modifier = Modifier.testTag("reset_plan_button"),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.cd_reset_plan))
                }
                IconButton(
                    onClick = { showSaveDialog = true },
                    enabled = uiState.streamingDslRaw.isNotBlank(),
                    modifier = Modifier.testTag("save_macro_button"),
                ) {
                    Icon(Icons.Filled.BookmarkAdd, contentDescription = "Save as macro")
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Line-DSL execution timeline
        Text(
            text = "Line-DSL Execution Plan",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(8.dp))

        uiState.parsedSteps.forEachIndexed { idx, step ->
            val isActive = idx == uiState.activeStepIndex
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isActive) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .border(
                        width = if (isActive) 1.5.dp else 1.dp,
                        color = if (isActive) preferences.visualInkStyle.coreColor else MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(16.dp),
                    )
                    .clickable { step.badgeNumber?.let(onSelectBadge) },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DslTokenChip(type = step.type, isActive = isActive)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = step.target.ifBlank { step.rawLine },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Step ${step.index} • (${step.normX}, ${step.normY})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (step.requiresHumanConfirm && !uiState.confirmApproved) {
                        TextButton(onClick = onApproveConfirm) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("OK")
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Save Line-DSL Macro") },
            text = {
                OutlinedTextField(
                    value = macroTitle,
                    onValueChange = { macroTitle = it },
                    label = { Text("Macro title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (macroTitle.isNotBlank()) {
                            onSaveMacro(macroTitle)
                            macroTitle = ""
                            showSaveDialog = false
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("Cancel") }
            },
        )
    }
}

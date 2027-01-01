package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.CompanionAnimationState
import com.example.core.model.CompanionPersona
import com.example.core.model.OnyxChatMessage
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.SolarAmber
import kotlin.math.roundToInt

/**
 * Draggable Floating 3D Onyx Orb + Expandable Live Chat Box.
 *
 * - Collapsed: floats neatly over any screen inside Onyx so you can drag or tap it anytime.
 * - Expanded: shows the animated 3D core header, live chat thread, hands-free partial transcript,
 *   Wake/Sleep toggle (stays active on screen until user says "sleep"), and compact message box.
 */
@Composable
fun FloatingOnyxChatOverlay(
    persona: CompanionPersona,
    animationState: CompanionAnimationState,
    messages: List<OnyxChatMessage>,
    streamingSpeech: String,
    isStreaming: Boolean,
    isExpanded: Boolean,
    isAwakeActive: Boolean,
    isWakeListening: Boolean,
    wakeWordEnabled: Boolean,
    wakePhrase: String,
    livePartialTranscript: String,
    onToggleExpanded: (Boolean) -> Unit,
    onWakeOrSleepClick: () -> Unit,
    onMicClick: () -> Unit,
    onSendMessage: (String) -> Unit,
    showCollapsedOrb: Boolean = true,
    modifier: Modifier = Modifier,
) {
    if (isExpanded) {
        BackHandler { onToggleExpanded(false) }
    }

    var inputText by remember { mutableStateOf("") }
    var offsetX by remember { mutableFloatStateOf(-1f) }
    var offsetY by remember { mutableFloatStateOf(-1f) }

    val density = LocalDensity.current
    val ringColor = when {
        isAwakeActive -> EmeraldPulse
        isWakeListening || wakeWordEnabled -> SolarAmber
        else -> persona.accentColor
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val orbSizePx = with(density) { 48.dp.toPx() }
        val marginPx = with(density) { 12.dp.toPx() }
        val bottomReservePx = with(density) { 92.dp.toPx() }

        // Default position: bottom-right above navigation bar
        val resolvedX = if (offsetX < 0f) {
            (maxWidthPx - orbSizePx - marginPx).coerceAtLeast(marginPx)
        } else {
            offsetX.coerceIn(marginPx, (maxWidthPx - orbSizePx - marginPx).coerceAtLeast(marginPx))
        }
        val resolvedY = if (offsetY < 0f) {
            (maxHeightPx - orbSizePx - bottomReservePx).coerceAtLeast(marginPx)
        } else {
            offsetY.coerceIn(marginPx, (maxHeightPx - orbSizePx - bottomReservePx).coerceAtLeast(marginPx))
        }

        // Expanded Floating 3D Chat Box
        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn() + scaleIn(initialScale = 0.88f),
            exit = fadeOut() + scaleOut(targetScale = 0.88f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 12.dp, vertical = 88.dp),
        ) {
            val listState = rememberLazyListState()
            LaunchedEffect(messages.size, streamingSpeech, isStreaming) {
                val target = messages.size + if (isStreaming && streamingSpeech.isNotBlank()) 1 else 0
                if (target > 0) {
                    runCatching { listState.animateScrollToItem((target - 1).coerceAtLeast(0)) }
                }
            }

            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.84f),
                tonalElevation = 8.dp,
                shadowElevation = 12.dp,
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .heightIn(min = 260.dp, max = 440.dp)
                    .border(
                        width = 1.4.dp,
                        brush = Brush.linearGradient(
                            listOf(ringColor.copy(alpha = 0.85f), persona.accentColor.copy(alpha = 0.35f))
                        ),
                        shape = RoundedCornerShape(26.dp),
                    )
                    .testTag("floating_3d_chat_box"),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 3D Core Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        persona.accentColor.copy(alpha = 0.16f),
                                        ringColor.copy(alpha = 0.08f),
                                    )
                                )
                            )
                            .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF071122))
                                .border(1.5.dp, ringColor.copy(alpha = 0.8f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Companion3DAvatar(
                                persona = persona,
                                animationState = when {
                                    isStreaming -> CompanionAnimationState.THINK
                                    isAwakeActive -> CompanionAnimationState.LISTEN
                                    else -> animationState
                                },
                                modifier = Modifier.size(46.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                StatusDot(color = ringColor)
                                Text(
                                    text = if (isAwakeActive) "ONYX HUD • AWAKE" else "ONYX HUD",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = when {
                                    isAwakeActive -> "Active until you say \"sleep\""
                                    wakeWordEnabled -> "Standby • Say \"$wakePhrase\""
                                    else -> "Tap Wake or type below"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = onWakeOrSleepClick,
                            modifier = Modifier.testTag("floating_wake_sleep_button"),
                        ) {
                            Icon(
                                imageVector = if (isAwakeActive) Icons.Filled.NightsStay else Icons.Filled.WbSunny,
                                contentDescription = stringResource(
                                    if (isAwakeActive) R.string.cd_sleep_onyx else R.string.cd_wake_onyx
                                ),
                                tint = if (isAwakeActive) SolarAmber else EmeraldPulse,
                            )
                        }
                        IconButton(
                            onClick = { onToggleExpanded(false) },
                            modifier = Modifier.testTag("floating_chat_minimize_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.cd_minimize_floating_chat),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // Live partial transcript strip while speaking hands-free
                    if (isAwakeActive && livePartialTranscript.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(EmeraldPulse.copy(alpha = 0.14f))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            StatusDot(color = EmeraldPulse)
                            Text(
                                text = "Listening: \"$livePartialTranscript\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // Messages inside Floating 3D Chat Box
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (messages.isEmpty() && !isStreaming) {
                            item {
                                Text(
                                    text = "ONYX HUD ready. Tap a quick action, speak, or say \"$wakePhrase\" for hands-free control.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                )
                            }
                        }
                        items(messages.takeLast(10), key = { it.id }) { msg ->
                            FloatingChatBubble(
                                text = msg.text,
                                isUser = msg.isUser,
                                accent = persona.accentColor,
                            )
                        }
                        if (isStreaming && streamingSpeech.isNotBlank()) {
                            item {
                                FloatingChatBubble(
                                    text = streamingSpeech,
                                    isUser = false,
                                    accent = persona.accentColor,
                                )
                            }
                        }
                    }

                    // Quick Jarvis HUD actions inside expanded overlay
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            "#" to "show numbers",
                            "↓" to "scroll down",
                            "Read" to "read screen",
                            "Form" to "fill form",
                        ).forEach { (label, cmd) ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = persona.accentColor.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .border(1.dp, persona.accentColor.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                    .clickable { onSendMessage(cmd) }
                                    .testTag("floating_quick_${label.lowercase()}"),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 10.dp),
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = persona.accentColor,
                                        maxLines = 1,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    }

                    // Compact Input Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(
                            onClick = onMicClick,
                            modifier = Modifier.testTag("floating_chat_mic_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Mic,
                                contentDescription = stringResource(R.string.cd_mic_button),
                                tint = if (isAwakeActive) EmeraldPulse else persona.accentColor,
                            )
                        }
                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            placeholder = { Text("Ask Onyx…", maxLines = 1) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (inputText.isNotBlank()) {
                                        onSendMessage(inputText)
                                        inputText = ""
                                    }
                                }
                            ),
                            shape = RoundedCornerShape(18.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                focusedBorderColor = ringColor,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("floating_chat_input"),
                        )
                        IconButton(
                            onClick = {
                                if (inputText.isNotBlank()) {
                                    onSendMessage(inputText)
                                    inputText = ""
                                }
                            },
                            modifier = Modifier.testTag("floating_chat_send_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = stringResource(R.string.cd_send_button),
                                tint = if (inputText.isNotBlank()) persona.accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // Draggable Floating 3D Orb (30% smaller at 48.dp & translucent; hidden on Companion tab so it doesn't crowd the Arc-Reactor Core)
        if (!isExpanded && showCollapsedOrb) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(resolvedX.roundToInt(), resolvedY.roundToInt()) }
                    .size(48.dp)
                    .graphicsLayer { alpha = if (isAwakeActive) 0.86f else 0.56f }
                    .shadow(elevation = 6.dp, shape = CircleShape)
                    .clip(CircleShape)
                    .background(Color(0x88071122))
                    .border(width = 1.5.dp, color = ringColor.copy(alpha = 0.78f), shape = CircleShape)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val curX = if (offsetX < 0f) resolvedX else offsetX
                            val curY = if (offsetY < 0f) resolvedY else offsetY
                            offsetX = (curX + dragAmount.x).coerceIn(
                                marginPx,
                                (maxWidthPx - orbSizePx - marginPx).coerceAtLeast(marginPx),
                            )
                            offsetY = (curY + dragAmount.y).coerceIn(
                                marginPx,
                                (maxHeightPx - orbSizePx - bottomReservePx).coerceAtLeast(marginPx),
                            )
                        }
                    }
                    .clickable { onToggleExpanded(true) }
                    .testTag("floating_3d_orb"),
                contentAlignment = Alignment.Center,
            ) {
                Companion3DAvatar(
                    persona = persona,
                    animationState = when {
                        isStreaming -> CompanionAnimationState.THINK
                        isAwakeActive -> CompanionAnimationState.LISTEN
                        else -> CompanionAnimationState.IDLE
                    },
                    modifier = Modifier.size(44.dp),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(ringColor.copy(alpha = 0.9f))
                        .border(1.dp, Color(0xAA071122), CircleShape),
                )
            }
        }
    }
}

@Composable
private fun FloatingChatBubble(
    text: String,
    isUser: Boolean,
    accent: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp,
            ),
            color = if (isUser) accent.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .widthIn(max = 280.dp)
                .border(
                    width = 1.dp,
                    color = if (isUser) accent.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                        bottomStart = if (isUser) 16.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 16.dp,
                    ),
                ),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}
